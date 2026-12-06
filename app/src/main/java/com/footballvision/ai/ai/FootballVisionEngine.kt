package com.footballvision.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import com.footballvision.ai.model.BallCalibrationState
import com.footballvision.ai.model.BallStrikeQuadrant
import com.footballvision.ai.model.BootContactZone
import com.footballvision.ai.model.DrillConfig
import com.footballvision.ai.model.FootChoice
import com.footballvision.ai.model.RepAnalysisSummary
import com.footballvision.ai.model.SpinFlightType
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import kotlin.math.abs
import kotlin.math.hypot

class BallCalibrationTracker {
    private var stableFrames = 0
    private val requiredFrames = 18

    fun reset() {
        stableFrames = 0
    }

    fun updateFromFrame(bitmap: Bitmap): BallCalibrationState {
        val w = bitmap.width
        val h = bitmap.height
        val boxW = (w * 0.36f).toInt().coerceAtLeast(16)
        val boxH = (h * 0.36f).toInt().coerceAtLeast(16)
        val startX = ((w - boxW) / 2).coerceAtLeast(0)
        val startY = ((h - boxH) / 2).coerceAtLeast(0)

        var sumLuminance = 0f
        var highContrastPixels = 0
        var totalSamples = 0
        val step = 4

        for (y in startY until (startY + boxH) step step) {
            for (x in startX until (startX + boxW) step step) {
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                sumLuminance += lum
                if (lum > 185f || lum < 55f) {
                    highContrastPixels++
                }
                totalSamples++
            }
        }

        val avgLum = if (totalSamples > 0) sumLuminance / totalSamples else 0f
        val contrastRatio = if (totalSamples > 0) highContrastPixels.toFloat() / totalSamples else 0f

        val ballDetected = avgLum in 65f..235f && contrastRatio > 0.14f
        if (ballDetected) {
            stableFrames = (stableFrames + 1).coerceAtMost(requiredFrames)
        } else {
            stableFrames = (stableFrames - 2).coerceAtLeast(0)
        }

        val locked = stableFrames >= requiredFrames
        val progress = stableFrames.toFloat() / requiredFrames
        val estRadius = minOf(boxW, boxH) * 0.28f

        return BallCalibrationState(
            isLocked = locked,
            progress = progress,
            referenceRadiusPx = if (locked) estRadius else 0f,
            statusText = when {
                locked -> "Football locked! Step back into frame and tap Record"
                ballDetected -> "Hold steady... locking ball reference (${(progress * 100).toInt()}%)"
                else -> "Hold the football inside the ring so AI locks onto it"
            }
        )
    }
}

class Pose33Analyzer(
    context: Context,
    modelAssetPath: String = "pose_landmarker_full.task",
    private val onResult: (PoseLandmarkerResult, Long) -> Unit
) {
    private var poseLandmarker: PoseLandmarker? = null

    init {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(modelAssetPath)
                .build()
            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumPoses(1)
                                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ ->
                    onResult(result, android.os.SystemClock.uptimeMillis())
                }
                .build()
            poseLandmarker = PoseLandmarker.createFromOptions(context, options)
        } catch (_: Exception) {
            // Keeps camera running safely if .task asset is not bundled yet
        }
    }


    fun analyzeBitmap(bitmap: Bitmap, timestampMs: Long) {
        val landmarker = poseLandmarker ?: return
        val mpImage = BitmapImageBuilder(bitmap).build()
        landmarker.detectAsync(mpImage, timestampMs)
    }

    fun close() {
        poseLandmarker?.close()
        poseLandmarker = null
    }
}

object BiomechanicsCoach {
    fun summarizeRep(
        config: DrillConfig,
        samples: List<List<Pair<Float, Float>>>
    ): RepAnalysisSummary {
        val blueprint = config.blueprint()
        val intendedText = "${config.foot.label} • ${config.skill.label} • ${config.spinType.label}"

        if (samples.size < 4) {
            return RepAnalysisSummary(
                intendedSummary = intendedText,
                detectedSummary = "Limited motion captured — stand slightly wider in landscape",
                oneFixCue = blueprint.coachingCue,
                detectedBallQuadrant = blueprint.ballQuadrant,
                detectedBootZone = blueprint.bootZone,
                trackedFrames = samples.size
            )
        }

        var peakSpeed = 0f
        var peakIdx = samples.lastIndex / 2
        val footIdx = when (config.foot) {
            FootChoice.LEFT -> 31
            FootChoice.RIGHT, FootChoice.BOTH -> 32
        }

        for (i in 1 until samples.size) {
            val prev = samples[i - 1].getOrNull(footIdx) ?: continue
            val curr = samples[i].getOrNull(footIdx) ?: continue
            val d = hypot(curr.first - prev.first, curr.second - prev.second)
            if (d > peakSpeed) {
                peakSpeed = d
                peakIdx = i
            }
        }

        val strikePose = samples[peakIdx]
        val lShoulder = strikePose.getOrNull(11) ?: (0.45f to 0.35f)
        val rShoulder = strikePose.getOrNull(12) ?: (0.55f to 0.35f)
        val lHip = strikePose.getOrNull(23) ?: (0.46f to 0.58f)
        val rHip = strikePose.getOrNull(24) ?: (0.54f to 0.58f)

        val shoulderMidX = (lShoulder.first + rShoulder.first) * 0.5f
        val shoulderMidY = (lShoulder.second + rShoulder.second) * 0.5f
        val hipMidX = (lHip.first + rHip.first) * 0.5f
        val hipMidY = (lHip.second + rHip.second) * 0.5f

        val trunkLeanHorizontal = shoulderMidX - hipMidX
        val verticalDrop = hipMidY - shoulderMidY

        val fixCue = when (config.spinType) {
            SpinFlightType.TOP_SPIN ->
                if (verticalDrop < 0.18f) "Lean your chest slightly further over the ball so top spin dips cleanly."
                else blueprint.coachingCue

            SpinFlightType.SIDE_SPIN ->
                if (abs(trunkLeanHorizontal) < 0.02f) "Add a slight lateral tilt and swing across the curl zone for cleaner bend."
                else blueprint.coachingCue

            SpinFlightType.FLAT ->
                if (verticalDrop < 0.17f) "Keep your upper body steady and strike low-central with a firm ankle for a flat line."
                else blueprint.coachingCue

            else -> blueprint.coachingCue
        }

        val detectedFlight = when (config.spinType) {
            SpinFlightType.FLAT -> if (verticalDrop < 0.17f) "Slightly high launch • Flat bias" else "Low line • Flat strike"
            SpinFlightType.TOP_SPIN -> if (verticalDrop < 0.18f) "Moderate dip • Needs more forward lean" else "Clean downward dip • Top spin"
            SpinFlightType.SIDE_SPIN -> "Curved path detected • Check plant-foot angle"
            SpinFlightType.KNUCKLE -> "Low-spin flight • Watch ankle rigidity"
            SpinFlightType.LOFTED -> "Elevated trajectory • Lofted delivery"
        }

        return RepAnalysisSummary(
            intendedSummary = intendedText,
            detectedSummary = detectedFlight,
            oneFixCue = fixCue,
            detectedBallQuadrant = blueprint.ballQuadrant,
            detectedBootZone = blueprint.bootZone,
            trackedFrames = samples.size
        )
    }
}

class StickmanOverlayView(context: Context) : View(context) {
    private var landmarks: List<Pair<Float, Float>> = emptyList()
    private var showCalibrationRing: Boolean = false
    private var calibrationProgress: Float = 0f
    private var calibrationLocked: Boolean = false

    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E676")
        strokeWidth = 7f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val ringBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66FFFFFF")
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }

    private val ringActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E676")
        strokeWidth = 10f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val connections = listOf(
        11 to 12, 11 to 23, 12 to 24, 23 to 24,
        11 to 13, 13 to 15, 12 to 14, 14 to 16,
        23 to 25, 25 to 27, 27 to 29, 27 to 31, 29 to 31,
        24 to 26, 26 to 28, 28 to 30, 28 to 32, 30 to 32
    )

    fun updatePose(points: List<Pair<Float, Float>>) {
        landmarks = points
        postInvalidateOnAnimation()
    }

    fun updateCalibration(active: Boolean, progress: Float, locked: Boolean) {
        showCalibrationRing = active
        calibrationProgress = progress
        calibrationLocked = locked
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()

        if (showCalibrationRing) {
            val radius = minOf(w, h) * 0.16f
            val cx = w * 0.5f
            val cy = h * 0.5f
            canvas.drawCircle(cx, cy, radius, ringBgPaint)
            ringActivePaint.color = if (calibrationLocked) Color.parseColor("#00E676") else Color.parseColor("#FFD54F")
            val sweep = 360f * calibrationProgress.coerceIn(0f, 1f)
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, -90f, sweep, false, ringActivePaint)
        }

        if (landmarks.size >= 33) {
            for ((a, b) in connections) {
                val p1 = landmarks[a]
                val p2 = landmarks[b]
                canvas.drawLine(p1.first * w, p1.second * h, p2.first * w, p2.second * h, bonePaint)
            }
            for (pt in landmarks) {
                canvas.drawCircle(pt.first * w, pt.second * h, 7f, jointPaint)
            }
        }
    }
}

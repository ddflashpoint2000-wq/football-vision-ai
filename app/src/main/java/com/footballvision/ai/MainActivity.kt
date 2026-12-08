package com.footballvision.ai

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.footballvision.ai.model.BallCalibrationState
import com.footballvision.ai.model.DrillConfig
import com.footballvision.ai.model.FootballSkill
import com.footballvision.ai.model.FootChoice
import com.footballvision.ai.model.RepAnalysisSummary
import com.footballvision.ai.model.SpinFlightType
import com.footballvision.ai.ui.StrikeBlueprintCard
import java.io.File
import java.util.concurrent.Executors

private enum class AppScreen {
    PORTRAIT_SETUP,
    LANDSCAPE_CAPTURE,
    POST_REP_FEEDBACK
}

class MainActivity : ComponentActivity() {

    fun setPortraitLocked() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun setLandscapeUnlocked() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val detail = "${throwable::class.java.simpleName}: ${throwable.message ?: "crash"}"
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(applicationContext, detail, Toast.LENGTH_LONG).show()
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        try {
            setPortraitLocked()
        } catch (_: Throwable) {
        }

        setContent {
            FootballVisionApp(
                onEnterPortraitSetup = {
                    try {
                        setPortraitLocked()
                    } catch (_: Throwable) {
                    }
                },
                onEnterLandscapeCapture = {
                    try {
                        setLandscapeUnlocked()
                    } catch (_: Throwable) {
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FootballVisionApp(
    onEnterPortraitSetup: () -> Unit,
    onEnterLandscapeCapture: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscapeNow = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var screen by remember { mutableStateOf(AppScreen.PORTRAIT_SETUP) }
    var config by remember { mutableStateOf(DrillConfig()) }
    var calibration by remember { mutableStateOf(BallCalibrationState()) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var importedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var repSummary by remember { mutableStateOf<RepAnalysisSummary?>(null) }
    val poseHistory = remember { mutableStateListOf<List<Pair<Float, Float>>>() }

    val calibrationTracker = remember { BallCalibrationTracker() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                calibrationTracker.reset()
            } catch (_: Throwable) {
            }
            calibration = BallCalibrationState()
            poseHistory.clear()
            onEnterLandscapeCapture()
            screen = AppScreen.LANDSCAPE_CAPTURE
        }
    }

    val importVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            importedVideoUri = uri
            onEnterLandscapeCapture()
            repSummary = try {
                BiomechanicsCoach.summarizeRep(config, poseHistory.toList())
            } catch (_: Throwable) {
                null
            }
            screen = AppScreen.POST_REP_FEEDBACK
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF070A0F)
    ) {
        when (screen) {
            AppScreen.PORTRAIT_SETUP -> {
                PortraitSetupScreen(
                    config = config,
                    onConfigChange = { config = it },
                    onStartLandscapeRecord = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onImportVideo = {
                        importVideoLauncher.launch("video/*")
                    }
                )
            }

            AppScreen.LANDSCAPE_CAPTURE -> {
                if (!isLandscapeNow) {
                    RotateToLandscapePrompt(
                        config = config,
                        onBackToSetup = {
                            onEnterPortraitSetup()
                            screen = AppScreen.PORTRAIT_SETUP
                        }
                    )
                } else {
                    LandscapeCaptureScreen(
                        config = config,
                        calibration = calibration,
                        isRecording = activeRecording != null,
                        onCalibrationUpdate = { calibration = it },
                        onPoseCaptured = { points ->
                            poseHistory.add(points)
                            if (poseHistory.size > 180) poseHistory.removeAt(0)
                        },
                        onToggleRecord = { videoCapture ->
                            val current = activeRecording
                            if (current != null) {
                                try {
                                    current.stop()
                                } catch (_: Throwable) {
                                }
                                activeRecording = null
                                repSummary = try {
                                    BiomechanicsCoach.summarizeRep(config, poseHistory.toList())
                                } catch (_: Throwable) {
                                    null
                                }
                                screen = AppScreen.POST_REP_FEEDBACK
                            } else if (videoCapture != null) {
                                poseHistory.clear()
                                try {
                                    val outFile = File(
                                        context.cacheDir,
                                        "rep_${System.currentTimeMillis()}.mp4"
                                    )
                                    val outputOptions = FileOutputOptions.Builder(outFile).build()
                                    val recording = videoCapture.output
                                        .prepareRecording(context, outputOptions)
                                        .start(ContextCompat.getMainExecutor(context)) { event ->
                                            if (event is VideoRecordEvent.Finalize) {
                                                activeRecording = null
                                            }
                                        }
                                    activeRecording = recording
                                } catch (_: Throwable) {
                                }
                            }
                        },
                        onBackToSetup = {
                            try {
                                activeRecording?.stop()
                            } catch (_: Throwable) {
                            }
                            activeRecording = null
                            onEnterPortraitSetup()
                            screen = AppScreen.PORTRAIT_SETUP
                        }
                    )
                }
            }

            AppScreen.POST_REP_FEEDBACK -> {
                val fallbackSummary = remember(config) {
                    try {
                        BiomechanicsCoach.summarizeRep(config, emptyList())
                    } catch (_: Throwable) {
                        RepAnalysisSummary(
                            intendedSummary = "${config.foot.label} • ${config.skill.label} • ${config.spinType.label}",
                            detectedSummary = "Ready for rep review",
                            trackedFrames = 0,
                            oneFixCue = "Keep your planted foot beside the ball and follow through toward your target."
                        )
                    }
                }
                PostRepFeedbackScreen(
                    config = config,
                    summary = repSummary ?: fallbackSummary,
                    importedUri = importedVideoUri,
                    onRecordAgain = {
                        try {
                            calibrationTracker.reset()
                        } catch (_: Throwable) {
                        }
                        calibration = BallCalibrationState()
                        poseHistory.clear()
                        onEnterLandscapeCapture()
                        screen = AppScreen.LANDSCAPE_CAPTURE
                    },
                    onChangeDrill = {
                        onEnterPortraitSetup()
                        screen = AppScreen.PORTRAIT_SETUP
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortraitSetupScreen(
    config: DrillConfig,
    onConfigChange: (DrillConfig) -> Unit,
    onStartLandscapeRecord: () -> Unit,
    onImportVideo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Football Vision AI",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Pick your foot, skill, and ball flight in portrait — then turn horizontal to film.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF94A3B8)
        )

        Text("1. Which foot?", color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FootChoice.entries.forEach { foot ->
                FilterChip(
                    selected = config.foot == foot,
                    onClick = { onConfigChange(config.copy(foot = foot)) },
                    label = { Text(foot.label) }
                )
            }
        }

        Text("2. What are you working on?", color = Color.White, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FootballSkill.entries.forEach { skill ->
                FilterChip(
                    selected = config.skill == skill,
                    onClick = { onConfigChange(config.copy(skill = skill)) },
                    label = { Text(skill.label) }
                )
            }
        }

        Text("3. Ball flight / spin intent", color = Color.White, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SpinFlightType.entries.forEach { spin ->
                FilterChip(
                    selected = config.spinType == spin,
                    onClick = { onConfigChange(config.copy(spinType = spin)) },
                    label = { Text(spin.label) }
                )
            }
        }

        StrikeBlueprintCard(config = config)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onStartLandscapeRecord,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853))
            ) {
                Text("Record (Horizontal)", color = Color.Black, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onImportVideo,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Import Clip", color = Color.White)
            }
        }
    }
}

@Composable
private fun RotateToLandscapePrompt(
    config: DrillConfig,
    onBackToSetup: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Turn Phone Sideways (Landscape)",
            style = MaterialTheme.typography.headlineSmall,
            color = Color(0xFF00E676),
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Horizontal view frames the goal, group, or dribbling lane alongside your 33-point body movement for ${config.skill.label.lowercase()}.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFCBD5E1)
        )
        Spacer(modifier = Modifier.height(20.dp))
        OutlinedButton(onClick = onBackToSetup) {
            Text("Back to Setup", color = Color.White)
        }
    }
}

@Composable
private fun LandscapeCaptureScreen(
    config: DrillConfig,
    calibration: BallCalibrationState,
    isRecording: Boolean,
    onCalibrationUpdate: (BallCalibrationState) -> Unit,
    onPoseCaptured: (List<Pair<Float, Float>>) -> Unit,
    onToggleRecord: (VideoCapture<Recorder>?) -> Unit,
    onBackToSetup: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val ballTracker = remember { BallCalibrationTracker() }

    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var overlayViewRef by remember { mutableStateOf<StickmanOverlayView?>(null) }

    val poseAnalyzer = remember {
        try {
            Pose33Analyzer(context) { result, _ ->
                try {
                    val landmarks = result.landmarks().firstOrNull()
                    if (landmarks != null && landmarks.size >= 33) {
                        val points = landmarks.map { it.x() to it.y() }
                        onPoseCaptured(points)
                        overlayViewRef?.updatePose(points)
                    }
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    LaunchedEffect(calibration.isLocked, calibration.progress) {
        try {
            overlayViewRef?.updateCalibration(
                active = !calibration.isLocked && !isRecording,
                progress = calibration.progress,
                locked = calibration.isLocked
            )
        } catch (_: Throwable) {
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                poseAnalyzer?.close()
            } catch (_: Throwable) {
            }
            try {
                cameraExecutor.shutdown()
            } catch (_: Throwable) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val container = android.widget.FrameLayout(ctx)
                val previewView = androidx.camera.view.PreviewView(ctx).apply {
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                    )
                }
                val overlay = try {
                    StickmanOverlayView(ctx).apply {
                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                } catch (_: Throwable) {
                    null
                }
                overlayViewRef = overlay
                container.addView(previewView)
                if (overlay != null) container.addView(overlay)

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val recorder = Recorder.Builder()
                            .setQualitySelector(QualitySelector.from(Quality.FHD))
                            .build()
                        val vidCap = VideoCapture.withOutput(recorder)
                        videoCapture = vidCap

                        val analyzer = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build().also { useCase ->
                                useCase.setAnalyzer(cameraExecutor) { imageProxy: ImageProxy ->
                                    try {
                                        val bitmap: Bitmap = imageProxy.toBitmap()
                                        if (!calibration.isLocked && !isRecording) {
                                            val updated = ballTracker.updateFromFrame(bitmap)
                                            onCalibrationUpdate(updated)
                                        }
                                        poseAnalyzer?.analyzeBitmap(bitmap, System.currentTimeMillis())
                                    } catch (_: Throwable) {
                                    }
                                    imageProxy.close()
                                }
                            }

                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            vidCap,
                            analyzer
                        )
                    } catch (_: Throwable) {
                    }
                }, ContextCompat.getMainExecutor(ctx))

                container
            },
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x99070A0F))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${config.foot.label} • ${config.skill.label} • ${config.spinType.label}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = calibration.statusText,
                    color = if (calibration.isLocked) Color(0xFF00E676) else Color(0xFFFFD54F),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(onClick = onBackToSetup) {
                Text("Setup", color = Color.White)
            }
        }

        Button(
            onClick = { onToggleRecord(videoCapture) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .size(width = 150.dp, height = 54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) Color(0xFFFF1744) else Color(0xFF00E676)
            )
        ) {
            Text(
                text = if (isRecording) "Stop & Analyze" else "Start Record",
                color = Color.Black,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PostRepFeedbackScreen(
    config: DrillConfig,
    summary: RepAnalysisSummary,
    importedUri: Uri?,
    onRecordAgain: () -> Unit,
    onChangeDrill: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Rep Breakdown",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Intended: ${summary.intendedSummary}",
            color = Color(0xFF94A3B8)
        )
        Text(
            text = "Detected: ${summary.detectedSummary} (${summary.trackedFrames} pose frames)",
            color = Color(0xFF00E676),
            fontWeight = FontWeight.SemiBold
        )
        if (importedUri != null) {
            Text(
                text = "Source: Imported clip",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF64748B)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF16202C), RoundedCornerShape(12.dp))
                .padding(14.dp)
        ) {
            Column {
                Text(
                    text = "1 Fix For Your Next Rep",
                    color = Color(0xFFFFD54F),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = summary.oneFixCue,
                    color = Color.White
                )
            }
        }

        StrikeBlueprintCard(
            config = config,
            title = "Target Ball & Boot Zone Reference"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRecordAgain,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853))
            ) {
                Text("Next Rep", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onChangeDrill,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
            ) {
                Text("Change Drill", color = Color.White)
            }
        }
    }
}

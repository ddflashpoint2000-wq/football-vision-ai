package com.footballvision.ai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.footballvision.ai.model.BallStrikeQuadrant
import com.footballvision.ai.model.BootContactZone
import com.footballvision.ai.model.DrillConfig
import com.footballvision.ai.model.FootChoice
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberModelInstance
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StrikeBlueprintCard(
    config: DrillConfig,
    modifier: Modifier = Modifier,
    title: String = "Strike Blueprint (Drag 3D Ball to Turn)"
) {
    val blueprint = config.blueprint()
    var yawDeg by remember(config) { mutableFloatStateOf(0f) }
    var pitchDeg by remember(config) { mutableFloatStateOf(10f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF121821), RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF263244), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFE2E8F0),
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = config.foot.label,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF00E676)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .background(Color(0xFF0B0F15), RoundedCornerShape(12.dp))
                .pointerInput(config) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        yawDeg = (yawDeg + dragAmount.x * 0.6f) % 360f
                        pitchDeg = (pitchDeg - dragAmount.y * 0.4f).coerceIn(-45f, 45f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
                        val modelLoader = io.github.sceneview.rememberModelLoader()
            val ballModel = rememberModelInstance(
                modelLoader = modelLoader,
                assetFileLocation = "football_ball.glb"
            )
            if (ballModel != null) {
                SceneView(modifier = Modifier.fillMaxSize()) {
                    ModelNode(modelInstance = ballModel)
                }
            }
            FootballTargetCanvas(
                quadrant = blueprint.ballQuadrant,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
                modifier = Modifier.size(148.dp)
            )

            Text(
                text = "Ball: ${blueprint.ballQuadrant.label}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFFD54F),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(Color(0xFF0B0F15), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val bootModel = rememberModelInstance("football_boot.glb")
            if (bootModel != null) {
                SceneView(modifier = Modifier.fillMaxSize()) {
                    ModelNode(modelInstance = bootModel)
                }
            }

            BootZoneCanvas(
                foot = config.foot,
                zone = blueprint.bootZone,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Boot Zone: ${blueprint.bootZone.label}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF00E676),
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = blueprint.coachingCue,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1)
        )
    }
}

@Composable
private fun FootballTargetCanvas(
    quadrant: BallStrikeQuadrant,
    yawDeg: Float,
    pitchDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.42f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(
            color = Color(0xFFF8FAFC),
            radius = radius,
            center = center
        )
        drawCircle(
            color = Color(0xFF1E293B),
            radius = radius,
            center = center,
            style = Stroke(width = 3f)
        )

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val offsetShiftX = (sin(yawRad) * radius * 0.35).toFloat()
        val offsetShiftY = (cos(Math.toRadians(pitchDeg.toDouble())) * 4f - 4f).toFloat()

        drawCircle(
            color = Color(0xFF0F172A),
            radius = radius * 0.24f,
            center = Offset(center.x + offsetShiftX, center.y + offsetShiftY)
        )

        val targetCenter = Offset(
            x = center.x + quadrant.xNorm * (radius * 0.65f),
            y = center.y + quadrant.yNorm * (radius * 0.65f)
        )
        drawCircle(
            color = Color(0x55FF3D00),
            radius = radius * 0.24f,
            center = targetCenter
        )
        drawCircle(
            color = Color(0xFFFF3D00),
            radius = radius * 0.13f,
            center = targetCenter,
            style = Stroke(width = 4f)
        )
    }
}

@Composable
private fun BootZoneCanvas(
    foot: FootChoice,
    zone: BootContactZone,
    modifier: Modifier = Modifier
) {
    val mirrorX = foot == FootChoice.LEFT
    Canvas(modifier = modifier) {
        withTransform({
            if (mirrorX) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(size.width / 2f, size.height / 2f))
            }
        }) {
            val w = size.width
            val h = size.height
            val bootPath = Path().apply {
                moveTo(w * 0.16f, h * 0.22f)
                lineTo(w * 0.38f, h * 0.22f)
                lineTo(w * 0.46f, h * 0.62f)
                lineTo(w * 0.84f, h * 0.68f)
                lineTo(w * 0.84f, h * 0.86f)
                lineTo(w * 0.24f, h * 0.86f)
                close()
            }
            drawPath(bootPath, color = Color(0xFF334155))
            drawPath(bootPath, color = Color(0xFF94A3B8), style = Stroke(width = 3f))

            val highlightOffset = when (zone) {
                BootContactZone.INSIDE_ARCH -> Offset(w * 0.50f, h * 0.78f)
                BootContactZone.INSIDE_INSTEP_RIDGE -> Offset(w * 0.62f, h * 0.74f)
                BootContactZone.INSTEP_LACES -> Offset(w * 0.56f, h * 0.62f)
                BootContactZone.OUTSIDE_BOOT -> Offset(w * 0.48f, h * 0.56f)
                BootContactZone.TOE_SOLE -> Offset(w * 0.80f, h * 0.77f)
            }
            drawCircle(
                color = Color(0xFF00E676),
                radius = minOf(w, h) * 0.13f,
                center = highlightOffset
            )
        }
    }
}

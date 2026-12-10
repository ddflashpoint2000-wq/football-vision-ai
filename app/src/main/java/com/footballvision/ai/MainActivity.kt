package com.footballvision.ai

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BgDark = Color(0xFF060B0E)
private val CardDark = Color(0xFF0E161C)
private val CardSelected = Color(0xFF13261C)
private val BorderIdle = Color(0xFF22333D)
private val PitchGreen = Color(0xFF18E068)
private val CyanOnline = Color(0xFF18D8FF)
private val TextWhite = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF9FB0BA)

private enum class FlowStep {
    SPLASH_LOADING,
    FOOT_AND_AI,
    SKILL_SELECT,
    FLIGHT_SELECT,
    LANDSCAPE_CAPTURE,
    POST_REP
}

private enum class FootChoice(val title: String, val badge: String) {
    LEFT("LEFT\nFOOT", "Left-Footed"),
    RIGHT("RIGHT\nFOOT", "Right-Footed")
}

private enum class AiModeChoice(val label: String, val subtitle: String) {
    ONLINE("ONLINE AI", "Cloud coaching & breakdown"),
    OFFLINE("OFFLINE AI", "On-device camera & drills")
}

private enum class FootballSkill(val label: String, val tip: String) {
    FINISHING("FINISHING", "Plant beside the ball, lock your ankle, and strike cleanly through the target zone."),
    PASSING("PASSING", "Point your plant foot toward the receiver and drive through the center of the ball."),
    DRIBBLING("DRIBBLING", "Keep soft, close touches with light footwork so the ball stays under control."),
    FIRST_TOUCH("FIRST TOUCH", "Cushion the ball on impact and guide it into open space for your next action.")
}

private enum class BallFlightChoice(val label: String, val cue: String) {
    CURL_IN("CURL IN", "Strike slightly off-center with side spin so the ball bends inward."),
    KNUCKLE("KNUCKLE", "Hit cleanly through the center with minimal spin for unpredictable movement."),
    DRIVEN("DRIVEN", "Keep the strike low and firm with a locked ankle for a fast, flat trajectory."),
    LOFTED("LOFTED", "Get slightly underneath the ball and lift it cleanly over defenders.")
}

private data class SessionSelection(
    val foot: FootChoice = FootChoice.RIGHT,
    val aiMode: AiModeChoice = AiModeChoice.OFFLINE,
    val skill: FootballSkill = FootballSkill.FINISHING,
    val flight: BallFlightChoice = BallFlightChoice.CURL_IN
)

class MainActivity : ComponentActivity() {

    fun setPortraitLocked() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun setLandscapeUnlocked() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val msg = "${throwable::class.java.simpleName}: ${throwable.message ?: "error"}"
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        try {
            setPortraitLocked()
        } catch (_: Throwable) {
        }

        setContent {
            FootballVisionFlowApp(
                onLockPortrait = {
                    try {
                        setPortraitLocked()
                    } catch (_: Throwable) {
                    }
                },
                onUnlockLandscape = {
                    try {
                        setLandscapeUnlocked()
                    } catch (_: Throwable) {
                    }
                }
            )
        }
    }
}

@Composable
fun FootballVisionFlowApp(
    onLockPortrait: () -> Unit,
    onUnlockLandscape: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var step by remember { mutableStateOf(FlowStep.SPLASH_LOADING) }
    var selection by remember { mutableStateOf(SessionSelection()) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var recordedPath by remember { mutableStateOf<String?>(null) }
    var importedUri by remember { mutableStateOf<Uri?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onUnlockLandscape()
            step = FlowStep.LANDSCAPE_CAPTURE
        } else {
            Toast.makeText(context, "Camera permission is needed to record", Toast.LENGTH_SHORT).show()
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            importedUri = uri
            recordedPath = null
            onLockPortrait()
            step = FlowStep.POST_REP
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BgDark
    ) {
        when (step) {
            FlowStep.SPLASH_LOADING -> {
                SplashLoadingScreen(
                    onStart = {
                        onLockPortrait()
                        step = FlowStep.FOOT_AND_AI
                    }
                )
            }

            FlowStep.FOOT_AND_AI -> {
                FootAndAiScreen(
                    selection = selection,
                    onSelectFoot = { foot ->
                        selection = selection.copy(foot = foot)
                        step = FlowStep.SKILL_SELECT
                    },
                    onSelectAi = { mode ->
                        selection = selection.copy(aiMode = mode)
                    },
                    onBackToSplash = {
                        step = FlowStep.SPLASH_LOADING
                    }
                )
            }

            FlowStep.SKILL_SELECT -> {
                SkillSelectScreen(
                    selection = selection,
                    onBack = { step = FlowStep.FOOT_AND_AI },
                    onMainMenu = { step = FlowStep.FOOT_AND_AI },
                    onSelectSkill = { skill ->
                        selection = selection.copy(skill = skill)
                        step = FlowStep.FLIGHT_SELECT
                    }
                )
            }

            FlowStep.FLIGHT_SELECT -> {
                FlightSelectScreen(
                    selection = selection,
                    onBack = { step = FlowStep.SKILL_SELECT },
                    onMainMenu = { step = FlowStep.FOOT_AND_AI },
                    onSelectFlightAndRecord = { flight ->
                        selection = selection.copy(flight = flight)
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onImportClip = {
                        videoPickerLauncher.launch("video/*")
                    }
                )
            }

            FlowStep.LANDSCAPE_CAPTURE -> {
                if (!isLandscape) {
                    RotatePromptScreen(
                        selection = selection,
                        onCancel = {
                            onLockPortrait()
                            step = FlowStep.FLIGHT_SELECT
                        }
                    )
                } else {
                    CaptureScreen(
                        selection = selection,
                        activeRecording = activeRecording,
                        onRecordingChanged = { activeRecording = it },
                        onRecordingFinished = { savedFilePath ->
                            activeRecording = null
                            recordedPath = savedFilePath
                            importedUri = null
                            onLockPortrait()
                            step = FlowStep.POST_REP
                        },
                        onBack = {
                            try {
                                activeRecording?.stop()
                            } catch (_: Throwable) {
                            }
                            activeRecording = null
                            onLockPortrait()
                            step = FlowStep.FLIGHT_SELECT
                        }
                    )
                }
            }

            FlowStep.POST_REP -> {
                PostRepScreen(
                    selection = selection,
                    recordedPath = recordedPath,
                    importedUri = importedUri,
                    onRecordAgain = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onMainMenu = {
                        onLockPortrait()
                        step = FlowStep.FOOT_AND_AI
                    }
                )
            }
        }
    }
}

@Composable
private fun SplashLoadingScreen(onStart: () -> Unit) {
    var ready by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(900)
        ready = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF050A0D),
                        Color(0xFF0A1B16),
                        Color(0xFF060B0E)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "FootballVision AI",
                color = PitchGreen,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "Finishing • Passing • Dribbling",
                color = TextWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Strike & Ball Flight Telemetry",
                color = TextMuted,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (!ready) {
                CircularProgressIndicator(
                    color = PitchGreen,
                    strokeWidth = 3.5.dp,
                    modifier = Modifier.size(38.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(38.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = onStart,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.5.dp, PitchGreen),
                contentPadding = PaddingValues(horizontal = 34.dp, vertical = 12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextWhite)
            ) {
                Text(
                    text = "START  →",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun FootAndAiScreen(
    selection: SessionSelection,
    onSelectFoot: (FootChoice) -> Unit,
    onSelectAi: (AiModeChoice) -> Unit,
    onBackToSplash: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF060C10), Color(0xFF0A1916), Color(0xFF060B0E))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            OutlinedButton(
                onClick = onBackToSplash,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, BorderIdle),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(
                    text = "← Intro",
                    color = TextWhite,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "FootballVision AI",
            color = PitchGreen,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Select Your Kicking\nFoot",
            color = TextWhite,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 28.sp
        )

        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FootChoice.entries.forEach { foot ->
                val isSelected = selection.foot == foot
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(
                            color = if (isSelected) CardSelected else CardDark.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(22.dp)
                        )
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) PitchGreen else BorderIdle,
                            shape = RoundedCornerShape(22.dp)
                        )
                        .clickable { onSelectFoot(foot) }
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = foot.title,
                        color = TextWhite,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 26.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "AI Analysis Mode",
            color = TextWhite,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AiModeChoice.entries.forEach { mode ->
                val active = selection.aiMode == mode
                val activeColor = if (mode == AiModeChoice.ONLINE) CyanOnline else PitchGreen
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .background(
                            color = if (active) activeColor else CardDark,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = if (active) activeColor else BorderIdle,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectAi(mode) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        color = if (active) Color(0xFF041014) else TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SkillSelectScreen(
    selection: SessionSelection,
    onBack: () -> Unit,
    onMainMenu: () -> Unit,
    onSelectSkill: (FootballSkill) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF060C10), Color(0xFF0A1916), Color(0xFF060B0E))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TopNavRow(backLabel = "← Foot", onBack = onBack, onMainMenu = onMainMenu)

            Text(
                text = "FootballVision AI",
                color = PitchGreen,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "${selection.foot.badge} • ${selection.aiMode.label}",
                color = TextWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Select Skill",
                color = TextWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            FootballSkill.entries.forEach { skill ->
                val selected = selection.skill == skill
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(
                            color = if (selected) CardSelected else CardDark.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) PitchGreen else BorderIdle,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onSelectSkill(skill) }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = skill.label,
                        color = TextWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun FlightSelectScreen(
    selection: SessionSelection,
    onBack: () -> Unit,
    onMainMenu: () -> Unit,
    onSelectFlightAndRecord: (BallFlightChoice) -> Unit,
    onImportClip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF060C10), Color(0xFF0A1916), Color(0xFF060B0E))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TopNavRow(backLabel = "← Skill", onBack = onBack, onMainMenu = onMainMenu)

            Text(
                text = "${selection.skill.label} • ${selection.foot.badge}",
                color = PitchGreen,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${selection.aiMode.label} • Select Ball Flight",
                color = TextWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            BallFlightChoice.entries.forEach { flight ->
                val selected = selection.flight == flight
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(
                            color = if (selected) CardSelected else CardDark.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) PitchGreen else BorderIdle,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onSelectFlightAndRecord(flight) }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = flight.label,
                        color = TextWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            BallContactPreview(flight = selection.flight)
        }

        Surface(
            color = CardDark,
            border = BorderStroke(1.dp, BorderIdle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onSelectFlightAndRecord(selection.flight) },
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PitchGreen,
                        contentColor = Color(0xFF041208)
                    )
                ) {
                    Text(
                        text = "Record Clip",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = onImportClip,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, BorderIdle)
                ) {
                    Text(
                        text = "Import Clip",
                        color = TextWhite,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun TopNavRow(
    backLabel: String,
    onBack: () -> Unit,
    onMainMenu: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onBack,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, BorderIdle),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(38.dp)
        ) {
            Text(
                text = backLabel,
                color = TextWhite,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false
            )
        }

        OutlinedButton(
            onClick = onMainMenu,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, BorderIdle),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(38.dp)
        ) {
            Text(
                text = "Main Menu",
                color = PitchGreen,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun buildPolygonPath(center: Offset, radius: Float, sides: Int, angleOffsetDeg: Float): Path {
    val path = Path()
    for (i in 0 until sides) {
        val rad = ((angleOffsetDeg + i * (360f / sides)) * PI / 180.0).toFloat()
        val x = center.x + radius * cos(rad)
        val y = center.y + radius * sin(rad)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
private fun BallContactPreview(flight: BallFlightChoice) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF0C151B), Color(0xFF122029))
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .border(1.dp, BorderIdle, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Canvas(modifier = Modifier.size(76.dp)) {
                val r = size.minDimension * 0.42f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val spherePath = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }

                // Ground contact shadow
                drawOval(
                    color = Color(0x66000000),
                    topLeft = Offset(c.x - r * 0.72f, c.y + r * 0.88f),
                    size = androidx.compose.ui.geometry.Size(r * 1.44f, r * 0.34f)
                )

                clipPath(spherePath) {
                    // 3D lit sphere base
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFE6ECF2),
                                Color(0xFF9FB0BE),
                                Color(0xFF3A4954)
                            ),
                            center = Offset(c.x - r * 0.32f, c.y - r * 0.34f),
                            radius = r * 1.45f
                        ),
                        radius = r,
                        center = c
                    )

                    val panelColor = Color(0xFF1A232B)
                    val seamColor = Color(0xFF334155)

                    // Center pentagon
                    val centerPent = buildPolygonPath(c, r * 0.31f, 5, -90f)
                    drawPath(centerPent, color = panelColor)
                    drawPath(centerPent, color = seamColor, style = Stroke(width = 1.6f, join = StrokeJoin.Round))

                    // Outer partial pentagon panels + seams
                    for (i in 0 until 5) {
                        val rad = ((-90f + i * 72f) * PI / 180.0).toFloat()
                        val vertex = Offset(c.x + r * 0.31f * cos(rad), c.y + r * 0.31f * sin(rad))
                        val outerCenter = Offset(c.x + r * 0.88f * cos(rad), c.y + r * 0.88f * sin(rad))
                        val outerTip = Offset(c.x + r * 1.08f * cos(rad), c.y + r * 1.08f * sin(rad))

                        drawLine(
                            color = seamColor,
                            start = vertex,
                            end = outerTip,
                            strokeWidth = 1.5f,
                            cap = StrokeCap.Round
                        )

                        val sidePanel = buildPolygonPath(outerCenter, r * 0.33f, 5, -90f + i * 72f + 36f)
                        drawPath(sidePanel, color = panelColor.copy(alpha = 0.88f))
                        drawPath(sidePanel, color = seamColor, style = Stroke(width = 1.4f))
                    }

                    // Specular highlight
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x99FFFFFF), Color.Transparent),
                            center = Offset(c.x - r * 0.36f, c.y - r * 0.38f),
                            radius = r * 0.55f
                        ),
                        radius = r * 0.55f,
                        center = Offset(c.x - r * 0.36f, c.y - r * 0.38f)
                    )

                    // Strike contact target marker
                    val shift = when (flight) {
                        BallFlightChoice.CURL_IN -> Offset(r * 0.36f, -r * 0.08f)
                        BallFlightChoice.KNUCKLE -> Offset(0f, 0f)
                        BallFlightChoice.DRIVEN -> Offset(0f, r * 0.28f)
                        BallFlightChoice.LOFTED -> Offset(0f, -r * 0.32f)
                    }
                    val target = c + shift
                    drawCircle(color = Color(0xFFFF3D00).copy(alpha = 0.35f), radius = r * 0.26f, center = target)
                    drawCircle(color = Color(0xFFFF3D00), radius = r * 0.14f, center = target, style = Fill)
                    drawCircle(color = Color.White, radius = r * 0.14f, center = target, style = Stroke(width = 1.5f))
                }

                // Crisp rim outline
                drawCircle(
                    color = Color(0xFF475569),
                    radius = r,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "STRIKE ZONE • ${flight.label}",
                    color = PitchGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = flight.cue,
                    color = TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
private fun RotatePromptScreen(
    selection: SessionSelection,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "TURN PHONE SIDEWAYS",
            color = PitchGreen,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Landscape Capture",
            style = MaterialTheme.typography.headlineSmall,
            color = TextWhite,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Rotate your phone sideways for ${selection.skill.label.lowercase()} (${selection.flight.label.lowercase()}).",
            color = TextMuted,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        OutlinedButton(onClick = onCancel) {
            Text(text = "Back", color = TextWhite, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun CaptureScreen(
    selection: SessionSelection,
    activeRecording: Recording?,
    onRecordingChanged: (Recording?) -> Unit,
    onRecordingFinished: (String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var currentOutputFile by remember { mutableStateOf<File?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }

    val isRecording = activeRecording != null

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (true) {
                delay(1000)
                recordingSeconds += 1
            }
        } else {
            recordingSeconds = 0
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                activeRecording?.stop()
            } catch (_: Throwable) {
            }
            try {
                cameraProvider?.unbindAll()
            } catch (_: Throwable) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val previewView = androidx.camera.view.PreviewView(ctx).apply {
                    implementationMode = androidx.camera.view.PreviewView.ImplementationMode.COMPATIBLE
                }
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    try {
                        val provider = future.get()
                        cameraProvider = provider

                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }

                        val recorder = Recorder.Builder()
                            .setQualitySelector(
                                QualitySelector.fromFallbackStrategy(
                                    QualitySelector.fallbackStrategyOrLowerThan(Quality.FHD)
                                )
                            )
                            .build()

                        val cap = VideoCapture.withOutput(recorder)
                        videoCapture = cap

                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            cap
                        )
                        cameraReady = true
                    } catch (e: Throwable) {
                        cameraReady = false
                        Toast.makeText(ctx, "Camera init error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top HUD bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .background(Color(0xC8060B0E), RoundedCornerShape(12.dp))
                .border(1.dp, BorderIdle, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isRecording) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color(0xFFFF1744), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "REC ${recordingSeconds}s • ${selection.skill.label}",
                        color = TextWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = "${selection.foot.badge} • ${selection.skill.label} • ${selection.flight.label}",
                        color = TextWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(text = "Back", color = TextWhite, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }

        // Start / Stop Recording button
        Button(
            onClick = {
                if (isRecording) {
                    try {
                        activeRecording?.stop()
                    } catch (e: Throwable) {
                        Toast.makeText(context, "Stop error: ${e.message}", Toast.LENGTH_SHORT).show()
                        onRecordingFinished(currentOutputFile?.absolutePath)
                    }
                } else {
                    val cap = videoCapture
                    if (cap == null || !cameraReady) {
                        Toast.makeText(context, "Camera still initializing...", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    try {
                        val outFile = File(
                            context.cacheDir,
                            "football_rep_${System.currentTimeMillis()}.mp4"
                        )
                        currentOutputFile = outFile
                        val options = FileOutputOptions.Builder(outFile).build()
                        val pending = cap.output.prepareRecording(context, options)
                        val started = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                            when (event) {
                                is VideoRecordEvent.Start -> {
                                    Toast.makeText(context, "Recording started", Toast.LENGTH_SHORT).show()
                                }
                                is VideoRecordEvent.Finalize -> {
                                    onRecordingChanged(null)
                                    if (event.hasError()) {
                                        Toast.makeText(
                                            context,
                                            "Recording issue: ${event.error}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    onRecordingFinished(outFile.absolutePath)
                                }
                            }
                        }
                        onRecordingChanged(started)
                    } catch (e: Throwable) {
                        Toast.makeText(context, "Could not start recording: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
                .height(50.dp),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) Color(0xFFFF1744) else PitchGreen,
                contentColor = if (isRecording) Color.White else Color(0xFF041208)
            )
        ) {
            Text(
                text = if (isRecording) "Stop Record" else "Start Record",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun PostRepScreen(
    selection: SessionSelection,
    recordedPath: String?,
    importedUri: Uri?,
    onRecordAgain: () -> Unit,
    onMainMenu: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "FootballVision AI",
            color = PitchGreen,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = "${selection.foot.badge} • ${selection.skill.label} • ${selection.flight.label}",
            color = TextWhite,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Mode: ${selection.aiMode.label} — ${selection.aiMode.subtitle}",
            color = CyanOnline,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = when {
                recordedPath != null -> "Saved clip: $recordedPath"
                importedUri != null -> "Imported clip: $importedUri"
                else -> "Clip ready"
            },
            color = TextMuted,
            fontSize = 12.sp
        )

        BallContactPreview(flight = selection.flight)

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRecordAgain,
                modifier = Modifier
                    .weight(1.2f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PitchGreen,
                    contentColor = Color(0xFF041208)
                )
            ) {
                Text("Record Again", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onMainMenu,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            ) {
                Text("Main Menu", color = TextWhite, maxLines = 1, softWrap = false)
            }
        }
    }
}

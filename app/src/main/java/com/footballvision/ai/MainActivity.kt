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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

private enum class AppScreen {
    PORTRAIT_SETUP,
    LANDSCAPE_CAPTURE,
    POST_REP_FEEDBACK
}

private enum class FootOption(val label: String) {
    RIGHT("Right Foot"),
    LEFT("Left Foot")
}

private enum class SkillOption(val label: String) {
    FINISHING("Finishing"),
    PASSING("Passing"),
    DRIBBLING("Dribbling"),
    FIRST_TOUCH("First Touch")
}

private enum class FlightOption(val label: String) {
    CURL_IN("Curl In"),
    KNUCKLE("Knuckle"),
    DRIVEN("Driven"),
    LOFTED("Lofted")
}

private data class SimpleDrillConfig(
    val foot: FootOption = FootOption.RIGHT,
    val skill: SkillOption = SkillOption.FINISHING,
    val flight: FlightOption = FlightOption.CURL_IN
)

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
    var config by remember { mutableStateOf(SimpleDrillConfig()) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var importedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var recordedFilePath by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onEnterLandscapeCapture()
            screen = AppScreen.LANDSCAPE_CAPTURE
        }
    }

    val importVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            importedVideoUri = uri
            recordedFilePath = null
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
                        isRecording = activeRecording != null,
                        onToggleRecord = { videoCapture, currentFile ->
                            val current = activeRecording
                            if (current != null) {
                                try {
                                    current.stop()
                                } catch (_: Throwable) {
                                }
                                activeRecording = null
                                recordedFilePath = currentFile?.absolutePath
                                importedVideoUri = null
                                onEnterPortraitSetup()
                                screen = AppScreen.POST_REP_FEEDBACK
                            } else if (videoCapture != null) {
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
                PostRepFeedbackScreen(
                    config = config,
                    importedUri = importedVideoUri,
                    recordedPath = recordedFilePath,
                    onRecordAgain = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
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
    config: SimpleDrillConfig,
    onConfigChange: (SimpleDrillConfig) -> Unit,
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
            text = "Choose your foot, skill, and ball flight, then record in landscape or import a clip.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF94A3B8)
        )

        Text("1. Which foot?", color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FootOption.entries.forEach { foot ->
                FilterChip(
                    selected = config.foot == foot,
                    onClick = { onConfigChange(config.copy(foot = foot)) },
                    label = { Text(foot.label) }
                )
            }
        }

        Text("2. Skill focus", color = Color.White, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SkillOption.entries.forEach { skill ->
                FilterChip(
                    selected = config.skill == skill,
                    onClick = { onConfigChange(config.copy(skill = skill)) },
                    label = { Text(skill.label) }
                )
            }
        }

        Text("3. Ball flight intent", color = Color.White, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlightOption.entries.forEach { flight ->
                FilterChip(
                    selected = config.flight == flight,
                    onClick = { onConfigChange(config.copy(flight = flight)) },
                    label = { Text(flight.label) }
                )
            }
        }

        SimpleStrikeGuideCard(config = config)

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
                Text("Record Clip", color = Color.Black, fontWeight = FontWeight.Bold)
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
private fun SimpleStrikeGuideCard(config: SimpleDrillConfig) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121821), RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF263244), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "${config.foot.label} • ${config.skill.label} • ${config.flight.label}",
            color = Color(0xFF00E676),
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(Color(0xFF0B0F15), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(92.dp)) {
                val r = size.minDimension * 0.42f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(color = Color(0xFFF8FAFC), radius = r, center = c)
                drawCircle(color = Color(0xFF1E293B), radius = r, center = c, style = Stroke(3f))
                val targetShift = when (config.flight) {
                    FlightOption.CURL_IN -> Offset(r * 0.35f, -r * 0.1f)
                    FlightOption.KNUCKLE -> Offset(0f, 0f)
                    FlightOption.DRIVEN -> Offset(0f, r * 0.25f)
                    FlightOption.LOFTED -> Offset(0f, -r * 0.35f)
                }
                drawCircle(color = Color(0xFFFF3D00), radius = r * 0.22f, center = c + targetShift)
            }
        }
        Text(
            text = "Plant your non-kicking foot comfortably beside the ball and follow through cleanly toward your target.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1)
        )
    }
}

@Composable
private fun RotateToLandscapePrompt(
    config: SimpleDrillConfig,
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
            text = "Rotate your Pixel 9 to landscape to frame your ${config.skill.label.lowercase()} rep.",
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
    config: SimpleDrillConfig,
    isRecording: Boolean,
    onToggleRecord: (VideoCapture<Recorder>?, File?) -> Unit,
    onBackToSetup: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var latestFile by remember { mutableStateOf<File?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraProviderRef?.unbindAll()
            } catch (_: Throwable) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val previewView = androidx.camera.view.PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        cameraProviderRef = cameraProvider
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val recorder = Recorder.Builder()
                            .setQualitySelector(QualitySelector.from(Quality.FHD))
                            .build()
                        val vidCap = VideoCapture.withOutput(recorder)
                        videoCapture = vidCap

                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            vidCap
                        )
                    } catch (_: Throwable) {
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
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
            Text(
                text = "${config.foot.label} • ${config.skill.label} • ${config.flight.label}",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(onClick = onBackToSetup) {
                Text("Setup", color = Color.White)
            }
        }

        Button(
            onClick = {
                if (!isRecording) {
                    latestFile = File(context.cacheDir, "rep_${System.currentTimeMillis()}.mp4")
                }
                onToggleRecord(videoCapture, latestFile)
            },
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
                text = if (isRecording) "Stop Recording" else "Start Record",
                color = Color.Black,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PostRepFeedbackScreen(
    config: SimpleDrillConfig,
    importedUri: Uri?,
    recordedPath: String?,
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
            text = "Clip Ready",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Setup: ${config.foot.label} • ${config.skill.label} • ${config.flight.label}",
            color = Color(0xFF00E676),
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = when {
                recordedPath != null -> "Saved clip: $recordedPath"
                importedUri != null -> "Imported clip: $importedUri"
                else -> "Ready for next rep"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF94A3B8)
        )

        SimpleStrikeGuideCard(config = config)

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
                Text("Record Again", color = Color.Black, fontWeight = FontWeight.Bold)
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

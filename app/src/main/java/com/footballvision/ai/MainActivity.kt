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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

private val BgCanvas = Color(0xFF070B10)
private val CardSurface = Color(0xFF101722)
private val CardElevated = Color(0xFF162030)
private val BorderSubtle = Color(0xFF233044)
private val NeonPitch = Color(0xFF00E676)
private val NeonPitchDark = Color(0xFF00B248)
private val StrikeHot = Color(0xFFFF3D00)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)

private enum class AppScreen {
    PORTRAIT_SETUP,
    LANDSCAPE_CAPTURE,
    POST_REP_FEEDBACK
}

private enum class FootOption(val label: String, val shortTag: String) {
    RIGHT("Right Foot", "R-FOOT"),
    LEFT("Left Foot", "L-FOOT")
}

private enum class SkillOption(val label: String, val cue: String) {
    FINISHING("Finishing", "Lock the ankle, strike cleanly through the ball, and keep your head still on follow-through."),
    PASSING("Passing", "Plant your non-kicking foot beside the ball pointing toward the target with a firm inside/instep."),
    DRIBBLING("Dribbling", "Keep the ball close with soft, controlled touches and stay light on your toes."),
    FIRST_TOUCH("First Touch", "Cushion the ball on impact by relaxing the receiving foot slightly back into your lane.")
}

private enum class FlightOption(val label: String, val tag: String) {
    CURL_IN("Curl In", "SIDE SPIN"),
    KNUCKLE("Knuckle", "LOW SPIN"),
    DRIVEN("Driven", "FLAT / PACE"),
    LOFTED("Lofted", "ELEVATED")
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
        enableEdgeToEdge()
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
        } else {
            Toast.makeText(context, "Camera permission is required to record clips", Toast.LENGTH_SHORT).show()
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
        color = BgCanvas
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
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Brand Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(NeonPitch, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "FOOTBALL VISION AI",
                            color = NeonPitch,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.4.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Drill & Strike Setup",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    color = CardElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = "PIXEL 9 • 1080P",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Step 1: Foot Selector Card
            SectionCard(step = "01", title = "Kicking Foot") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FootOption.entries.forEach { foot ->
                        val selected = config.foot == foot
                        FilterChip(
                            selected = selected,
                            onClick = { onConfigChange(config.copy(foot = foot)) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = CardElevated,
                                labelColor = TextPrimary,
                                selectedContainerColor = NeonPitch,
                                selectedLabelColor = Color(0xFF041008)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = NeonPitch
                            ),
                            label = {
                                Text(
                                    text = foot.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            // Step 2: Skill Focus Card
            SectionCard(step = "02", title = "Skill Focus") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkillOption.entries.forEach { skill ->
                        val selected = config.skill == skill
                        FilterChip(
                            selected = selected,
                            onClick = { onConfigChange(config.copy(skill = skill)) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = CardElevated,
                                labelColor = TextPrimary,
                                selectedContainerColor = NeonPitch,
                                selectedLabelColor = Color(0xFF041008)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = NeonPitch
                            ),
                            label = {
                                Text(
                                    text = skill.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }

            // Step 3: Flight Intent Card
            SectionCard(step = "03", title = "Ball Flight Intent") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlightOption.entries.forEach { flight ->
                        val selected = config.flight == flight
                        FilterChip(
                            selected = selected,
                            onClick = { onConfigChange(config.copy(flight = flight)) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = CardElevated,
                                labelColor = TextPrimary,
                                selectedContainerColor = NeonPitch,
                                selectedLabelColor = Color(0xFF041008)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = BorderSubtle,
                                selectedBorderColor = NeonPitch
                            ),
                            label = {
                                Text(
                                    text = flight.label,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }

            // Strike Blueprint Preview Card
            StrikeBlueprintPreviewCard(config = config)
        }

        // Pinned Bottom Action Bar (never clips or overlaps nav bar)
        Surface(
            color = CardSurface,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartLandscapeRecord,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonPitch,
                        contentColor = Color(0xFF041008)
                    )
                ) {
                    Text(
                        text = "Record Clip",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onImportVideo,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Text(
                        text = "Import Video",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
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
private fun SectionCard(
    step: String,
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardSurface, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = step,
                color = NeonPitch,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        content()
    }
}

@Composable
private fun StrikeBlueprintPreviewCard(config: SimpleDrillConfig) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardSurface, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "STRIKE BLUEPRINT",
                color = NeonPitch,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "${config.foot.shortTag} • ${config.flight.tag}",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF0B111A), Color(0xFF080C12))
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
                .border(1.dp, Color(0xFF1B2638), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(96.dp)) {
                val r = size.minDimension * 0.41f
                val c = Offset(size.width / 2f, size.height / 2f)

                // Outer radar ring
                drawCircle(
                    color = Color(0x3300E676),
                    radius = r * 1.14f,
                    center = c,
                    style = Stroke(
                        width = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                )

                // Football body
                drawCircle(color = Color(0xFFF8FAFC), radius = r, center = c)
                drawCircle(color = Color(0xFF1E293B), radius = r, center = c, style = Stroke(3f))

                // Crosshairs
                drawLine(
                    color = Color(0x260F172A),
                    start = Offset(c.x - r, c.y),
                    end = Offset(c.x + r, c.y),
                    strokeWidth = 1.5f
                )
                drawLine(
                    color = Color(0x260F172A),
                    start = Offset(c.x, c.y - r),
                    end = Offset(c.x, c.y + r),
                    strokeWidth = 1.5f
                )

                // Strike contact point
                val targetShift = when (config.flight) {
                    FlightOption.CURL_IN -> Offset(r * 0.34f, -r * 0.08f)
                    FlightOption.KNUCKLE -> Offset(0f, 0f)
                    FlightOption.DRIVEN -> Offset(0f, r * 0.24f)
                    FlightOption.LOFTED -> Offset(0f, -r * 0.32f)
                }
                val contact = c + targetShift
                drawCircle(color = StrikeHot.copy(alpha = 0.28f), radius = r * 0.30f, center = contact)
                drawCircle(color = StrikeHot, radius = r * 0.16f, center = contact)
            }
        }

        Text(
            text = "${config.foot.label} • ${config.skill.label} • ${config.flight.label}",
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = config.skill.cue,
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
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
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "ROTATE TO LANDSCAPE",
            color = NeonPitch,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Turn Your Phone Sideways",
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Landscape framing gives full-body & ball-flight view for ${config.skill.label.lowercase()}.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(22.dp))
        OutlinedButton(
            onClick = onBackToSetup,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Text(
                text = "Back to Setup",
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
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
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .background(Color(0xB8070B10), RoundedCornerShape(12.dp))
                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${config.foot.label} • ${config.skill.label} • ${config.flight.label}",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            OutlinedButton(
                onClick = onBackToSetup,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Text(
                    text = "Setup",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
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
                .navigationBarsPadding()
                .padding(20.dp)
                .height(50.dp),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) Color(0xFFFF1744) else NeonPitch,
                contentColor = if (isRecording) Color.White else Color(0xFF041008)
            )
        ) {
            Text(
                text = if (isRecording) "Stop Recording" else "Start Record",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false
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
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "CLIP CAPTURED",
                color = NeonPitch,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp
            )
            Text(
                text = "Rep Ready for Review",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            SectionCard(step = "REP", title = "${config.foot.label} • ${config.skill.label} • ${config.flight.label}") {
                Text(
                    text = when {
                        recordedPath != null -> "Saved locally: $recordedPath"
                        importedUri != null -> "Imported URI: $importedUri"
                        else -> "Ready for next rep"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            StrikeBlueprintPreviewCard(config = config)
        }

        Surface(
            color = CardSurface,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRecordAgain,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonPitchDark,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = "Record Again",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onChangeDrill,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = "Change Drill",
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

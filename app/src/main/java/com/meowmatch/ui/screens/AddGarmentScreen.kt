package com.meowmatch.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meowmatch.R
import com.meowmatch.data.Category
import com.meowmatch.data.Garment
import com.meowmatch.data.GarmentColor
import com.meowmatch.data.MeasurementType
import com.meowmatch.data.Occasion
import com.meowmatch.data.Units
import com.meowmatch.domain.GarmentSuggestion
import com.meowmatch.domain.GarmentVisionAnalyzer
import com.meowmatch.domain.LiveScanTelemetry
import com.meowmatch.domain.OutfitEngine
import com.meowmatch.domain.ScannedGarmentAnalysis
import com.meowmatch.ui.components.ColorOptionPill
import com.meowmatch.ui.components.ColorSwatchDot
import com.meowmatch.ui.components.GarmentSilhouetteCanvas
import com.meowmatch.ui.components.GarmentVisualCard
import com.meowmatch.ui.components.MeasurementStepperRow
import com.meowmatch.ui.components.MeowFilterChip
import com.meowmatch.ui.components.PrimaryPillButton
import com.meowmatch.ui.theme.EspressoPlum
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Guided CameraX + Real-Time ML Kit Vision & Gemini Garment Scanner with:
 * - Live `MlKitAnalyzer` object lock-on brackets & real-time garment recognition HUD
 * - Tap-to-focus & fabric auto-exposure / white-balance metering (`FocusMeteringAction`)
 * - Zoom presets (`1×`, `1.5×`, `2×`) and front/back lens switching
 * - Optional pre-scan category lock (`Auto-detect` or specific wardrobe category)
 * - Multi-candidate review with confidence score, 1-tap alternative matches, detected photo palette,
 *   and Nano Banana Studio Cutout.
 */
@Composable
fun AddGarmentScreen(
    contentPadding: PaddingValues,
    units: Units,
    onCreatePhotoFile: () -> File,
    onImportPhoto: suspend (android.net.Uri, Category?) -> Pair<String, ScannedGarmentAnalysis>?,
    onAnalyzeCaptured: suspend (String, Category?) -> ScannedGarmentAnalysis,
    onEnhanceNanoBanana: suspend (String, String, Category, GarmentColor) -> Pair<String, Boolean>,
    onOpenGeminiBot: (scannedPhotoPath: String?, autoPrompt: String?) -> Unit,
    onSaveGarment: (
        name: String,
        category: Category,
        color: GarmentColor,
        occasions: Set<Occasion>,
        measurements: Map<MeasurementType, Double>,
        photoPath: String?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var flashEnabled by rememberSaveable { mutableStateOf(false) }
    var useFrontCamera by rememberSaveable { mutableStateOf(false) }
    var zoomRatio by rememberSaveable { mutableFloatStateOf(1.0f) }
    var scanCategoryHint by rememberSaveable { mutableStateOf<Category?>(null) }

    var inReviewMode by rememberSaveable { mutableStateOf(false) }
    var capturedPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var autoDetected by rememberSaveable { mutableStateOf(false) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var isRenderingNanoBanana by remember { mutableStateOf(false) }
    var nanoBananaApplied by rememberSaveable { mutableStateOf(false) }
    var stylingNote by rememberSaveable { mutableStateOf("") }
    var identifiedBy by rememberSaveable { mutableStateOf("") }
    var matchConfidence by rememberSaveable { mutableIntStateOf(0) }
    var detectedLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var detectedColors by remember { mutableStateOf<List<GarmentColor>>(emptyList()) }
    var alternatives by remember { mutableStateOf<List<GarmentSuggestion>>(emptyList()) }

    // Live CameraX viewfinder state
    var liveTelemetry by remember { mutableStateOf(LiveScanTelemetry()) }
    var activeCamera by remember { mutableStateOf<Camera?>(null) }
    var viewfinderSize by remember { mutableStateOf(IntSize.Zero) }
    var focusTapPoint by remember { mutableStateOf<Offset?>(null) }

    // Draft review fields
    var pieceName by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(Category.TOPS) }
    var selectedColor by rememberSaveable { mutableStateOf(GarmentColor.CREAM) }
    var selectedOccasions by remember { mutableStateOf(setOf(Occasion.CASUAL)) }
    val draftMeasurements = remember { mutableStateMapOf<MeasurementType, Double>() }
    var showMeasurements by rememberSaveable { mutableStateOf(false) }

    fun applyAnalysisToDraft(analysis: ScannedGarmentAnalysis) {
        pieceName = analysis.name
        selectedCategory = analysis.category
        selectedColor = analysis.color
        selectedOccasions = analysis.occasions
        stylingNote = analysis.stylingNote
        identifiedBy = analysis.identifiedBy
        matchConfidence = analysis.confidence
        detectedLabels = analysis.detectedLabels
        detectedColors = analysis.candidateColors
        alternatives = analysis.alternatives
        autoDetected = true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && !isAnalyzing) {
            scope.launch {
                isAnalyzing = true
                val result = runCatching { onImportPhoto(uri, scanCategoryHint) }.getOrNull()
                isAnalyzing = false
                if (result != null) {
                    val (path, analysis) = result
                    capturedPhotoPath = path
                    applyAnalysisToDraft(analysis)
                    nanoBananaApplied = false
                    inReviewMode = true
                }
            }
        }
    }

    // High-quality CameraX ImageCapture for accurate fabric weave & colour fidelity
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }

    LaunchedEffect(flashEnabled) {
        imageCapture.flashMode = if (flashEnabled) {
            ImageCapture.FLASH_MODE_ON
        } else {
            ImageCapture.FLASH_MODE_OFF
        }
    }

    LaunchedEffect(focusTapPoint) {
        if (focusTapPoint != null) {
            delay(1_250)
            focusTapPoint = null
        }
    }

    val currentFrontState by rememberUpdatedState(useFrontCamera)
    val currentHintState by rememberUpdatedState(scanCategoryHint)

    DisposableEffect(hasCameraPermission, inReviewMode, useFrontCamera, lifecycleOwner) {
        var provider: ProcessCameraProvider? = null
        var liveSession: GarmentVisionAnalyzer.LiveCameraAnalyzerSession? = null
        if (hasCameraPermission && !inReviewMode) {
            val future = ProcessCameraProvider.getInstance(context)
            val executor = ContextCompat.getMainExecutor(context)
            future.addListener({
                runCatching {
                    val camProvider = future.get()
                    provider = camProvider
                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider { req -> surfaceRequest = req }
                    }

                    val session = GarmentVisionAnalyzer.LiveCameraAnalyzerSession(
                        executor = executor,
                        isFrontCameraProvider = { currentFrontState },
                        categoryHintProvider = { currentHintState },
                        onTelemetry = { telemetry -> liveTelemetry = telemetry },
                    )
                    liveSession = session

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(executor, session)
                        }

                    val preferredSelector = if (useFrontCamera && camProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else if (camProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }

                    camProvider.unbindAll()
                    val boundCamera = runCatching {
                        camProvider.bindToLifecycle(
                            lifecycleOwner,
                            preferredSelector,
                            preview,
                            imageCapture,
                            imageAnalysis,
                        )
                    }.getOrElse {
                        // Graceful fallback for devices supporting at most 2 concurrent camera streams
                        camProvider.unbindAll()
                        camProvider.bindToLifecycle(
                            lifecycleOwner,
                            preferredSelector,
                            preview,
                            imageCapture,
                        )
                    }
                    activeCamera = boundCamera
                    zoomRatio = 1.0f
                    boundCamera.cameraControl.setZoomRatio(1.0f)
                }
            }, executor)
        }
        onDispose {
            activeCamera = null
            liveTelemetry = LiveScanTelemetry()
            liveSession?.close()
            provider?.unbindAll()
            surfaceRequest = null
        }
    }

    if (!inReviewMode) {
        // --- STEP 1: GUIDED LIVE VISION CAMERA SCANNER ---
        val detectedBox = liveTelemetry.boundingBoxNormalized
        val animLeft by animateFloatAsState(
            targetValue = detectedBox?.left?.coerceIn(0.06f, 0.42f) ?: 0.08f,
            animationSpec = tween(durationMillis = 240),
            label = "BracketLeft",
        )
        val animTop by animateFloatAsState(
            targetValue = detectedBox?.top?.coerceIn(0.08f, 0.42f) ?: 0.08f,
            animationSpec = tween(durationMillis = 240),
            label = "BracketTop",
        )
        val animRight by animateFloatAsState(
            targetValue = detectedBox?.right?.coerceIn(0.58f, 0.94f) ?: 0.92f,
            animationSpec = tween(durationMillis = 240),
            label = "BracketRight",
        )
        val animBottom by animateFloatAsState(
            targetValue = detectedBox?.bottom?.coerceIn(0.58f, 0.92f) ?: 0.92f,
            animationSpec = tween(durationMillis = 240),
            label = "BracketBottom",
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 16.dp,
                )
                .consumeWindowInsets(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.add_headline),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.add_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            // Quick launch pill for Gemini Bot + Pre-scan Category Lock chips
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Surface(
                    onClick = { onOpenGeminiBot(capturedPhotoPath, null) },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.gemini_bot_pill),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                MeowFilterChip(
                    label = stringResource(R.string.scan_mode_auto),
                    selected = scanCategoryHint == null,
                    onClick = { scanCategoryHint = null },
                )
                Category.entries.forEach { cat ->
                    MeowFilterChip(
                        label = stringResource(cat.label),
                        selected = scanCategoryHint == cat,
                        onClick = {
                            scanCategoryHint = if (scanCategoryHint == cat) null else cat
                        },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Viewfinder card with tap-to-focus, animated lock-on brackets, zoom & live ML Kit HUD
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.86f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFFA79682))
                    .onSizeChanged { viewfinderSize = it }
                    .pointerInput(activeCamera, viewfinderSize) {
                        detectTapGestures { tapOffset ->
                            val cam = activeCamera ?: return@detectTapGestures
                            val w = viewfinderSize.width.toFloat()
                            val h = viewfinderSize.height.toFloat()
                            if (w > 0f && h > 0f) {
                                focusTapPoint = tapOffset
                                val factory = SurfaceOrientedMeteringPointFactory(w, h)
                                val point = factory.createPoint(tapOffset.x, tapOffset.y)
                                val action = FocusMeteringAction.Builder(
                                    point,
                                    FocusMeteringAction.FLAG_AF or
                                        FocusMeteringAction.FLAG_AE or
                                        FocusMeteringAction.FLAG_AWB,
                                )
                                    .setAutoCancelDuration(4, TimeUnit.SECONDS)
                                    .build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                    },
            ) {
                val activeRequest = surfaceRequest
                if (hasCameraPermission && activeRequest != null) {
                    CameraXViewfinder(
                        surfaceRequest = activeRequest,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(44.dp),
                    ) {
                        GarmentSilhouetteCanvas(
                            category = scanCategoryHint ?: Category.TOPS,
                            garmentColor = GarmentColor.CREAM,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (!hasCameraPermission) {
                        Surface(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.94f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CameraAlt,
                                    contentDescription = null,
                                    tint = EspressoPlum,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.add_enable_camera),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = EspressoPlum,
                                )
                            }
                        }
                    }
                }

                // Top-left status badge (shows focus confirmation or photo preview pill)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.94f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = if (focusTapPoint != null) {
                                Icons.Outlined.CenterFocusStrong
                            } else {
                                Icons.Outlined.CameraAlt
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (focusTapPoint != null) R.string.scan_focus_metered else R.string.add_photo_preview
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = EspressoPlum,
                        )
                    }
                }

                // Top-right camera lens flip button (rear <-> front)
                if (hasCameraPermission) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(14.dp)
                            .size(38.dp),
                    ) {
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Cameraswitch,
                                contentDescription = stringResource(R.string.scan_flip_camera),
                                tint = EspressoPlum,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                // Dynamic lock-on corner brackets + tap-to-focus reticle
                val isLockedOn = liveTelemetry.detectedName != null
                val bracketColor = if (isLockedOn) Color(0xFFFFE7A0) else Color.White
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val arm = 26.dp.toPx()
                    val stroke = if (isLockedOn) 3.2.dp.toPx() else 2.5.dp.toPx()
                    val l = size.width * animLeft
                    val t = size.height * animTop
                    val r = size.width * animRight
                    val b = size.height * animBottom

                    // Top-left
                    drawLine(bracketColor, Offset(l, t + arm), Offset(l, t), stroke, StrokeCap.Round)
                    drawLine(bracketColor, Offset(l, t), Offset(l + arm, t), stroke, StrokeCap.Round)
                    // Top-right
                    drawLine(bracketColor, Offset(r - arm, t), Offset(r, t), stroke, StrokeCap.Round)
                    drawLine(bracketColor, Offset(r, t), Offset(r, t + arm), stroke, StrokeCap.Round)
                    // Bottom-left
                    drawLine(bracketColor, Offset(l, b - arm), Offset(l, b), stroke, StrokeCap.Round)
                    drawLine(bracketColor, Offset(l, b), Offset(l + arm, b), stroke, StrokeCap.Round)
                    // Bottom-right
                    drawLine(bracketColor, Offset(r - arm, b), Offset(r, b), stroke, StrokeCap.Round)
                    drawLine(bracketColor, Offset(r, b - arm), Offset(r, b), stroke, StrokeCap.Round)

                    // Tap-to-focus metering ring
                    focusTapPoint?.let { pt ->
                        drawCircle(
                            color = Color(0xFFFFE7A0),
                            radius = 24.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 2.2.dp.toPx()),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = 6.dp.toPx(),
                            center = pt,
                        )
                    }
                }

                // Zoom step selector (1x / 1.5x / 2x) above bottom HUD pill
                if (hasCameraPermission && activeCamera != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.42f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 56.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            listOf(1.0f to "1×", 1.5f to "1.5×", 2.0f to "2×").forEach { (ratio, label) ->
                                val selected = kotlin.math.abs(zoomRatio - ratio) < 0.1f
                                Surface(
                                    onClick = {
                                        zoomRatio = ratio
                                        activeCamera?.cameraControl?.setZoomRatio(ratio)
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) Color.White else Color.Transparent,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) EspressoPlum else Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom-center Live Recognition & Framing Coach HUD pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = EspressoPlum.copy(alpha = 0.93f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                ) {
                    when {
                        isAnalyzing -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.gemini_scanning_banner),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                            }
                        }

                        liveTelemetry.needsMoveCloser -> {
                            Text(
                                text = stringResource(R.string.scan_hint_move_closer),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFFFE7A0),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }

                        liveTelemetry.detectedName != null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFFFFE7A0),
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                val catSuffix = liveTelemetry.category?.let { " (${stringResource(it.label)})" }.orEmpty()
                                Text(
                                    text = stringResource(
                                        R.string.scan_live_detected,
                                        "${liveTelemetry.detectedName}$catSuffix",
                                        liveTelemetry.confidence,
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                            }
                        }

                        hasCameraPermission -> {
                            Text(
                                text = stringResource(R.string.scan_live_searching),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }

                        else -> {
                            Text(
                                text = stringResource(R.string.add_frame_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.add_light_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.add_light_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(16.dp))

            // 3 Intuitive Camera Controls (Fitts's Law: oversized Capture flanked by Import & Flash)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CameraSideAction(
                    icon = Icons.Outlined.PhotoLibrary,
                    label = stringResource(R.string.add_import_photo),
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                )

                // Oversized Capture shutter button with merged semantics
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = !isAnalyzing) {
                            if (hasCameraPermission && surfaceRequest != null) {
                                val outFile = onCreatePhotoFile()
                                val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                                val mainExec = ContextCompat.getMainExecutor(context)
                                val hintSnapshot = scanCategoryHint
                                imageCapture.takePicture(
                                    opts,
                                    mainExec,
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            scope.launch {
                                                isAnalyzing = true
                                                val analysis = runCatching {
                                                    onAnalyzeCaptured(outFile.absolutePath, hintSnapshot)
                                                }.getOrNull()
                                                isAnalyzing = false
                                                capturedPhotoPath = outFile.absolutePath
                                                if (analysis != null) {
                                                    applyAnalysisToDraft(analysis)
                                                } else {
                                                    autoDetected = false
                                                }
                                                nanoBananaApplied = false
                                                inReviewMode = true
                                            }
                                        }

                                        override fun onError(exc: ImageCaptureException) {
                                            outFile.delete()
                                            capturedPhotoPath = null
                                            autoDetected = false
                                            nanoBananaApplied = false
                                            stylingNote = ""
                                            identifiedBy = ""
                                            matchConfidence = 0
                                            detectedLabels = emptyList()
                                            detectedColors = emptyList()
                                            alternatives = emptyList()
                                            inReviewMode = true
                                        }
                                    },
                                )
                            } else {
                                capturedPhotoPath = null
                                selectedCategory = scanCategoryHint ?: Category.TOPS
                                autoDetected = false
                                nanoBananaApplied = false
                                stylingNote = ""
                                identifiedBy = ""
                                matchConfidence = 0
                                detectedLabels = emptyList()
                                detectedColors = emptyList()
                                alternatives = emptyList()
                                inReviewMode = true
                            }
                        }
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .padding(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.add_capture),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                CameraSideAction(
                    icon = if (flashEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                    label = stringResource(
                        if (flashEnabled) R.string.add_flash_on else R.string.add_flash_off
                    ),
                    onClick = { flashEnabled = !flashEnabled },
                )
            }

            TextButton(
                onClick = {
                    capturedPhotoPath = null
                    selectedCategory = scanCategoryHint ?: Category.TOPS
                    autoDetected = false
                    nanoBananaApplied = false
                    stylingNote = ""
                    identifiedBy = ""
                    matchConfidence = 0
                    detectedLabels = emptyList()
                    detectedColors = emptyList()
                    alternatives = emptyList()
                    inReviewMode = true
                },
            ) {
                Text(
                    text = stringResource(R.string.add_quick_manual),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    } else {
        // --- STEP 2: PRECISION IDENTIFY, REFINE & SAVE SHEET ---
        val colorLabel = stringResource(selectedColor.label)
        val catLabel = stringResource(selectedCategory.label)
        val fallbackName = stringResource(R.string.add_default_piece_name, colorLabel, catLabel)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 20.dp,
                )
                .consumeWindowInsets(contentPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.add_review_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                val activePathForReanalyze = capturedPhotoPath
                if (activePathForReanalyze != null) {
                    TextButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            scope.launch {
                                isAnalyzing = true
                                val refreshed = runCatching {
                                    onAnalyzeCaptured(activePathForReanalyze, selectedCategory)
                                }.getOrNull()
                                isAnalyzing = false
                                if (refreshed != null) {
                                    applyAnalysisToDraft(refreshed)
                                }
                            }
                        },
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.scan_reanalyze_btn),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            val previewGarment = Garment(
                id = "draft",
                name = pieceName.ifBlank { fallbackName },
                category = selectedCategory,
                color = selectedColor,
                photoPath = capturedPhotoPath,
                addedAt = 0L,
            )
            GarmentVisualCard(
                garment = previewGarment,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(214.dp),
            )

            if (autoDetected) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            ColorSwatchDot(color = selectedColor, size = 13.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (identifiedBy.isNotBlank() && matchConfidence > 0) {
                                    stringResource(R.string.scan_confidence_badge, identifiedBy, matchConfidence)
                                } else if (identifiedBy.isNotBlank()) {
                                    stringResource(R.string.gemini_identified_badge, identifiedBy)
                                } else {
                                    stringResource(R.string.add_auto_detected, colorLabel)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }

                    detectedLabels.forEach { rawTag ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Text(
                                text = rawTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // 1-Tap Alternative Garment Suggestions (e.g. Overshirt vs Shirt, Shorts vs Trousers)
                if (alternatives.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.scan_other_matches),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        alternatives.forEach { alt ->
                            val isChosen = pieceName.equals(alt.name, ignoreCase = true) &&
                                selectedCategory == alt.category
                            MeowFilterChip(
                                label = "${alt.name} · ${stringResource(alt.category.label)}",
                                selected = isChosen,
                                onClick = {
                                    pieceName = alt.name
                                    selectedCategory = alt.category
                                    selectedOccasions = alt.occasions
                                    draftMeasurements.clear()
                                },
                            )
                        }
                    }
                }

                if (stylingNote.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = stringResource(R.string.gemini_card_outfit_ready),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stylingNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Nano Banana Studio Cutout & Gemini Bot Mix-and-Match actions for scanned garments
            val activeScanPath = capturedPhotoPath
            if (activeScanPath != null) {
                Spacer(Modifier.height(12.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!isRenderingNanoBanana) {
                                scope.launch {
                                    isRenderingNanoBanana = true
                                    val enhanced = runCatching {
                                        onEnhanceNanoBanana(
                                            activeScanPath,
                                            pieceName.ifBlank { fallbackName },
                                            selectedCategory,
                                            selectedColor,
                                        )
                                    }.getOrNull()
                                    isRenderingNanoBanana = false
                                    if (enhanced != null) {
                                        capturedPhotoPath = enhanced.first
                                        nanoBananaApplied = true
                                    }
                                }
                            }
                        },
                        enabled = !isRenderingNanoBanana,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        if (isRenderingNanoBanana) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.gemini_nano_banana_working))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (nanoBananaApplied) {
                                        R.string.gemini_nano_banana_done
                                    } else {
                                        R.string.gemini_nano_banana_studio_btn
                                    }
                                ),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val itemTitle = pieceName.ifBlank { fallbackName }
                            onOpenGeminiBot(
                                capturedPhotoPath,
                                "Identify this scanned garment ($itemTitle), save it to my wardrobe, and mix and match an outfit around it.",
                            )
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.gemini_mix_with_bot_btn))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.add_piece_name),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = pieceName,
                onValueChange = { pieceName = it },
                placeholder = { Text(fallbackName) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.add_category_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Category.entries.forEach { cat ->
                    MeowFilterChip(
                        label = stringResource(cat.label),
                        selected = selectedCategory == cat,
                        onClick = {
                            selectedCategory = cat
                            draftMeasurements.clear()
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.add_occasions_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Occasion.entries.forEach { occ ->
                    val active = occ in selectedOccasions
                    MeowFilterChip(
                        label = stringResource(occ.label),
                        selected = active,
                        onClick = {
                            selectedOccasions = if (active) selectedOccasions - occ else selectedOccasions + occ
                        },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorSwatchDot(color = selectedColor, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.add_colour_label, colorLabel),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Quick-pick row for top colours extracted directly from the scanned garment photo
            if (detectedColors.size > 1) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.scan_detected_colors),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    detectedColors.forEach { dc ->
                        ColorOptionPill(
                            color = dc,
                            selected = selectedColor == dc,
                            onClick = { selectedColor = dc },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                GarmentColor.entries.forEach { gc ->
                    ColorOptionPill(
                        color = gc,
                        selected = selectedColor == gc,
                        onClick = { selectedColor = gc },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            TextButton(onClick = { showMeasurements = !showMeasurements }) {
                Text(
                    text = stringResource(R.string.add_measurements_optional) +
                        if (showMeasurements) " ▲" else " ▼",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            if (showMeasurements) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    selectedCategory.measurements.forEach { mType ->
                        MeasurementStepperRow(
                            label = stringResource(mType.label),
                            valueCm = draftMeasurements[mType],
                            startCm = mType.start,
                            isLength = mType.isLength,
                            units = units,
                            stepCm = OutfitEngine.stepCm(mType, units),
                            onChange = { next ->
                                if (next == null) draftMeasurements.remove(mType)
                                else draftMeasurements[mType] = next
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = {
                        capturedPhotoPath?.let { File(it).delete() }
                        capturedPhotoPath = null
                        nanoBananaApplied = false
                        stylingNote = ""
                        identifiedBy = ""
                        matchConfidence = 0
                        detectedLabels = emptyList()
                        detectedColors = emptyList()
                        alternatives = emptyList()
                        inReviewMode = false
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.secondary,
                    ),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(52.dp),
                ) {
                    Text(stringResource(R.string.add_retake))
                }

                PrimaryPillButton(
                    text = stringResource(R.string.add_save_to_wardrobe),
                    onClick = {
                        onSaveGarment(
                            pieceName.ifBlank { fallbackName },
                            selectedCategory,
                            selectedColor,
                            selectedOccasions,
                            draftMeasurements.toMap(),
                            capturedPhotoPath,
                        )
                        // Reset draft for next capture
                        pieceName = ""
                        capturedPhotoPath = null
                        nanoBananaApplied = false
                        stylingNote = ""
                        identifiedBy = ""
                        matchConfidence = 0
                        detectedLabels = emptyList()
                        detectedColors = emptyList()
                        alternatives = emptyList()
                        draftMeasurements.clear()
                        inReviewMode = false
                    },
                    modifier = Modifier.weight(1.4f),
                )
            }
        }
    }
}

@Composable
private fun CameraSideAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

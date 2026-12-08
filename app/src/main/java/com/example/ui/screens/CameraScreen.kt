package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface as AndroidSurface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.CameraFlashMode
import com.example.data.GeoFormatters
import com.example.data.GpsPhotoEntity
import com.example.data.SurveyLookupStatus
import com.example.data.SurveySearchRadius
import com.example.data.resolveEffectiveSurveyNumber
import com.example.data.resolveSurveyLabelPrefix
import com.example.service.GpsSettingsHelper
import com.example.service.PermissionHelper
import com.example.service.StateLandRecordPortalHelper
import com.example.ui.components.CameraFlashModeSelectorBar
import com.example.ui.components.CameraFlashTogglePill
import com.example.ui.components.CameraFocusReticleOverlay
import com.example.ui.components.CameraFocusState
import com.example.ui.components.CameraPinchZoomHudBadge
import com.example.ui.components.CameraTimestampSelectorBar
import com.example.ui.components.CameraZoomControlBar
import com.example.ui.components.CameraZoomMath
import com.example.ui.components.FocusModeStatusChip
import com.example.ui.components.GpsAccuracyDetailCard
import com.example.ui.components.GpsAccuracyIndicatorPill
import com.example.ui.components.GpsDisabledPromptBanner
import com.example.ui.components.LiveStampOverlay
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel
import com.example.viewmodel.toCameraFlashMode
import com.example.viewmodel.toImageCaptureFlashMode
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    viewModel: GeoLensViewModel,
    onOpenPhotoDetail: (Long) -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val extended = LocalGeoLensColors.current

    val telemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val stampConfig by viewModel.stampConfig.collectAsStateWithLifecycle()
    val controls by viewModel.cameraControls.collectAsStateWithLifecycle()
    val latestPhoto: GpsPhotoEntity? by viewModel.latestPhoto.collectAsStateWithLifecycle()

    fun checkCameraGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun checkLocationGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    var hasCameraPermission by remember { mutableStateOf(checkCameraGranted()) }
    var hasLocationPermission by remember { mutableStateOf(checkLocationGranted()) }
    var isGpsEnabled by remember { mutableStateOf(GpsSettingsHelper.isGpsEnabled(context)) }
    var hasRequestedOnce by rememberSaveable { mutableStateOf(false) }
    var hasCheckedGpsOnLaunch by rememberSaveable { mutableStateOf(false) }
    var showGpsEnableFallbackDialog by remember { mutableStateOf(false) }

    val gpsEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val enabledNow = result.resultCode == Activity.RESULT_OK || GpsSettingsHelper.isGpsEnabled(context)
        isGpsEnabled = enabledNow
        if (enabledNow) {
            showGpsEnableFallbackDialog = false
            if (checkLocationGranted()) {
                viewModel.startLocationTracking()
                viewModel.refreshGpsFix()
            }
        }
    }

    fun checkAndPromptEnableGps() {
        val enabledNow = GpsSettingsHelper.isGpsEnabled(context)
        isGpsEnabled = enabledNow
        if (enabledNow) {
            showGpsEnableFallbackDialog = false
            if (checkLocationGranted()) {
                viewModel.startLocationTracking()
            }
            return
        }
        GpsSettingsHelper.checkAndRequestEnableGps(
            context = context,
            onAlreadyEnabled = {
                isGpsEnabled = true
                showGpsEnableFallbackDialog = false
                if (checkLocationGranted()) {
                    viewModel.startLocationTracking()
                }
            },
            onResolutionRequired = { intentSenderRequest ->
                runCatching {
                    gpsEnableLauncher.launch(intentSenderRequest)
                }.onFailure {
                    showGpsEnableFallbackDialog = true
                }
            },
            onFallbackSettingsNeeded = {
                showGpsEnableFallbackDialog = true
            },
        )
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasRequestedOnce = true
        hasCameraPermission = result[Manifest.permission.CAMERA] == true || checkCameraGranted()
        hasLocationPermission = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            checkLocationGranted()
        isGpsEnabled = GpsSettingsHelper.isGpsEnabled(context)
        if (hasLocationPermission && !isGpsEnabled) {
            checkAndPromptEnableGps()
        }
    }

    /**
     * Requests ONLY permissions that are not already granted by Android.
     * Returns true if a system permission prompt was launched, or false if all
     * requested permissions were already received.
     */
    fun requestMissingPermissions(
        includeCamera: Boolean,
        includeLocation: Boolean,
    ): Boolean {
        val cameraGrantedNow = checkCameraGranted()
        val locationGrantedNow = checkLocationGranted()
        hasCameraPermission = cameraGrantedNow
        hasLocationPermission = locationGrantedNow

        val missing = PermissionHelper.resolveMissingPermissions(
            cameraGranted = cameraGrantedNow,
            locationGranted = locationGrantedNow,
            includeCamera = includeCamera,
            includeLocation = includeLocation,
        ).filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) !=
                PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            if (locationGrantedNow && GpsSettingsHelper.isGpsEnabled(context)) {
                viewModel.startLocationTracking()
            }
            return false
        }
        permissionsLauncher.launch(missing.toTypedArray())
        return true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.importAndStampPhoto(uri)
        }
    }

    // Listen to live OS GPS/Location provider toggle changes (e.g. Quick Settings)
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val enabledNow = GpsSettingsHelper.isGpsEnabled(context)
                val wasDisabled = !isGpsEnabled
                isGpsEnabled = enabledNow
                if (enabledNow) {
                    showGpsEnableFallbackDialog = false
                    if (checkLocationGranted()) {
                        viewModel.startLocationTracking()
                        if (wasDisabled) {
                            viewModel.refreshGpsFix()
                        }
                    }
                } else {
                    viewModel.stopLocationTracking()
                }
            }
        }
        val filter = IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION).apply {
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Re-check permissions & GPS state on start/resume (e.g. returning from system settings) & manage sensors
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    hasCameraPermission = checkCameraGranted()
                    hasLocationPermission = checkLocationGranted()
                    isGpsEnabled = GpsSettingsHelper.isGpsEnabled(context)
                }
                Lifecycle.Event.ON_RESUME -> {
                    hasCameraPermission = checkCameraGranted()
                    hasLocationPermission = checkLocationGranted()
                    val gpsOnNow = GpsSettingsHelper.isGpsEnabled(context)
                    isGpsEnabled = gpsOnNow
                    if (gpsOnNow) {
                        showGpsEnableFallbackDialog = false
                    }
                    viewModel.startClockTicker()
                    viewModel.startCompass()
                    if (hasLocationPermission && gpsOnNow) {
                        viewModel.startLocationTracking()
                    } else {
                        viewModel.stopLocationTracking()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.stopClockTicker()
                    viewModel.stopCompass()
                    viewModel.stopLocationTracking()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopClockTicker()
            viewModel.stopCompass()
            viewModel.stopLocationTracking()
        }
    }

    // First check whether GPS is ON when opening the camera; if OFF, ask user to turn it ON once
    LaunchedEffect(Unit) {
        val gpsOnNow = GpsSettingsHelper.isGpsEnabled(context)
        isGpsEnabled = gpsOnNow
        if (!gpsOnNow && !hasCheckedGpsOnLaunch) {
            hasCheckedGpsOnLaunch = true
            checkAndPromptEnableGps()
        }
    }

    LaunchedEffect(hasLocationPermission, isGpsEnabled) {
        if (hasLocationPermission && isGpsEnabled) {
            viewModel.startLocationTracking()
        } else {
            viewModel.stopLocationTracking()
        }
    }

    if (showGpsEnableFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showGpsEnableFallbackDialog = false },
            title = { Text(stringResource(R.string.gps_enable_dialog_title)) },
            text = { Text(stringResource(R.string.gps_enable_dialog_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showGpsEnableFallbackDialog = false
                        GpsSettingsHelper.openDeviceLocationSettings(context)
                    },
                    modifier = Modifier.testTag("gps_enable_dialog_confirm_button"),
                ) {
                    Text(stringResource(R.string.gps_enable_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showGpsEnableFallbackDialog = false },
                    modifier = Modifier.testTag("gps_enable_dialog_dismiss_button"),
                ) {
                    Text(stringResource(R.string.gps_enable_dialog_dismiss))
                }
            },
        )
    }

    var shutterFlashVisible by remember { mutableStateOf(false) }
    LaunchedEffect(shutterFlashVisible) {
        if (shutterFlashVisible) {
            delay(130L)
            shutterFlashVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (!hasCameraPermission) {
            CameraPermissionGate(
                hasRequestedOnce = hasRequestedOnce,
                hasLocationPermission = hasLocationPermission,
                onRequestPermissions = {
                    requestMissingPermissions(
                        includeCamera = true,
                        includeLocation = true,
                    )
                },
                onOpenSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                    context.startActivity(intent)
                },
                onImportPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )
        } else {
            val previewView = remember {
                PreviewView(context).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    isClickable = false
                    isFocusable = false
                }
            }
            val captureExecutor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(captureExecutor) {
                onDispose { captureExecutor.shutdown() }
            }
            var boundCamera by remember { mutableStateOf<Camera?>(null) }
            var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
            var currentZoom by remember { mutableFloatStateOf(1f) }
            var hardwareMinZoom by remember { mutableFloatStateOf(1f) }
            var hardwareMaxZoom by remember { mutableFloatStateOf(4f) }
            val effectiveZoomRange = remember(hardwareMinZoom, hardwareMaxZoom) {
                CameraZoomMath.resolveEffectiveZoomRange(hardwareMinZoom, hardwareMaxZoom)
            }
            val minZoom = effectiveZoomRange.minZoom
            val maxZoom = effectiveZoomRange.maxZoom
            val useSoftwareZoom = effectiveZoomRange.useSoftwareZoom
            var showZoomSlider by remember { mutableStateOf(false) }
            var zoomHudVisible by remember { mutableStateOf(false) }
            var zoomHudToken by remember { mutableIntStateOf(0) }
            var isPinchingZoom by remember { mutableStateOf(false) }
            var lastUserZoomApplyMs by remember { mutableStateOf(0L) }
            var hasFlashUnit by remember { mutableStateOf(false) }
            var torchEnabled by remember { mutableStateOf(false) }
            var showFlashSelector by remember { mutableStateOf(false) }
            var showExposureSlider by remember { mutableStateOf(false) }
            var showGpsAccuracyDetails by remember { mutableStateOf(false) }
            var showTimestampSelector by remember { mutableStateOf(false) }
            var exposureIndex by remember { mutableIntStateOf(0) }
            var minExposureIndex by remember { mutableIntStateOf(0) }
            var maxExposureIndex by remember { mutableIntStateOf(0) }
            var exposureStepEv by remember { mutableFloatStateOf(0.5f) }
            var continuousAfSupported by remember { mutableStateOf(true) }
            var focusState by remember { mutableStateOf<CameraFocusState>(CameraFocusState.Continuous) }
            var focusRequestToken by remember { mutableIntStateOf(0) }
            var cameraErrorMessage by remember { mutableStateOf<String?>(null) }

            fun applyCameraZoom(targetZoom: Float) {
                val range = CameraZoomMath.resolveEffectiveZoomRange(hardwareMinZoom, hardwareMaxZoom)
                val clamped = CameraZoomMath.clampCameraZoom(targetZoom, range.minZoom, range.maxZoom)
                currentZoom = clamped
                lastUserZoomApplyMs = System.currentTimeMillis()
                if (!range.useSoftwareZoom) {
                    boundCamera?.cameraControl?.setZoomRatio(clamped)
                }
                zoomHudVisible = true
                zoomHudToken += 1
            }

            // Auto-hide the floating zoom magnification badge shortly after zoom ends
            LaunchedEffect(zoomHudToken) {
                if (zoomHudVisible) {
                    delay(1400L)
                    zoomHudVisible = false
                }
            }

            // Keep min/max/current zoom synced live with CameraX hardware ZoomState without fighting active pinch gestures
            DisposableEffect(boundCamera, lifecycleOwner) {
                val zoomLiveData = boundCamera?.cameraInfo?.zoomState
                val observer = Observer<ZoomState> { state ->
                    hardwareMinZoom = state.minZoomRatio
                    hardwareMaxZoom = state.maxZoomRatio
                    val range = CameraZoomMath.resolveEffectiveZoomRange(
                        state.minZoomRatio,
                        state.maxZoomRatio,
                    )
                    if (!range.useSoftwareZoom) {
                        val recentlyAdjusted = isPinchingZoom ||
                            (System.currentTimeMillis() - lastUserZoomApplyMs) < 300L
                        if (!recentlyAdjusted && abs(state.zoomRatio - currentZoom) > 0.02f) {
                            currentZoom = state.zoomRatio
                        }
                    } else {
                        currentZoom = CameraZoomMath.clampCameraZoom(currentZoom, range.minZoom, range.maxZoom)
                    }
                }
                zoomLiveData?.observe(lifecycleOwner, observer)
                onDispose {
                    zoomLiveData?.removeObserver(observer)
                }
            }

            // Auto-hide transient tap-to-focus reticle as CameraX smoothly resumes Continuous AF
            LaunchedEffect(focusState) {
                when (val state = focusState) {
                    is CameraFocusState.Locked -> {
                        if (!state.persistentLock) {
                            delay(1800L)
                            focusState = CameraFocusState.Continuous
                        }
                    }
                    is CameraFocusState.Failed -> {
                        delay(1100L)
                        focusState = CameraFocusState.Continuous
                    }
                    else -> Unit
                }
            }

            fun triggerTapFocus(offset: Offset, persistentLock: Boolean) {
                val camera = boundCamera ?: return
                focusRequestToken += 1
                val requestId = focusRequestToken
                focusState = CameraFocusState.Focusing(offset = offset, persistentLock = persistentLock)

                val meteringPoint = previewView.meteringPointFactory.createPoint(
                    offset.x,
                    offset.y,
                    0.15f,
                )
                val actionBuilder = FocusMeteringAction.Builder(
                    meteringPoint,
                    FocusMeteringAction.FLAG_AF or
                        FocusMeteringAction.FLAG_AE or
                        FocusMeteringAction.FLAG_AWB,
                )
                if (persistentLock) {
                    actionBuilder.disableAutoCancel()
                } else {
                    actionBuilder.setAutoCancelDuration(4, TimeUnit.SECONDS)
                }

                val future = camera.cameraControl.startFocusAndMetering(actionBuilder.build())
                future.addListener(
                    {
                        if (requestId != focusRequestToken) return@addListener
                        val succeeded = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                        focusState = if (succeeded || persistentLock) {
                            CameraFocusState.Locked(offset = offset, persistentLock = persistentLock)
                        } else {
                            CameraFocusState.Failed(offset = offset)
                        }
                    },
                    ContextCompat.getMainExecutor(context),
                )
            }

            fun resetToContinuousAutoFocus() {
                focusRequestToken += 1
                focusState = CameraFocusState.Continuous
                boundCamera?.cameraControl?.cancelFocusAndMetering()
            }

            // Track physical device orientation so landscape & portrait captures stay upright
            DisposableEffect(context, imageCapture) {
                val orientationListener = object : OrientationEventListener(context) {
                    override fun onOrientationChanged(orientation: Int) {
                        if (orientation == ORIENTATION_UNKNOWN) return
                        val targetRotation = when (orientation) {
                            in 45..134 -> AndroidSurface.ROTATION_270
                            in 135..224 -> AndroidSurface.ROTATION_180
                            in 225..314 -> AndroidSurface.ROTATION_90
                            else -> AndroidSurface.ROTATION_0
                        }
                        imageCapture?.targetRotation = targetRotation
                    }
                }
                if (orientationListener.canDetectOrientation()) {
                    orientationListener.enable()
                }
                onDispose {
                    orientationListener.disable()
                }
            }

            // Bind CameraX with Continuous Auto-Focus on Preview + Maximize-Quality Capture
            DisposableEffect(controls.lensFacing, lifecycleOwner) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val executor = ContextCompat.getMainExecutor(context)
                var cameraProvider: ProcessCameraProvider? = null

                val listener = Runnable {
                    runCatching {
                        cameraProvider = cameraProviderFuture.get()
                        val previewResolutionSelector = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .build()
                        val captureResolutionSelector = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(2560, 1920),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build()

                        val displayRotation = previewView.display?.rotation ?: AndroidSurface.ROTATION_0
                        val previewBuilder = Preview.Builder()
                            .setResolutionSelector(previewResolutionSelector)
                            .setTargetRotation(displayRotation)

                        // Enable Continuous Picture Auto-Focus directly on the repeating Preview session
                        applyContinuousAutoFocusPreview(previewBuilder)

                        val preview = previewBuilder.build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                        val captureBuilder = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setJpegQuality(92)
                            .setResolutionSelector(captureResolutionSelector)
                            .setTargetRotation(displayRotation)
                            .setFlashMode(controls.flashMode)

                        // Fast ISP noise reduction & edge sharpening + continuous AF for crisp, instant captures
                        applyFastSharpCaptureOptions(captureBuilder)

                        val capture = captureBuilder.build()
                        val selector = CameraSelector.Builder()
                            .requireLensFacing(controls.lensFacing)
                            .build()

                        cameraProvider?.unbindAll()
                        val camera = cameraProvider?.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            capture,
                        )
                        boundCamera = camera
                        imageCapture = capture
                        cameraErrorMessage = null
                        torchEnabled = false
                        showFlashSelector = false
                        showGpsAccuracyDetails = false
                        showTimestampSelector = false
                        focusState = CameraFocusState.Continuous
                        val lensHasFlash = camera?.cameraInfo?.hasFlashUnit() == true
                        hasFlashUnit = lensHasFlash
                        capture.flashMode = if (lensHasFlash) {
                            controls.flashMode
                        } else {
                            ImageCapture.FLASH_MODE_OFF
                        }
                        continuousAfSupported = camera?.let { cam ->
                            isContinuousAutoFocusSupported(cam)
                        } ?: false
                        // Ensure Continuous Auto-Focus starts immediately without any stale lock
                        camera?.cameraControl?.cancelFocusAndMetering()
                        val initialZoomState = camera?.cameraInfo?.zoomState?.value
                        if (initialZoomState != null) {
                            hardwareMinZoom = initialZoomState.minZoomRatio
                            hardwareMaxZoom = initialZoomState.maxZoomRatio
                            val range = CameraZoomMath.resolveEffectiveZoomRange(
                                initialZoomState.minZoomRatio,
                                initialZoomState.maxZoomRatio,
                            )
                            currentZoom = if (range.useSoftwareZoom) 1f else initialZoomState.zoomRatio
                        } else {
                            hardwareMinZoom = 1f
                            hardwareMaxZoom = 1f
                            currentZoom = 1f
                        }
                        camera?.cameraInfo?.exposureState?.let { exp ->
                            if (exp.isExposureCompensationSupported) {
                                minExposureIndex = exp.exposureCompensationRange.lower
                                maxExposureIndex = exp.exposureCompensationRange.upper
                                exposureStepEv = exp.exposureCompensationStep.toFloat()
                                exposureIndex = exp.exposureCompensationIndex
                            } else {
                                minExposureIndex = 0
                                maxExposureIndex = 0
                                exposureIndex = 0
                            }
                        }
                    }.onFailure { err ->
                        cameraErrorMessage = err.localizedMessage ?: "Camera unavailable on this device"
                    }
                }
                cameraProviderFuture.addListener(listener, executor)

                onDispose {
                    runCatching { cameraProvider?.unbindAll() }
                }
            }

            // Sync flash mode changes onto active CameraX ImageCapture use case
            LaunchedEffect(controls.flashMode, imageCapture, hasFlashUnit) {
                imageCapture?.flashMode = if (hasFlashUnit) {
                    controls.flashMode
                } else {
                    ImageCapture.FLASH_MODE_OFF
                }
            }

            // Camera Viewfinder Surface:
            // Dedicated transparent gesture layer sits ABOVE PreviewView so AndroidView never steals touch events.
            // Reads live Compose Snapshot states directly inside pointerInput so rapid pinch events never drop deltas.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = if (useSoftwareZoom) currentZoom else 1f,
                            scaleY = if (useSoftwareZoom) currentZoom else 1f,
                        ),
                )

                // Dedicated full-screen touch overlay above PreviewView (underneath HUD buttons)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            var lastTapTimeMs = 0L
                            var lastTapPos = Offset.Zero
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downPos = firstDown.position
                                val downTimeMs = System.currentTimeMillis()
                                var hadMultiTouch = false
                                var movedBeyondSlop = false
                                var longPressTriggered = false
                                val touchSlop = viewConfiguration.touchSlop
                                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis

                                try {
                                    while (true) {
                                        val event = if (!hadMultiTouch && !movedBeyondSlop && !longPressTriggered) {
                                            val remainingMs = (longPressTimeout - (System.currentTimeMillis() - downTimeMs))
                                                .coerceAtLeast(1L)
                                            withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                                        } else {
                                            awaitPointerEvent()
                                        }

                                        if (event == null) {
                                            // Finger held still past longPressTimeout -> trigger persistent AF/AE lock
                                            longPressTriggered = true
                                            triggerTapFocus(offset = downPos, persistentLock = true)
                                            continue
                                        }

                                        val pressedChanges = event.changes.filter { it.pressed }
                                        if (pressedChanges.isEmpty()) {
                                            break
                                        }

                                        if (pressedChanges.size >= 2) {
                                            if (!hadMultiTouch) {
                                                hadMultiTouch = true
                                                isPinchingZoom = true
                                            }
                                            val zoomChange = event.calculateZoom()
                                            if (zoomChange.isFinite() && zoomChange != 1f) {
                                                applyCameraZoom(currentZoom * zoomChange)
                                            }
                                            event.changes.forEach { it.consume() }
                                        } else if (pressedChanges.size == 1 && !hadMultiTouch) {
                                            val currentPos = pressedChanges.first().position
                                            if ((currentPos - downPos).getDistance() > touchSlop) {
                                                movedBeyondSlop = true
                                            }
                                        }
                                    }
                                } finally {
                                    if (isPinchingZoom) {
                                        isPinchingZoom = false
                                    }
                                }

                                if (!hadMultiTouch && !movedBeyondSlop && !longPressTriggered) {
                                    val now = System.currentTimeMillis()
                                    val isDoubleTap = (now - lastTapTimeMs) <= doubleTapTimeout &&
                                        (downPos - lastTapPos).getDistance() <= touchSlop * 4f
                                    if (isDoubleTap) {
                                        lastTapTimeMs = 0L
                                        val range = CameraZoomMath.resolveEffectiveZoomRange(
                                            hardwareMinZoom,
                                            hardwareMaxZoom,
                                        )
                                        val nextZoom = CameraZoomMath.toggleDoubleTapCameraZoom(
                                            currentZoom = currentZoom,
                                            minZoom = range.minZoom,
                                            maxZoom = range.maxZoom,
                                        )
                                        applyCameraZoom(nextZoom)
                                    } else {
                                        lastTapTimeMs = now
                                        lastTapPos = downPos
                                        triggerTapFocus(offset = downPos, persistentLock = false)
                                    }
                                }
                            }
                        }
                        .testTag("camera_touch_zoom_layer"),
                )

                // Optional Surveyor Grid Overlay
                if (controls.showGrid) {
                    SurveyorGridOverlay(
                        gridColor = extended.crosshair,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Animated Tap-to-Focus & AF/AE Lock Reticle
                CameraFocusReticleOverlay(focusState = focusState)

                // Live Pinch / Slider Magnification HUD Badge
                CameraPinchZoomHudBadge(
                    zoomRatio = currentZoom,
                    visible = zoomHudVisible,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 120.dp),
                )

                // Error fallback if camera hardware is unavailable
                cameraErrorMessage?.let { errText ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    ) {
                        Text(
                            text = errText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(16.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Top Instrument HUD Bar + Quick Survey No. Chip
                var showSurveyDialog by remember { mutableStateOf(false) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .align(Alignment.TopCenter),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GpsAccuracyIndicatorPill(
                            hasLocationPermission = hasLocationPermission,
                            isGpsEnabled = isGpsEnabled,
                            telemetry = telemetry,
                            unitSystem = stampConfig.unitSystem,
                            expanded = showGpsAccuracyDetails && hasLocationPermission && isGpsEnabled,
                            onClick = {
                                if (!isGpsEnabled) {
                                    checkAndPromptEnableGps()
                                } else {
                                    val launchedPrompt = requestMissingPermissions(
                                        includeCamera = false,
                                        includeLocation = true,
                                    )
                                    if (!launchedPrompt) {
                                        showGpsAccuracyDetails = !showGpsAccuracyDetails
                                        if (showGpsAccuracyDetails) {
                                            showFlashSelector = false
                                            showExposureSlider = false
                                            showTimestampSelector = false
                                        }
                                    }
                                }
                            },
                        )

                        val activeFlashMode = controls.flashMode.toCameraFlashMode()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CameraFlashTogglePill(
                                flashMode = activeFlashMode,
                                hasFlashUnit = hasFlashUnit,
                                expanded = showFlashSelector && hasFlashUnit,
                                onClick = {
                                    if (!hasFlashUnit) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.flash_unavailable),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        showFlashSelector = !showFlashSelector
                                        if (showFlashSelector) {
                                            showExposureSlider = false
                                            showGpsAccuracyDetails = false
                                            showTimestampSelector = false
                                        }
                                    }
                                },
                            )

                            HudIconButton(
                                onClick = { viewModel.toggleGrid() },
                                contentDescription = stringResource(R.string.cd_grid_toggle),
                                testTag = "camera_grid_button",
                            ) {
                                Icon(
                                    imageVector = if (controls.showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                                    contentDescription = stringResource(R.string.cd_grid_toggle),
                                    tint = if (controls.showGrid) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // Non-blocking prompt when device GPS is turned off
                    GpsDisabledPromptBanner(
                        visible = !isGpsEnabled,
                        onTurnOnGps = { checkAndPromptEnableGps() },
                    )

                    // Expandable GPS Signal Accuracy Detail & Refresh Card
                    GpsAccuracyDetailCard(
                        visible = showGpsAccuracyDetails,
                        hasLocationPermission = hasLocationPermission,
                        isGpsEnabled = isGpsEnabled,
                        telemetry = telemetry,
                        unitSystem = stampConfig.unitSystem,
                        onRefreshGps = { viewModel.refreshGpsFix() },
                    )

                    // Expandable Camera Flash Mode Segmented Selector (Auto / On / Off)
                    CameraFlashModeSelectorBar(
                        visible = showFlashSelector && hasFlashUnit,
                        selectedMode = controls.flashMode.toCameraFlashMode(),
                        onSelectMode = { mode ->
                            viewModel.setFlashMode(mode)
                            imageCapture?.flashMode = mode.toImageCaptureFlashMode()
                            if (mode != CameraFlashMode.OFF && torchEnabled) {
                                torchEnabled = false
                                boundCamera?.cameraControl?.enableTorch(false)
                            }
                            showFlashSelector = false
                        },
                    )

                    // Second HUD Row: Survey No. Chip + Exposure (EV) & Torch Controls
                    val effectiveSurvey = resolveEffectiveSurveyNumber(telemetry, stampConfig)
                    val surveyPrefix = resolveSurveyLabelPrefix(telemetry, stampConfig)
                    val isLookingUpSurvey = stampConfig.showSurveyNumber &&
                        stampConfig.autoFetchSurveyNumber &&
                        stampConfig.surveyNumber.isBlank() &&
                        telemetry.surveyLookupStatus == SurveyLookupStatus.LOOKING_UP

                    val chipText = when {
                        !stampConfig.showSurveyNumber -> stringResource(R.string.survey_number_chip_off)
                        effectiveSurvey.isNotEmpty() -> {
                            val suffix = if (stampConfig.surveyNumber.isBlank()) " (Auto)" else ""
                            val label = if (surveyPrefix == "PLOT / REF") "Plot/Ref" else "Survey No"
                            "$label: $effectiveSurvey$suffix"
                        }
                        isLookingUpSurvey -> "Checking GIS sources…"
                        !telemetry.hasFix -> "Survey No: Waiting GPS…"
                        telemetry.villageOrWard.isNotBlank() -> "Survey: N/A • ${telemetry.villageOrWard}"
                        else -> "Survey No: N/A • Tap"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { showSurveyDialog = true }
                                .testTag("camera_survey_number_chip"),
                            shape = RoundedCornerShape(999.dp),
                            color = extended.hudScrim,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (stampConfig.showSurveyNumber && effectiveSurvey.isNotEmpty()) {
                                    extended.gpsLock.copy(alpha = 0.75f)
                                } else if (stampConfig.showSurveyNumber) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                } else {
                                    extended.hudBorder
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isLookingUpSurvey) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Tag,
                                        contentDescription = stringResource(R.string.survey_number_label),
                                        tint = if (stampConfig.showSurveyNumber && effectiveSurvey.isNotEmpty()) {
                                            extended.gpsLock
                                        } else if (stampConfig.showSurveyNumber) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                Text(
                                    text = chipText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (stampConfig.showSurveyNumber) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HudIconButton(
                                onClick = {
                                    showTimestampSelector = !showTimestampSelector
                                    if (showTimestampSelector) {
                                        showFlashSelector = false
                                        showGpsAccuracyDetails = false
                                        showExposureSlider = false
                                    }
                                },
                                contentDescription = stringResource(R.string.cd_timestamp_toggle),
                                testTag = "camera_timestamp_button",
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = stringResource(R.string.cd_timestamp_toggle),
                                    tint = if (showTimestampSelector || stampConfig.showTimestamp) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            if (maxExposureIndex > minExposureIndex) {
                                HudIconButton(
                                    onClick = {
                                        showExposureSlider = !showExposureSlider
                                        if (showExposureSlider) {
                                            showFlashSelector = false
                                            showGpsAccuracyDetails = false
                                            showTimestampSelector = false
                                        }
                                    },
                                    contentDescription = stringResource(R.string.cd_exposure_control),
                                    testTag = "camera_exposure_button",
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Exposure,
                                        contentDescription = stringResource(R.string.cd_exposure_control),
                                        tint = if (showExposureSlider || exposureIndex != 0) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            if (hasFlashUnit) {
                                HudIconButton(
                                    onClick = {
                                        val nextTorch = !torchEnabled
                                        torchEnabled = nextTorch
                                        boundCamera?.cameraControl?.enableTorch(nextTorch)
                                    },
                                    contentDescription = stringResource(R.string.cd_torch_toggle),
                                    testTag = "camera_torch_button",
                                ) {
                                    Icon(
                                        imageVector = if (torchEnabled) {
                                            Icons.Rounded.FlashlightOn
                                        } else {
                                            Icons.Rounded.FlashlightOff
                                        },
                                        contentDescription = stringResource(R.string.cd_torch_toggle),
                                        tint = if (torchEnabled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Expandable Date & Time Overlay Toggle & Format Picker
                    CameraTimestampSelectorBar(
                        visible = showTimestampSelector,
                        enabled = stampConfig.showTimestamp,
                        selectedFormat = stampConfig.timestampFormat,
                        currentTimeMillis = telemetry.timestampMillis,
                        onToggleEnabled = { enabled ->
                            viewModel.setShowTimestamp(enabled)
                        },
                        onSelectFormat = { format ->
                            viewModel.setTimestampFormat(format)
                            showTimestampSelector = false
                        },
                    )

                    // Compact Exposure (EV) Compensation Slider when opened
                    AnimatedVisibility(visible = showExposureSlider && maxExposureIndex > minExposureIndex) {
                        val evValue = exposureIndex * exposureStepEv
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = extended.hudScrim,
                            border = BorderStroke(1.dp, extended.hudBorder),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = String.format(Locale.US, "EV %+.1f", evValue),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (exposureIndex != 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.width(62.dp),
                                )
                                Slider(
                                    value = exposureIndex.toFloat(),
                                    onValueChange = { raw ->
                                        val idx = raw.roundToInt().coerceIn(minExposureIndex, maxExposureIndex)
                                        if (idx != exposureIndex) {
                                            exposureIndex = idx
                                            boundCamera?.cameraControl?.setExposureCompensationIndex(idx)
                                        }
                                    },
                                    valueRange = minExposureIndex.toFloat()..maxExposureIndex.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("camera_exposure_slider"),
                                )
                                if (exposureIndex != 0) {
                                    TextButton(
                                        onClick = {
                                            exposureIndex = 0
                                            boundCamera?.cameraControl?.setExposureCompensationIndex(0)
                                        },
                                    ) {
                                        Text("Reset", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    // Continuous Auto-Focus / AF Lock status pill (tap to reset to CAF)
                    FocusModeStatusChip(
                        focusState = focusState,
                        continuousAfSupported = continuousAfSupported,
                        onResetToContinuousAf = { resetToContinuousAutoFocus() },
                    )
                }

                if (showSurveyDialog) {
                    var draftSurvey by remember(stampConfig.surveyNumber) {
                        mutableStateOf(stampConfig.surveyNumber)
                    }
                    var draftSubDiv by remember(stampConfig.surveySubDivision) {
                        mutableStateOf(stampConfig.surveySubDivision)
                    }
                    var draftVillage by remember(stampConfig.surveyVillageOverride) {
                        mutableStateOf(stampConfig.surveyVillageOverride)
                    }
                    var draftEnabled by remember(stampConfig.showSurveyNumber) {
                        mutableStateOf(stampConfig.showSurveyNumber)
                    }
                    var draftAutoFetch by remember(stampConfig.autoFetchSurveyNumber) {
                        mutableStateOf(stampConfig.autoFetchSurveyNumber)
                    }
                    var draftRadius by remember(stampConfig.surveySearchRadius) {
                        mutableStateOf(stampConfig.surveySearchRadius)
                    }
                    var draftPlotFallback by remember(stampConfig.includePlotRefFallback) {
                        mutableStateOf(stampConfig.includePlotRefFallback)
                    }
                    var draftShowRevenue by remember(stampConfig.showRevenueDetails) {
                        mutableStateOf(stampConfig.showRevenueDetails)
                    }

                    val portal = remember(telemetry.state, telemetry.latitude, telemetry.longitude) {
                        StateLandRecordPortalHelper.resolvePortal(
                            stateName = telemetry.state,
                            lat = telemetry.latitude,
                            lng = telemetry.longitude,
                        )
                    }

                    AlertDialog(
                        onDismissRequest = { showSurveyDialog = false },
                        title = { Text(stringResource(R.string.survey_number_dialog_title)) },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.survey_number_toggle_label),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = draftEnabled,
                                        onCheckedChange = { draftEnabled = it },
                                        modifier = Modifier.testTag("dialog_survey_toggle"),
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Auto-fetch from 6 online GIS sources",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (draftEnabled) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = draftAutoFetch,
                                        enabled = draftEnabled,
                                        onCheckedChange = { draftAutoFetch = it },
                                        modifier = Modifier.testTag("dialog_survey_auto_toggle"),
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Plot / House Ref fallback",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (draftEnabled && draftAutoFetch) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = draftPlotFallback,
                                        enabled = draftEnabled && draftAutoFetch,
                                        onCheckedChange = { draftPlotFallback = it },
                                        modifier = Modifier.testTag("dialog_plot_ref_toggle"),
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Overlap Revenue Area & Plus Code",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = draftShowRevenue,
                                        onCheckedChange = { draftShowRevenue = it },
                                        modifier = Modifier.testTag("dialog_revenue_details_toggle"),
                                    )
                                }

                                if (draftEnabled && draftAutoFetch) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "GIS Search Radius",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            SurveySearchRadius.entries.forEach { radiusOption ->
                                                val isSelected = draftRadius == radiusOption
                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable { draftRadius = radiusOption }
                                                        .testTag("dialog_radius_${radiusOption.name.lowercase()}"),
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isSelected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.outlineVariant
                                                        },
                                                    ),
                                                ) {
                                                    Text(
                                                        text = radiusOption.label,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontWeight = FontWeight.Bold,
                                                        ),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.padding(vertical = 8.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Live Multi-Source Status & Detected Revenue Parameters Box
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            val statusMessage = when (telemetry.surveyLookupStatus) {
                                                SurveyLookupStatus.LOOKING_UP ->
                                                    "Querying BigDataCloud, Nominatim, Photon, Bhuvan & OSM Overpass…"
                                                SurveyLookupStatus.FOUND -> {
                                                    val kindLabel = if (telemetry.autoSurveyKind.equals("PLOT / REF", ignoreCase = true)) {
                                                        "Plot / Ref"
                                                    } else {
                                                        "Survey No"
                                                    }
                                                    "$kindLabel: ${telemetry.autoSurveyNumber} (${telemetry.autoSurveySource})"
                                                }
                                                SurveyLookupStatus.NOT_AVAILABLE ->
                                                    "No public survey number at this GPS point. Check official state portal or enter below."
                                                SurveyLookupStatus.IDLE ->
                                                    "Waiting for GPS lock to query online GIS sources."
                                            }
                                            Text(
                                                text = statusMessage,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (telemetry.surveyLookupStatus == SurveyLookupStatus.FOUND) {
                                                    extended.gpsLock
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                            if (telemetry.surveyMethodsSummary.isNotBlank()) {
                                                Text(
                                                    text = telemetry.surveyMethodsSummary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }

                                            val detectedMeta = buildList {
                                                if (telemetry.villageOrWard.isNotBlank()) add("Village/Ward: ${telemetry.villageOrWard}")
                                                if (telemetry.talukOrSubDistrict.isNotBlank()) add("Taluk: ${telemetry.talukOrSubDistrict}")
                                                if (telemetry.district.isNotBlank()) add("District: ${telemetry.district}")
                                                if (telemetry.state.isNotBlank()) add("State: ${telemetry.state}")
                                                if (telemetry.postalCode.isNotBlank()) add("PIN: ${telemetry.postalCode}")
                                                if (telemetry.plusCode.isNotBlank()) add("Plus Code: ${telemetry.plusCode}")
                                            }.joinToString(" • ")

                                            if (detectedMeta.isNotEmpty()) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(vertical = 3.dp),
                                                    color = MaterialTheme.colorScheme.outlineVariant,
                                                )
                                                Text(
                                                    text = detectedMeta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.setSurveySearchRadius(draftRadius)
                                                viewModel.setIncludePlotRefFallback(draftPlotFallback)
                                                viewModel.refreshSurveyNumber()
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("dialog_retry_survey_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry", maxLines = 1)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                val coords = GeoFormatters.formatDecimalPair(
                                                    telemetry.latitude,
                                                    telemetry.longitude,
                                                )
                                                val clipText = buildString {
                                                    append(coords)
                                                    if (telemetry.villageOrWard.isNotBlank()) {
                                                        append(" | ${telemetry.villageOrWard}")
                                                    }
                                                    if (telemetry.talukOrSubDistrict.isNotBlank()) {
                                                        append(", ${telemetry.talukOrSubDistrict}")
                                                    }
                                                    if (telemetry.district.isNotBlank()) {
                                                        append(", ${telemetry.district}")
                                                    }
                                                }
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(ClipData.newPlainText("GPS Location", clipText))
                                                Toast.makeText(
                                                    context,
                                                    "GPS & Village copied — opening ${portal.portalName}",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(portal.url)),
                                                    )
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1.35f)
                                                .testTag("dialog_state_portal_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("State Portal", maxLines = 1)
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = draftSurvey,
                                        onValueChange = { draftSurvey = it },
                                        enabled = draftEnabled,
                                        singleLine = true,
                                        label = {
                                            Text(
                                                if (draftAutoFetch) {
                                                    "Survey / Khasra No."
                                                } else {
                                                    stringResource(R.string.survey_number_label)
                                                },
                                            )
                                        },
                                        placeholder = { Text("142") },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .testTag("dialog_survey_input"),
                                    )
                                    OutlinedTextField(
                                        value = draftSubDiv,
                                        onValueChange = { draftSubDiv = it },
                                        enabled = draftEnabled,
                                        singleLine = true,
                                        label = { Text("Hissa / Sub") },
                                        placeholder = { Text("2B") },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("dialog_survey_subdiv_input"),
                                    )
                                }

                                OutlinedTextField(
                                    value = draftVillage,
                                    onValueChange = { draftVillage = it },
                                    singleLine = true,
                                    label = { Text("Village / Revenue Area (optional)") },
                                    placeholder = {
                                        Text(
                                            telemetry.villageOrWard.ifBlank { "Auto-detected from GPS" },
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dialog_village_override_input"),
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    viewModel.setShowSurveyNumber(draftEnabled)
                                    viewModel.setAutoFetchSurveyNumber(draftAutoFetch)
                                    viewModel.setSurveySearchRadius(draftRadius)
                                    viewModel.setIncludePlotRefFallback(draftPlotFallback)
                                    viewModel.setShowRevenueDetails(draftShowRevenue)
                                    viewModel.setSurveyNumber(draftSurvey.trim())
                                    viewModel.setSurveySubDivision(draftSubDiv.trim())
                                    viewModel.setSurveyVillageOverride(draftVillage.trim())
                                    if (draftEnabled && draftAutoFetch && draftSurvey.isBlank()) {
                                        viewModel.refreshSurveyNumber()
                                    }
                                    showSurveyDialog = false
                                },
                                modifier = Modifier.testTag("dialog_survey_save_button"),
                            ) {
                                Text("Apply")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showSurveyDialog = false }) {
                                Text("Cancel")
                            }
                        },
                    )
                }

                // Bottom Overlay + Zoom + Shutter Control Deck
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Live WYSIWYG Seamless Photo Stamp Overlay (edge-to-edge, no border/separation)
                    LiveStampOverlay(
                        telemetry = telemetry,
                        config = stampConfig,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Tactile Zoom Bar: Zoom Out (-), Presets, Live Level / Slider Toggle, Zoom In (+)
                    CameraZoomControlBar(
                        currentZoom = currentZoom,
                        minZoom = minZoom,
                        maxZoom = maxZoom,
                        showSlider = showZoomSlider,
                        onToggleSlider = { showZoomSlider = !showZoomSlider },
                        onZoomChange = { nextZoom ->
                            applyCameraZoom(nextZoom)
                        },
                    )

                    // Shutter Deck
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left: Latest Thumbnail / Gallery
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(extended.hudScrim)
                                .border(1.5.dp, extended.hudBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    val target = latestPhoto
                                    if (target != null) {
                                        onOpenPhotoDetail(target.id)
                                    } else {
                                        onOpenGallery()
                                    }
                                }
                                .testTag("camera_latest_photo_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            val thumbPhoto = latestPhoto
                            if (thumbPhoto != null) {
                                val thumbRequest = remember(thumbPhoto.id, thumbPhoto.mediaUri) {
                                    ImageRequest.Builder(context)
                                        .data(thumbPhoto.mediaUri)
                                        .size(160, 160)
                                        .precision(Precision.INEXACT)
                                        .scale(Scale.FILL)
                                        .allowRgb565(true)
                                        .memoryCacheKey("camera_thumb_${thumbPhoto.id}")
                                        .build()
                                }
                                AsyncImage(
                                    model = thumbRequest,
                                    contentDescription = stringResource(R.string.cd_photo_thumbnail),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = stringResource(R.string.nav_gallery),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            if (controls.pendingSaves > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.5.dp,
                                    )
                                }
                            }
                        }

                        // Import & Stamp existing photo button (Zero-permission Photo Picker)
                        HudIconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            contentDescription = stringResource(R.string.cd_import_photo),
                            testTag = "camera_import_photo_button",
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.cd_import_photo),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        // Center: Tactile Precision Shutter Button
                        val shutterScale by animateFloatAsState(
                            targetValue = if (controls.isCapturing) 0.88f else 1f,
                            animationSpec = tween(120),
                            label = "shutter_scale",
                        )
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(CircleShape)
                                .border(3.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .background(extended.hudScrim)
                                .clickable(enabled = !controls.isCapturing && imageCapture != null) {
                                    val capture = imageCapture ?: return@clickable
                                    shutterFlashVisible = true
                                    viewModel.captureStampedPhoto(
                                        imageCapture = capture,
                                        executor = captureExecutor,
                                        hasFlashUnit = hasFlashUnit,
                                        digitalZoomRatio = if (useSoftwareZoom) currentZoom else 1f,
                                    )
                                }
                                .testTag("camera_shutter_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (controls.isCapturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(32.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 3.dp,
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size((60 * shutterScale).dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurface),
                                )
                            }
                        }

                        // Right: Switch Camera Lens
                        HudIconButton(
                            onClick = { viewModel.toggleLensFacing() },
                            contentDescription = stringResource(R.string.cd_switch_camera),
                            testTag = "camera_switch_lens_button",
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.cd_switch_camera),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            // Crisp shutter flash animation
            AnimatedVisibility(
                visible = shutterFlashVisible,
                enter = fadeIn(tween(40)),
                exit = fadeOut(tween(150)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.65f)
                        .background(Color.White),
                )
            }
        }
    }
}

@Composable
private fun HudIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    testTag: String,
    content: @Composable () -> Unit,
) {
    val extended = LocalGeoLensColors.current
    Surface(
        shape = CircleShape,
        color = extended.hudScrim,
        border = BorderStroke(1.dp, extended.hudBorder),
        modifier = Modifier.size(48.dp),
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag),
        ) {
            content()
        }
    }
}

@Composable
private fun SurveyorGridOverlay(
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val lineColor = gridColor.copy(alpha = 0.25f)
        val stroke = 1.dp.toPx()

        // Rule of thirds
        drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
        drawLine(lineColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), stroke)
        drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
        drawLine(lineColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), stroke)

        // Subtle center reticle
        val cx = w / 2f
        val cy = h / 2f
        val reticleSize = 14.dp.toPx()
        val gap = 4.dp.toPx()
        val reticleColor = gridColor.copy(alpha = 0.65f)
        drawLine(reticleColor, Offset(cx - reticleSize, cy), Offset(cx - gap, cy), 1.5.dp.toPx())
        drawLine(reticleColor, Offset(cx + gap, cy), Offset(cx + reticleSize, cy), 1.5.dp.toPx())
        drawLine(reticleColor, Offset(cx, cy - reticleSize), Offset(cx, cy - gap), 1.5.dp.toPx())
        drawLine(reticleColor, Offset(cx, cy + gap), Offset(cx, cy + reticleSize), 1.5.dp.toPx())
    }
}

@Composable
private fun CameraPermissionGate(
    hasRequestedOnce: Boolean,
    hasLocationPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportPhoto: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.permission_camera_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.app_subtitle),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }

                Text(
                    text = stringResource(R.string.permission_camera_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = LocalGeoLensColors.current.gpsLock,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "EXIF GPS • Compass Bearing • Elevation",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalGeoLensColors.current.gpsLock,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("grant_camera_gps_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (hasLocationPermission) {
                                R.string.permission_grant_camera_only_button
                            } else {
                                R.string.permission_grant_button
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                if (hasRequestedOnce) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_settings_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(text = stringResource(R.string.permission_settings_button))
                    }
                }

                OutlinedButton(
                    onClick = onImportPhoto,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("permission_import_photo_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                    )
                    Text(text = stringResource(R.string.import_photo_action))
                }
            }
        }
    }
}

@AndroidxOptIn(ExperimentalCamera2Interop::class)
private fun applyContinuousAutoFocusPreview(previewBuilder: Preview.Builder) {
    runCatching {
        Camera2Interop.Extender(previewBuilder)
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
            )
    }
}

@AndroidxOptIn(ExperimentalCamera2Interop::class)
private fun applyFastSharpCaptureOptions(captureBuilder: ImageCapture.Builder) {
    runCatching {
        Camera2Interop.Extender(captureBuilder)
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
            )
            .setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_FAST,
            )
            .setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_FAST,
            )
    }
}

@AndroidxOptIn(ExperimentalCamera2Interop::class)
private fun isContinuousAutoFocusSupported(camera: Camera): Boolean {
    return runCatching {
        val modes = Camera2CameraInfo.from(camera.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
        modes?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
    }.getOrDefault(true)
}

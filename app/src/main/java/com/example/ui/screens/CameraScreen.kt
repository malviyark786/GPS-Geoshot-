package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.SensorManager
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.data.CoordinateFormat
import com.example.data.GpsPhotoEntity
import com.example.data.GpsSignalQuality
import com.example.data.GpsTelemetry
import com.example.data.StampConfig
import com.example.data.TimestampFormat
import com.example.data.UnitSystem
import com.example.data.classifyGpsSignalQuality
import com.example.service.GpsSettingsHelper
import com.example.service.PermissionHelper
import com.example.ui.components.CameraFlashModeSelectorBar
import com.example.ui.components.CameraFlashTogglePill
import com.example.ui.components.CameraFocusReticleOverlay
import com.example.ui.components.CameraFocusState
import com.example.ui.components.CameraGridOverlay
import com.example.ui.components.CameraPinchZoomHudBadge
import com.example.ui.components.CameraTimestampSelectorBar
import com.example.ui.components.CameraViewfinderCornerBrackets
import com.example.ui.components.CameraZoomControlBar
import com.example.ui.components.CameraZoomMath
import com.example.ui.components.FocusModeStatusChip
import com.example.ui.components.GpsAccuracyDetailCard
import com.example.ui.components.GpsAccuracyIndicatorPill
import com.example.ui.components.GpsDisabledPromptBanner
import com.example.ui.components.LiveCameraTelemetryHud
import com.example.ui.components.LiveStampOverlay
import com.example.ui.theme.LocalGeoLensColors
import com.example.viewmodel.GeoLensViewModel
import com.example.viewmodel.toCameraFlashMode
import com.example.viewmodel.toImageCaptureFlashMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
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
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val extended = LocalGeoLensColors.current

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
            var showMoreCameraTools by remember { mutableStateOf(false) }
            var showExposureSlider by remember { mutableStateOf(false) }
            var showTimestampSelector by remember { mutableStateOf(false) }
            var showGpsAccuracyCard by remember { mutableStateOf(false) }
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

            var physicalHorizontalHold by remember { mutableStateOf(CameraHorizontalHold.NONE) }

            // Track physical device orientation at low sensor power only while resumed so
            // captures stay upright without draining accelerometer power while backgrounded.
            DisposableEffect(context, imageCapture, lifecycleOwner) {
                var lastTargetRotation = -1
                val orientationListener = object : OrientationEventListener(context, SensorManager.SENSOR_DELAY_NORMAL) {
                    override fun onOrientationChanged(orientation: Int) {
                        if (orientation == ORIENTATION_UNKNOWN) return
                        val targetRotation = when (orientation) {
                            in 45..134 -> AndroidSurface.ROTATION_270
                            in 135..224 -> AndroidSurface.ROTATION_180
                            in 225..314 -> AndroidSurface.ROTATION_90
                            else -> AndroidSurface.ROTATION_0
                        }
                        if (targetRotation != lastTargetRotation) {
                            lastTargetRotation = targetRotation
                            imageCapture?.targetRotation = targetRotation
                        }

                        // Hysteresis around 0/90/270 degrees prevents accidental UI shifts on slight tilts
                        val nextHold = when (orientation) {
                            in 245..295 -> CameraHorizontalHold.LANDSCAPE_LEFT
                            in 65..115 -> CameraHorizontalHold.LANDSCAPE_RIGHT
                            in 0..30, in 330..359 -> CameraHorizontalHold.NONE
                            else -> physicalHorizontalHold
                        }
                        if (nextHold != physicalHorizontalHold) {
                            physicalHorizontalHold = nextHold
                        }
                    }
                }
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            if (orientationListener.canDetectOrientation()) {
                                orientationListener.enable()
                            }
                        }
                        Lifecycle.Event.ON_PAUSE -> orientationListener.disable()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    orientationListener.canDetectOrientation()
                ) {
                    orientationListener.enable()
                }
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    orientationListener.disable()
                }
            }

            // Bind CameraX with Continuous Auto-Focus on Preview + Maximize-Quality Capture
            DisposableEffect(controls.lensFacing, lifecycleOwner) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val executor = ContextCompat.getMainExecutor(context)
                var cameraProvider: ProcessCameraProvider? = null
                var isDisposed = false

                val listener = Runnable {
                    if (isDisposed) return@Runnable
                    runCatching {
                        val provider = cameraProviderFuture.get()
                        if (isDisposed) return@Runnable
                        cameraProvider = provider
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
                        showMoreCameraTools = false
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
                    isDisposed = true
                    boundCamera = null
                    imageCapture = null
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
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                val isLandscape = maxWidth > maxHeight
                val landscapeRailClearance = 104.dp
                val isCompactLandscapeHeight = isLandscape && maxHeight < 370.dp
                val portraitIconRotation by animateFloatAsState(
                    targetValue = if (isLandscape) {
                        0f
                    } else {
                        when (physicalHorizontalHold) {
                            CameraHorizontalHold.LANDSCAPE_LEFT -> 90f
                            CameraHorizontalHold.LANDSCAPE_RIGHT -> -90f
                            CameraHorizontalHold.NONE -> 0f
                        }
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "camera_icon_rotation",
                )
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

                // Precision optical corner brackets & subtle center reticle
                CameraViewfinderCornerBrackets(modifier = Modifier.fillMaxSize())

                // Optional 3x3 Framing Grid & Live Horizon Alignment Level
                CameraGridOverlay(
                    visible = controls.showGrid,
                    showHorizonLevel = controls.showHorizonLevel,
                    modifier = Modifier.fillMaxSize(),
                )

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

                // Top Instrument HUD Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = if (isLandscape) landscapeRailClearance else 16.dp,
                            top = if (isLandscape) 10.dp else 12.dp,
                            bottom = 8.dp,
                        )
                        .align(Alignment.TopStart),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val activeFlashMode = controls.flashMode.toCameraFlashMode()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiveCameraGpsAccuracyPill(
                            telemetryFlow = viewModel.liveTelemetry,
                            hasLocationPermission = hasLocationPermission,
                            isGpsEnabled = isGpsEnabled,
                            unitSystem = stampConfig.unitSystem,
                            expanded = showGpsAccuracyCard,
                            onClick = {
                                if (!isGpsEnabled) {
                                    checkAndPromptEnableGps()
                                } else {
                                    val launchedPrompt = requestMissingPermissions(
                                        includeCamera = false,
                                        includeLocation = true,
                                    )
                                    if (!launchedPrompt) {
                                        if (controls.hapticFeedbackEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        val nextOpen = !showGpsAccuracyCard
                                        showGpsAccuracyCard = nextOpen
                                        if (nextOpen) {
                                            showFlashSelector = false
                                            showMoreCameraTools = false
                                            showExposureSlider = false
                                            showTimestampSelector = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f, fill = false),
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                                            showGpsAccuracyCard = false
                                            showMoreCameraTools = false
                                            showExposureSlider = false
                                            showTimestampSelector = false
                                        }
                                    }
                                },
                            )

                            HudIconButton(
                                onClick = {
                                    if (controls.hapticFeedbackEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    viewModel.toggleGrid()
                                },
                                contentDescription = stringResource(R.string.cd_grid_3x3_toggle),
                                testTag = "camera_grid_button",
                                active = controls.showGrid,
                            ) {
                                Icon(
                                    imageVector = if (controls.showGrid) Icons.Rounded.Grid3x3 else Icons.Rounded.GridOff,
                                    contentDescription = stringResource(R.string.cd_grid_3x3_toggle),
                                    tint = if (controls.showGrid) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            HudIconButton(
                                onClick = {
                                    if (controls.hapticFeedbackEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    val nextOpen = !showMoreCameraTools
                                    showMoreCameraTools = nextOpen
                                    if (nextOpen) {
                                        showFlashSelector = false
                                        showGpsAccuracyCard = false
                                    } else {
                                        showExposureSlider = false
                                        showTimestampSelector = false
                                        showZoomSlider = false
                                    }
                                },
                                contentDescription = stringResource(R.string.cd_camera_tools),
                                testTag = "camera_tools_menu_button",
                                active = showMoreCameraTools || torchEnabled || exposureIndex != 0,
                            ) {
                                Icon(
                                    imageVector = if (showMoreCameraTools) Icons.Rounded.Close else Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.cd_camera_tools),
                                    tint = if (showMoreCameraTools || torchEnabled || exposureIndex != 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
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

                    // Live Viewfinder Telemetry HUD: Optical Compass Bearing Tape + Live GPS Coords + Altitude
                    LiveCameraTelemetryHud(
                        visible = isGpsEnabled &&
                            !showGpsAccuracyCard &&
                            !showFlashSelector &&
                            !showMoreCameraTools,
                        compact = isCompactLandscapeHeight,
                        telemetryFlow = viewModel.liveTelemetry,
                        hasLocationPermission = hasLocationPermission,
                        isGpsEnabled = isGpsEnabled,
                        coordinateFormat = stampConfig.coordinateFormat,
                        unitSystem = stampConfig.unitSystem,
                        onToggleCoordinateFormat = {
                            if (controls.hapticFeedbackEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            val nextFormat = if (stampConfig.coordinateFormat == CoordinateFormat.DECIMAL) {
                                CoordinateFormat.DMS
                            } else {
                                CoordinateFormat.DECIMAL
                            }
                            viewModel.setCoordinateFormat(nextFormat)
                        },
                        onToggleUnitSystem = {
                            if (controls.hapticFeedbackEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            val nextUnit = if (stampConfig.unitSystem == UnitSystem.METRIC) {
                                UnitSystem.IMPERIAL
                            } else {
                                UnitSystem.METRIC
                            }
                            viewModel.setUnitSystem(nextUnit)
                        },
                    )

                    // Expandable GPS Accuracy Detail Panel (isolated telemetry scope)
                    LiveCameraGpsAccuracyDetailCard(
                        visible = showGpsAccuracyCard,
                        telemetryFlow = viewModel.liveTelemetry,
                        hasLocationPermission = hasLocationPermission,
                        isGpsEnabled = isGpsEnabled,
                        unitSystem = stampConfig.unitSystem,
                        onRefreshGps = {
                            if (controls.hapticFeedbackEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            viewModel.refreshGpsFix()
                        },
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

                    // Collapsible Secondary Camera Tools Tray (Horizon Level, Timestamp, EV, Torch)
                    AnimatedVisibility(
                        visible = showMoreCameraTools,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(130)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HudIconButton(
                                onClick = {
                                    if (controls.hapticFeedbackEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    viewModel.toggleHorizonLevel()
                                },
                                contentDescription = stringResource(R.string.cd_horizon_level_toggle),
                                testTag = "camera_horizon_level_button",
                                active = controls.showHorizonLevel,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Straighten,
                                    contentDescription = stringResource(R.string.cd_horizon_level_toggle),
                                    tint = if (controls.showHorizonLevel) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            HudIconButton(
                                onClick = {
                                    showTimestampSelector = !showTimestampSelector
                                    if (showTimestampSelector) {
                                        showFlashSelector = false
                                        showExposureSlider = false
                                    }
                                },
                                contentDescription = stringResource(R.string.cd_timestamp_toggle),
                                testTag = "camera_timestamp_button",
                                active = showTimestampSelector,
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
                                            showTimestampSelector = false
                                        }
                                    },
                                    contentDescription = stringResource(R.string.cd_exposure_control),
                                    testTag = "camera_exposure_button",
                                    active = showExposureSlider || exposureIndex != 0,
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
                                    active = torchEnabled,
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

                    // Expandable Date & Time Overlay Toggle & Format Picker (subscribes to clock only while open)
                    LiveCameraTimestampSelectorBar(
                        visible = showMoreCameraTools && showTimestampSelector,
                        enabled = stampConfig.showTimestamp,
                        selectedFormat = stampConfig.timestampFormat,
                        telemetryFlow = viewModel.liveTelemetry,
                        onToggleEnabled = { enabled ->
                            viewModel.setShowTimestamp(enabled)
                        },
                        onSelectFormat = { format ->
                            viewModel.setTimestampFormat(format)
                            showTimestampSelector = false
                        },
                    )

                    // Compact Exposure (EV) Compensation Slider when opened
                    AnimatedVisibility(visible = showMoreCameraTools && showExposureSlider && maxExposureIndex > minExposureIndex) {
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

                    // Show AF/AE Lock indicator only when the user explicitly locks focus via long-press
                    val showFocusLockChip = (focusState as? CameraFocusState.Locked)?.persistentLock == true ||
                        (focusState as? CameraFocusState.Focusing)?.persistentLock == true
                    if (showFocusLockChip) {
                        FocusModeStatusChip(
                            focusState = focusState,
                            continuousAfSupported = continuousAfSupported,
                            onResetToContinuousAf = { resetToContinuousAutoFocus() },
                        )
                    }
                }

                val onCapturePhotoClick: () -> Unit = {
                    val capture = imageCapture
                    if (capture != null && !controls.isCapturing) {
                        if (controls.hapticFeedbackEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        shutterFlashVisible = true
                        viewModel.captureStampedPhoto(
                            imageCapture = capture,
                            executor = captureExecutor,
                            hasFlashUnit = hasFlashUnit,
                            digitalZoomRatio = if (useSoftwareZoom) currentZoom else 1f,
                        )
                    }
                }

                val onOpenLatestClick: () -> Unit = {
                    val target = latestPhoto
                    if (target != null) {
                        onOpenPhotoDetail(target.id)
                    } else {
                        onOpenGallery()
                    }
                }
                val showZoomControls = maxZoom > minZoom + 0.05f

                if (isLandscape) {
                    // Horizontal Mode: Keep GPS stamp cleanly at bottom-left,
                    // leaving the right edge clear for essential thumb capture.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(end = landscapeRailClearance, bottom = 10.dp)
                            .align(Alignment.BottomStart),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        AnimatedVisibility(
                            visible = showZoomControls,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(150)),
                        ) {
                            CameraZoomControlBar(
                                currentZoom = currentZoom,
                                minZoom = minZoom,
                                maxZoom = maxZoom,
                                showSlider = showZoomSlider,
                                onToggleSlider = { showZoomSlider = !showZoomSlider },
                                onZoomChange = { nextZoom ->
                                    applyCameraZoom(nextZoom)
                                },
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }

                        LiveCameraStampOverlay(
                            telemetryFlow = viewModel.liveTelemetry,
                            config = stampConfig,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)),
                        )
                    }

                    // Horizontal Mode Corner Shutter Deck: Essential controls only
                    Column(
                        modifier = Modifier
                            .displayCutoutPadding()
                            .navigationBarsPadding()
                            .padding(end = 16.dp, top = 10.dp, bottom = 14.dp)
                            .align(Alignment.BottomEnd),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(
                            if (isCompactLandscapeHeight) 10.dp else 14.dp,
                        ),
                    ) {
                        CameraLatestPhotoThumbnail(
                            latestPhoto = latestPhoto,
                            pendingSaves = controls.pendingSaves,
                            size = 48.dp,
                            iconRotation = 0f,
                            onClick = onOpenLatestClick,
                        )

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

                        Spacer(modifier = Modifier.height(if (isCompactLandscapeHeight) 2.dp else 4.dp))

                        LiveGpsCameraShutterButton(
                            telemetryFlow = viewModel.liveTelemetry,
                            hasLocationPermission = hasLocationPermission,
                            isGpsEnabled = isGpsEnabled,
                            isCapturing = controls.isCapturing,
                            enabled = !controls.isCapturing && imageCapture != null,
                            onClick = onCapturePhotoClick,
                        )
                    }
                } else {
                    // Portrait Mode Bottom Overlay + Essential 3-Button Shutter Deck
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Live WYSIWYG Seamless Photo Stamp Overlay (isolated recomposition scope)
                        LiveCameraStampOverlay(
                            telemetryFlow = viewModel.liveTelemetry,
                            config = stampConfig,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Zoom bar hidden by default; pinch/double-tap zoom always work, bar reveals when zoomed or in Tools
                        AnimatedVisibility(
                            visible = showZoomControls,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(150)),
                        ) {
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
                        }

                        // Essential Shutter Deck (Latest Photo, Shutter, Switch Camera):
                        // - Upright Portrait: mathematically centered shutter button.
                        // - Physically held horizontally (when Auto-Rotate is off): shutter shifts
                        //   to the physical bottom corner for effortless thumb capture.
                        when (physicalHorizontalHold) {
                            CameraHorizontalHold.NONE -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 460.dp)
                                        .padding(horizontal = 24.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CameraLatestPhotoThumbnail(
                                        latestPhoto = latestPhoto,
                                        pendingSaves = controls.pendingSaves,
                                        size = 50.dp,
                                        iconRotation = portraitIconRotation,
                                        onClick = onOpenLatestClick,
                                    )

                                    LiveGpsCameraShutterButton(
                                        telemetryFlow = viewModel.liveTelemetry,
                                        hasLocationPermission = hasLocationPermission,
                                        isGpsEnabled = isGpsEnabled,
                                        isCapturing = controls.isCapturing,
                                        enabled = !controls.isCapturing && imageCapture != null,
                                        onClick = onCapturePhotoClick,
                                    )

                                    HudIconButton(
                                        onClick = { viewModel.toggleLensFacing() },
                                        contentDescription = stringResource(R.string.cd_switch_camera),
                                        testTag = "camera_switch_lens_button",
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Cameraswitch,
                                            contentDescription = stringResource(R.string.cd_switch_camera),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer { rotationZ = portraitIconRotation },
                                        )
                                    }
                                }
                            }

                            CameraHorizontalHold.LANDSCAPE_LEFT -> {
                                // Phone turned counter-clockwise (top on left): Start is the physical bottom-right corner
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 460.dp)
                                        .padding(horizontal = 20.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LiveGpsCameraShutterButton(
                                        telemetryFlow = viewModel.liveTelemetry,
                                        hasLocationPermission = hasLocationPermission,
                                        isGpsEnabled = isGpsEnabled,
                                        isCapturing = controls.isCapturing,
                                        enabled = !controls.isCapturing && imageCapture != null,
                                        onClick = onCapturePhotoClick,
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        HudIconButton(
                                            onClick = { viewModel.toggleLensFacing() },
                                            contentDescription = stringResource(R.string.cd_switch_camera),
                                            testTag = "camera_switch_lens_button",
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cameraswitch,
                                                contentDescription = stringResource(R.string.cd_switch_camera),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .graphicsLayer { rotationZ = portraitIconRotation },
                                            )
                                        }

                                        CameraLatestPhotoThumbnail(
                                            latestPhoto = latestPhoto,
                                            pendingSaves = controls.pendingSaves,
                                            size = 50.dp,
                                            iconRotation = portraitIconRotation,
                                            onClick = onOpenLatestClick,
                                        )
                                    }
                                }
                            }

                            CameraHorizontalHold.LANDSCAPE_RIGHT -> {
                                // Phone turned clockwise (top on right): End is the physical bottom-left corner
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 460.dp)
                                        .padding(horizontal = 20.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CameraLatestPhotoThumbnail(
                                            latestPhoto = latestPhoto,
                                            pendingSaves = controls.pendingSaves,
                                            size = 50.dp,
                                            iconRotation = portraitIconRotation,
                                            onClick = onOpenLatestClick,
                                        )

                                        HudIconButton(
                                            onClick = { viewModel.toggleLensFacing() },
                                            contentDescription = stringResource(R.string.cd_switch_camera),
                                            testTag = "camera_switch_lens_button",
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cameraswitch,
                                                contentDescription = stringResource(R.string.cd_switch_camera),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .graphicsLayer { rotationZ = portraitIconRotation },
                                            )
                                        }
                                    }

                                    LiveGpsCameraShutterButton(
                                        telemetryFlow = viewModel.liveTelemetry,
                                        hasLocationPermission = hasLocationPermission,
                                        isGpsEnabled = isGpsEnabled,
                                        isCapturing = controls.isCapturing,
                                        enabled = !controls.isCapturing && imageCapture != null,
                                        onClick = onCapturePhotoClick,
                                    )
                                }
                            }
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

/**
 * Isolated recomposition scope for live GPS/compass/clock telemetry so high-frequency sensor ticks
 * only redraw the stamp overlay instead of recomposing the full CameraScreen hierarchy.
 */
@Composable
private fun LiveCameraStampOverlay(
    telemetryFlow: StateFlow<GpsTelemetry>,
    config: StampConfig,
    modifier: Modifier = Modifier,
) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    LiveStampOverlay(
        telemetry = telemetry,
        config = config,
        modifier = modifier,
    )
}

@Composable
private fun LiveCameraTimestampSelectorBar(
    visible: Boolean,
    enabled: Boolean,
    selectedFormat: TimestampFormat,
    telemetryFlow: StateFlow<GpsTelemetry>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFormat: (TimestampFormat) -> Unit,
) {
    if (!visible) return
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    CameraTimestampSelectorBar(
        visible = true,
        enabled = enabled,
        selectedFormat = selectedFormat,
        currentTimeMillis = telemetry.timestampMillis,
        onToggleEnabled = onToggleEnabled,
        onSelectFormat = onSelectFormat,
    )
}

@Composable
private fun LiveCameraGpsAccuracyPill(
    telemetryFlow: StateFlow<GpsTelemetry>,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    unitSystem: UnitSystem,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    GpsAccuracyIndicatorPill(
        hasLocationPermission = hasLocationPermission,
        isGpsEnabled = isGpsEnabled,
        telemetry = telemetry,
        unitSystem = unitSystem,
        expanded = expanded,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun LiveCameraGpsAccuracyDetailCard(
    visible: Boolean,
    telemetryFlow: StateFlow<GpsTelemetry>,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    unitSystem: UnitSystem,
    onRefreshGps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    GpsAccuracyDetailCard(
        visible = true,
        hasLocationPermission = hasLocationPermission,
        isGpsEnabled = isGpsEnabled,
        telemetry = telemetry,
        unitSystem = unitSystem,
        onRefreshGps = onRefreshGps,
        modifier = modifier,
    )
}

@Composable
private fun LiveGpsCameraShutterButton(
    telemetryFlow: StateFlow<GpsTelemetry>,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    isCapturing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    val extended = LocalGeoLensColors.current
    val quality = classifyGpsSignalQuality(
        hasLocationPermission = hasLocationPermission,
        hasFix = telemetry.hasFix,
        accuracyMeters = telemetry.accuracyMeters,
        isGpsEnabled = isGpsEnabled,
    )
    val ringColor = when (quality) {
        GpsSignalQuality.EXCELLENT, GpsSignalQuality.GOOD -> extended.gpsLock
        GpsSignalQuality.FAIR, GpsSignalQuality.SEARCHING -> MaterialTheme.colorScheme.primary
        GpsSignalQuality.POOR, GpsSignalQuality.GPS_DISABLED, GpsSignalQuality.NO_PERMISSION ->
            MaterialTheme.colorScheme.error
    }
    CameraShutterButton(
        isCapturing = isCapturing,
        enabled = enabled,
        ringColor = ringColor,
        onClick = onClick,
        modifier = modifier,
    )
}

private enum class CameraHorizontalHold {
    NONE,
    LANDSCAPE_LEFT,
    LANDSCAPE_RIGHT,
}

@Composable
private fun CameraShutterButton(
    isCapturing: Boolean,
    enabled: Boolean,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalGeoLensColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val shutterScale by animateFloatAsState(
        targetValue = when {
            isCapturing -> 0.84f
            isPressed -> 0.90f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "shutter_scale",
    )
    Box(
        modifier = modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(3.5.dp, ringColor, CircleShape)
            .background(extended.hudScrim)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .testTag("camera_shutter_button"),
        contentAlignment = Alignment.Center,
    ) {
        if (isCapturing) {
            CircularProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .graphicsLayer {
                        scaleX = shutterScale
                        scaleY = shutterScale
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}

@Composable
private fun CameraLatestPhotoThumbnail(
    latestPhoto: GpsPhotoEntity?,
    pendingSaves: Int,
    size: androidx.compose.ui.unit.Dp,
    iconRotation: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val extended = LocalGeoLensColors.current
    val popScale = remember { Animatable(1f) }
    var lastPoppedId by remember { mutableStateOf<Long?>(latestPhoto?.id) }

    LaunchedEffect(latestPhoto?.id) {
        val id = latestPhoto?.id
        if (id != null && id != lastPoppedId) {
            lastPoppedId = id
            popScale.snapTo(0.84f)
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .clip(RoundedCornerShape(14.dp))
            .background(extended.hudScrim)
            .border(
                width = 1.5.dp,
                color = if (pendingSaves > 0) MaterialTheme.colorScheme.primary else extended.hudBorder,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .testTag("camera_latest_photo_button"),
        contentAlignment = Alignment.Center,
    ) {
        if (latestPhoto != null) {
            val thumbRequest = remember(latestPhoto.id, latestPhoto.mediaUri) {
                ImageRequest.Builder(context)
                    .data(latestPhoto.mediaUri)
                    .size(160, 160)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FILL)
                    .allowRgb565(true)
                    .crossfade(140)
                    .memoryCacheKey("camera_thumb_${latestPhoto.id}")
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
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = iconRotation },
            )
        }
        if (pendingSaves > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f)),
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
}

@Composable
private fun HudIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    testTag: String,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    val extended = LocalGeoLensColors.current
    Surface(
        shape = CircleShape,
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f) else extended.hudScrim,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else extended.hudBorder,
        ),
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

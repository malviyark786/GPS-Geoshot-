package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ads.AdManager
import com.example.ads.BannerPlacement
import com.example.data.StampPreferencesRepository
import com.example.firebase.CloudGeoRepository
import com.example.firebase.FirebaseAuthHelper
import com.example.ui.components.AdBannerBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.PhotoDetailScreen
import com.example.ui.screens.StampStudioScreen
import com.example.viewmodel.GeoLensEvent
import com.example.viewmodel.GeoLensViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

object GeoLensRoutes {
    const val ROUTE_CAMERA = "camera"
    const val ROUTE_GALLERY = "gallery"
    const val ROUTE_STUDIO = "stamp_studio"
    const val ROUTE_PHOTO_DETAIL = "photo_detail/{photoId}?fullScreen={fullScreen}"

    fun photoDetail(photoId: Long, fullScreen: Boolean = false): String =
        "photo_detail/$photoId?fullScreen=$fullScreen"
}

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val TopDestinations = listOf(
    TopLevelDestination(
        route = GeoLensRoutes.ROUTE_CAMERA,
        labelRes = R.string.nav_camera,
        selectedIcon = Icons.Rounded.CameraAlt,
        unselectedIcon = Icons.Outlined.CameraAlt,
        testTag = "nav_tab_camera",
    ),
    TopLevelDestination(
        route = GeoLensRoutes.ROUTE_GALLERY,
        labelRes = R.string.nav_gallery,
        selectedIcon = Icons.Rounded.PhotoLibrary,
        unselectedIcon = Icons.Outlined.PhotoLibrary,
        testTag = "nav_tab_gallery",
    ),
    TopLevelDestination(
        route = GeoLensRoutes.ROUTE_STUDIO,
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_tab_studio",
    ),
)

private val TopDestinationRoutes = TopDestinations.mapTo(HashSet(TopDestinations.size)) { it.route }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun GeoLensRoot() {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val prefsRepository = remember(application) { StampPreferencesRepository(application) }
    val authFlow = remember { FirebaseAuthHelper.authStateFlow() }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    val guestSkipped by prefsRepository.guestModeSkippedSignIn.collectAsStateWithLifecycle(initialValue = null)
    var isConnectingGoogle by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (currentUser == null && guestSkipped == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    } else if (currentUser == null && guestSkipped == false) {
        AuthScreen(
            onContinueAsGuest = {
                scope.launch {
                    prefsRepository.updateGuestModeSkippedSignIn(true)
                }
            },
        )
    } else {
        val user = currentUser
        val uid = user?.uid
        val sessionKey = uid ?: "guest"
        val cloudRepository = remember(application) {
            CloudGeoRepository(CloudGeoRepository.createDatabase(application))
        }

        key(sessionKey) {
            val viewModel: GeoLensViewModel = viewModel(
                key = sessionKey,
                factory = GeoLensViewModel.factory(
                    application = application,
                    currentUserId = uid,
                    cloudRepository = cloudRepository,
                ),
            )
            GeoLensApp(
                viewModel = viewModel,
                isSignedIn = user != null,
                isConnectingGoogle = isConnectingGoogle,
                isDeletingAccount = isDeletingAccount,
                userDisplayName = user?.displayName.orEmpty(),
                userEmail = user?.email.orEmpty(),
                onSignInWithGoogle = {
                    if (isConnectingGoogle) return@GeoLensApp
                    scope.launch {
                        isConnectingGoogle = true
                        val result = FirebaseAuthHelper.onGoogleSignInClicked(context)
                        result.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.localizedMessage ?: "Unable to sign in with Google. Please try again.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        isConnectingGoogle = false
                    }
                },
                onSignOut = {
                    scope.launch {
                        prefsRepository.updateGuestModeSkippedSignIn(false)
                        FirebaseAuthHelper.signOut(context) {
                            viewModel.prepareForSignOut()
                        }
                    }
                },
                onDeleteAccount = {
                    if (isDeletingAccount) return@GeoLensApp
                    scope.launch {
                        isDeletingAccount = true
                        val result = FirebaseAuthHelper.deleteAccount(
                            context = context,
                            onBeforeDelete = { viewModel.prepareForSignOut() },
                            onDeleteCloudData = { userId -> cloudRepository.deleteAllUserCloudData(userId) },
                        )
                        isDeletingAccount = false
                        result.onSuccess {
                            prefsRepository.updateGuestModeSkippedSignIn(true)
                            Toast.makeText(
                                context,
                                context.getString(R.string.cloud_delete_account_success),
                                Toast.LENGTH_LONG,
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.localizedMessage ?: "Unable to delete cloud account right now.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
            )
        }
    }
}

@Composable
fun GeoLensApp(
    viewModel: GeoLensViewModel,
    isSignedIn: Boolean = true,
    isConnectingGoogle: Boolean = false,
    isDeletingAccount: Boolean = false,
    userDisplayName: String = "",
    userEmail: String = "",
    onSignInWithGoogle: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showChrome = currentRoute != null && currentRoute in TopDestinationRoutes
    var detailInFullScreen by remember(backStackEntry?.id) {
        mutableStateOf(backStackEntry?.arguments?.getBoolean("fullScreen") == true)
    }
    val isFullScreenPhoto = currentRoute == GeoLensRoutes.ROUTE_PHOTO_DETAIL && detailInFullScreen
    val controls by viewModel.cameraControls.collectAsStateWithLifecycle()
    // Keep camera viewfinder and full-screen photo unobstructed; display adaptive banner on Gallery, Studio & Detail
    val bannerPlacement: BannerPlacement? = when {
        currentRoute == GeoLensRoutes.ROUTE_GALLERY -> BannerPlacement.GALLERY
        currentRoute == GeoLensRoutes.ROUTE_STUDIO -> BannerPlacement.STAMP_STUDIO
        currentRoute == GeoLensRoutes.ROUTE_PHOTO_DETAIL && !isFullScreenPhoto -> BannerPlacement.PHOTO_DETAIL
        else -> null
    }

    // Keep AdManager strictly aware of active screen & capture state so App Open / Interstitials NEVER interrupt Camera
    LaunchedEffect(currentRoute, isFullScreenPhoto) {
        AdManager.setActiveScreenRoute(
            route = currentRoute,
            isFullScreenOverlay = isFullScreenPhoto,
        )
    }

    LaunchedEffect(controls.isCapturing) {
        AdManager.setCaptureOrEditBusy(controls.isCapturing)
    }

    val haptics = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val message: String? = when (event) {
                is GeoLensEvent.PhotoSaved -> {
                    AdManager.recordCompletedPhotoSave(context)
                    if (event.autoOpen) {
                        navController.navigate(
                            GeoLensRoutes.photoDetail(event.photoId, fullScreen = true),
                        ) {
                            launchSingleTop = true
                        }
                    }
                    null
                }
                is GeoLensEvent.PhotoExported -> {
                    AdManager.onPhotoWorkflowCompleted(
                        activity = context.findActivity(),
                        isExportWorkflow = true,
                    )
                    event.message
                }
                is GeoLensEvent.Error -> event.message
                is GeoLensEvent.Info -> event.message
            }
            if (message != null) {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    fun navigateTopLevel(route: String) {
        val leavingCamera = currentRoute == GeoLensRoutes.ROUTE_CAMERA &&
            route != GeoLensRoutes.ROUTE_CAMERA
        if (route != currentRoute) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
        if (leavingCamera) {
            AdManager.setActiveScreenRoute(route = route, isFullScreenOverlay = false)
            AdManager.onTransitionFromCamera(context.findActivity())
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                Column {
                    if (bannerPlacement != null) {
                        AdBannerBar(
                            placement = bannerPlacement,
                            modifier = if (!showChrome || useNavigationRail) {
                                Modifier.navigationBarsPadding()
                            } else {
                                Modifier
                            },
                        )
                    }
                    if (showChrome && !useNavigationRail) {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                        ) {
                            TopDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(dest.testTag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showChrome && useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = GeoLensRoutes.ROUTE_CAMERA,
                        enterTransition = { fadeIn(animationSpec = tween(200)) },
                        exitTransition = { fadeOut(animationSpec = tween(160)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                        popExitTransition = { fadeOut(animationSpec = tween(160)) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        composable(GeoLensRoutes.ROUTE_CAMERA) {
                            CameraScreen(
                                viewModel = viewModel,
                                onOpenPhotoDetail = { id ->
                                    navController.navigate(GeoLensRoutes.photoDetail(id, fullScreen = true))
                                },
                                onOpenGallery = {
                                    navigateTopLevel(GeoLensRoutes.ROUTE_GALLERY)
                                },
                            )
                        }

                        composable(GeoLensRoutes.ROUTE_GALLERY) {
                            GalleryScreen(
                                viewModel = viewModel,
                                onOpenPhotoDetail = { id ->
                                    navController.navigate(GeoLensRoutes.photoDetail(id, fullScreen = true))
                                },
                                onOpenCamera = {
                                    navigateTopLevel(GeoLensRoutes.ROUTE_CAMERA)
                                },
                            )
                        }

                        composable(GeoLensRoutes.ROUTE_STUDIO) {
                            StampStudioScreen(
                                viewModel = viewModel,
                                isSignedIn = isSignedIn,
                                isConnectingGoogle = isConnectingGoogle,
                                isDeletingAccount = isDeletingAccount,
                                userDisplayName = userDisplayName,
                                userEmail = userEmail,
                                onSignInWithGoogle = onSignInWithGoogle,
                                onSignOut = onSignOut,
                                onDeleteAccount = onDeleteAccount,
                            )
                        }

                        composable(
                            route = GeoLensRoutes.ROUTE_PHOTO_DETAIL,
                            arguments = listOf(
                                navArgument("photoId") { type = NavType.LongType },
                                navArgument("fullScreen") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                },
                            ),
                        ) { entry ->
                            val photoId = entry.arguments?.getLong("photoId") ?: -1L
                            val initialFullScreen = entry.arguments?.getBoolean("fullScreen") ?: false
                            PhotoDetailScreen(
                                photoId = photoId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                initialFullScreen = initialFullScreen,
                                onFullScreenChanged = { isFull -> detailInFullScreen = isFull },
                            )
                        }
                    }
                }
            }
        }
    }
}

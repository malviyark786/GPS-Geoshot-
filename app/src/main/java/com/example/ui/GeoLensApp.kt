package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ads.AdMobInitializer
import com.example.ads.InterstitialAdController
import com.example.ui.components.AdBannerBar
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.PhotoDetailScreen
import com.example.ui.screens.StampStudioScreen
import com.example.viewmodel.GeoLensEvent
import com.example.viewmodel.GeoLensViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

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
fun GeoLensApp(
    viewModel: GeoLensViewModel = viewModel(),
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showChrome = currentRoute != null && currentRoute in TopDestinationRoutes
    val isFullScreenPhoto = currentRoute == GeoLensRoutes.ROUTE_PHOTO_DETAIL &&
        backStackEntry?.arguments?.getBoolean("fullScreen") == true
    // Keep camera viewfinder and full-screen photo unobstructed; display adaptive banner on Gallery, Studio & Detail
    val showBannerAd = currentRoute != null &&
        currentRoute != GeoLensRoutes.ROUTE_CAMERA &&
        !isFullScreenPhoto

    val interstitialController = remember(context) {
        InterstitialAdController(context.applicationContext)
    }

    LaunchedEffect(interstitialController) {
        AdMobInitializer.isInitialized.first { it }
        delay(800L)
        interstitialController.preload()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is GeoLensEvent.PhotoSaved -> {
                    navController.navigate(
                        GeoLensRoutes.photoDetail(event.photoId, fullScreen = true),
                    ) {
                        launchSingleTop = true
                    }
                    interstitialController.onPhotoSaved(context.findActivity())
                    event.message
                }
                is GeoLensEvent.Error -> event.message
                is GeoLensEvent.Info -> event.message
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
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
                    if (showBannerAd) {
                        AdBannerBar(
                            modifier = if (!showChrome || useNavigationRail) {
                                Modifier.navigationBarsPadding()
                            } else {
                                Modifier
                            },
                        )
                    }
                    if (showChrome && !useNavigationRail) {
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
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary,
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
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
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
                            StampStudioScreen(viewModel = viewModel)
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
                            )
                        }
                    }
                }
            }
        }
    }
}

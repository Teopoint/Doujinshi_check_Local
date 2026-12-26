package com.example.doujincheck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.doujincheck.db.DatabaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object GalleryRoute
@Serializable object CameraRoute
@Serializable object PhotoAlbumRoute
@Serializable object ImageCheckRoute
@Serializable object SettingsRoute
@Serializable object ImageConfirmRoute
@Serializable object DataEntryRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettings.init(this)
        DatabaseManager.init(this)
        setContent {
            AppNavigation()
        }
    }
}

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    var isDatabaseFull by remember { mutableStateOf(false) }

    val maxDatabaseSize = AppSettings.maxDatabaseSize
    LaunchedEffect(currentBackStackEntry, maxDatabaseSize) {
        val isOnHome = currentBackStackEntry?.destination?.hasRoute<HomeRoute>() == true
        if (isOnHome || currentBackStackEntry == null) {
            isDatabaseFull = withContext(Dispatchers.IO) {
                DatabaseManager.doujinBox.count() > maxDatabaseSize
            }
        }
    }

    NavHost(navController = navController, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onNavigateGallery = { navController.navigate(GalleryRoute) },
                onNavigateCamera = { navController.navigate(CameraRoute) },
                onNavigatePhotoAlbum = { navController.navigate(PhotoAlbumRoute) },
                onNavigateSettings = { navController.navigate(SettingsRoute) },
                isDatabaseFull = isDatabaseFull
            )
        }
        composable<GalleryRoute> {
            Gallery(
                onNavigateBack = { navController.navigate(HomeRoute) },
                onNavigateCamera = { navController.navigate(CameraRoute) },
                isDatabaseFull = isDatabaseFull
            )
        }
        composable<CameraRoute> {
            Camera(
                onNavigateBack = { navController.navigate(HomeRoute) },
                onPhotoCaptured = { _ ->
                    if (PhotoBuffer.capturedBitmap != null) {
                        navController.navigate(ImageConfirmRoute)
                    }
                }
            )
        }
        composable<PhotoAlbumRoute> {
            PhotoAlbum(
                onNavigateBack = { navController.popBackStack() },
                onPhotoSelected = { _ ->
                    if (PhotoBuffer.capturedBitmap != null) {
                        navController.navigate(ImageConfirmRoute)
                    }
                }
            )
        }
        composable<ImageCheckRoute> {
            ImageCheck(
                onNavigateBack = { navController.popBackStack() },
                onNavigateHome = {
                    navController.navigate(HomeRoute) {
                        popUpTo(HomeRoute) { inclusive = true }
                    }
                },
                onNavigateDataEntry = { navController.navigate(DataEntryRoute) },
                onNextBatchImage = {
                    if (PhotoBuffer.advanceToNextBatchItem(context)) {
                        navController.navigate(ImageConfirmRoute) {
                            popUpTo(PhotoAlbumRoute)
                        }
                    } else {
                        PhotoBuffer.clearBatch()
                        navController.navigate(HomeRoute) {
                            popUpTo(HomeRoute) { inclusive = true }
                        }
                    }
                },
                onCancelBatch = {
                    navController.navigate(HomeRoute) {
                        popUpTo(HomeRoute) { inclusive = true }
                    }
                }
            )
        }
        composable<DataEntryRoute> {
            DataEntry(
                onNavigateBack = { navController.popBackStack() },
                onNavigateHome = {
                    navController.navigate(HomeRoute) {
                        popUpTo(HomeRoute) { inclusive = true }
                    }
                },
                onNextBatchImage = {
                    if (PhotoBuffer.advanceToNextBatchItem(context)) {
                        navController.navigate(ImageConfirmRoute) {
                            popUpTo(PhotoAlbumRoute)
                        }
                    } else {
                        PhotoBuffer.clearBatch()
                        navController.navigate(HomeRoute) {
                            popUpTo(HomeRoute) { inclusive = true }
                        }
                    }
                },
                onCancelBatch = {
                    navController.navigate(HomeRoute) {
                        popUpTo(HomeRoute) { inclusive = true }
                    }
                }
            )
        }
        composable<SettingsRoute> {
            Settings(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable<ImageConfirmRoute> {
            ImageConfirm(
                onNavigateBack = { navController.popBackStack() },
                onNavigateImageCheck = { navController.navigate(ImageCheckRoute) },
                onCancelBatch = {
                    navController.navigate(HomeRoute) {
                        popUpTo(HomeRoute) { inclusive = true }
                    }
                }
            )
        }
    }
}

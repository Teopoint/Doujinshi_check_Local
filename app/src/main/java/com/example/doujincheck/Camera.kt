package com.example.doujincheck

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "Camera"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Camera(
    onNavigateBack: () -> Unit,
    onPhotoCaptured: (Bitmap) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tempPhotoFile by remember { mutableStateOf<File?>(null) }
    var tempPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var hasLaunchedInitialCamera by remember { mutableStateOf(false) }

    fun createTempImageFile(): Pair<File, Uri>? {
        return try {
            val file = File.createTempFile(
                "JPEG_${System.currentTimeMillis()}_",
                ".jpg",
                context.cacheDir
            )
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            Pair(file, uri)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create temp file for camera", e)
            null
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            val currentFile = tempPhotoFile
            if (currentFile != null && currentFile.exists()) {
                isLoading = true
                errorMessage = null
                scope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        decodeOrientedBitmap(currentFile)
                    }
                    currentFile.delete()
                    isLoading = false

                    if (bitmap != null) {
                        PhotoBuffer.capturedBitmap = bitmap
                        onPhotoCaptured(bitmap)
                    } else {
                        errorMessage = "Failed to load captured photo."
                    }
                }
            } else {
                errorMessage = "Captured photo file not found."
            }
        } else {
            tempPhotoFile?.delete()
            tempPhotoFile = null
            tempPhotoUri = null
            if (hasLaunchedInitialCamera) {
                onNavigateBack()
            }
        }
    }

    fun launchCamera() {
        val pair = createTempImageFile()
        if (pair != null) {
            tempPhotoFile = pair.first
            tempPhotoUri = pair.second
            errorMessage = null
            takePictureLauncher.launch(pair.second)
        } else {
            errorMessage = "Could not prepare camera file."
        }
    }

    LaunchedEffect(Unit) {
        if (!hasLaunchedInitialCamera) {
            hasLaunchedInitialCamera = true
            launchCamera()
        }
    }

    BackHandler {
        tempPhotoFile?.delete()
        onNavigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("System Camera") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = "Taking photo with System Camera...",
                    style = MaterialTheme.typography.bodyLarge
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (isLoading) {
                    CircularProgressIndicator()
                } else {
                    Button(onClick = { launchCamera() }) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Open Camera")
                    }
                }
            }
        }
    }
}

private fun decodeOrientedBitmap(file: File): Bitmap? {
    return try {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val exif = try {
            ExifInterface(file.absolutePath)
        } catch (_: Exception) {
            null
        }
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (e: Exception) {
        Log.e(TAG, "Error decoding oriented bitmap", e)
        null
    }
}

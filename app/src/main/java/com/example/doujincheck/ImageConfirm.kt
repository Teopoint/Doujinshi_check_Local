package com.example.doujincheck

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlin.math.hypot

private enum class DragHandle {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageConfirm(
    onNavigateBack: () -> Unit,
    onNavigateImageCheck: () -> Unit = {}
) {
    val bitmap = PhotoBuffer.capturedBitmap

    val handleBack = {
        PhotoBuffer.clear()
        onNavigateBack()
    }

    BackHandler {
        handleBack()
    }

    if (bitmap == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Confirm Image") },
                    navigationIcon = {
                        IconButton(onClick = handleBack) {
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
                Text("No image available to confirm.")
            }
        }
        return
    }

    // Crop box in bitmap pixel coordinates (0..bitmap.width, 0..bitmap.height)
    var cropRect by remember(bitmap) {
        mutableStateOf(
            RectF(
                bitmap.width * 0.1f,
                bitmap.height * 0.1f,
                bitmap.width * 0.9f,
                bitmap.height * 0.9f
            )
        )
    }

    var isDetecting by remember(bitmap) { mutableStateOf(true) }

    // Run ML Kit Object Detection to locate book
    LaunchedEffect(bitmap) {
        isDetecting = true
        detectBookBoundingBox(bitmap) { detectedRect ->
            cropRect = detectedRect
            isDetecting = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crop & Confirm Book") },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    // Crop image using current cropRect
                    val left = cropRect.left.toInt().coerceIn(0, bitmap.width - 1)
                    val top = cropRect.top.toInt().coerceIn(0, bitmap.height - 1)
                    val width = cropRect.width().toInt().coerceIn(1, bitmap.width - left)
                    val height = cropRect.height().toInt().coerceIn(1, bitmap.height - top)

                    try {
                        val cropped = Bitmap.createBitmap(bitmap, left, top, width, height)
                        PhotoBuffer.croppedBitmap = cropped
                        PhotoBuffer.capturedBitmap = cropped
                        onNavigateImageCheck()
                    } catch (e: Exception) {
                        Log.e("ImageConfirm", "Error cropping bitmap", e)
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Confirm Crop"
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            ImageCropOverlay(
                bitmap = bitmap,
                cropRect = cropRect,
                onCropRectChanged = { newRect -> cropRect = newRect }
            )

            if (isDetecting) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Detecting book...",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageCropOverlay(
    bitmap: Bitmap,
    cropRect: RectF,
    onCropRectChanged: (RectF) -> Unit
) {
    val handleRadiusPx = with(LocalDensity.current) { 20.dp.toPx() }
    val minBoxSizePx = 50f

    var activeHandle by remember { mutableStateOf(DragHandle.NONE) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = constraints.maxWidth.toFloat()
        val containerHeight = constraints.maxHeight.toFloat()

        if (containerWidth <= 0f || containerHeight <= 0f) return@BoxWithConstraints

        val scale = minOf(containerWidth / bitmap.width, containerHeight / bitmap.height)
        val displayedWidth = bitmap.width * scale
        val displayedHeight = bitmap.height * scale
        val offsetX = (containerWidth - displayedWidth) / 2f
        val offsetY = (containerHeight - displayedHeight) / 2f

        // Convert bitmap pixel rect to canvas rect
        val screenLeft = offsetX + cropRect.left * scale
        val screenTop = offsetY + cropRect.top * scale
        val screenRight = offsetX + cropRect.right * scale
        val screenBottom = offsetY + cropRect.bottom * scale

        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(cropRect, scale, offsetX, offsetY) {
                    detectDragGestures(
                        onDragStart = { touchOffset ->
                            val touchX = touchOffset.x
                            val touchY = touchOffset.y

                            // Check distance to 4 corners
                            val distTL = hypot(touchX - screenLeft, touchY - screenTop)
                            val distTR = hypot(touchX - screenRight, touchY - screenTop)
                            val distBL = hypot(touchX - screenLeft, touchY - screenBottom)
                            val distBR = hypot(touchX - screenRight, touchY - screenBottom)

                            val touchThreshold = handleRadiusPx * 2.5f

                            activeHandle = when {
                                distTL <= touchThreshold -> DragHandle.TOP_LEFT
                                distTR <= touchThreshold -> DragHandle.TOP_RIGHT
                                distBL <= touchThreshold -> DragHandle.BOTTOM_LEFT
                                distBR <= touchThreshold -> DragHandle.BOTTOM_RIGHT
                                touchX in screenLeft..screenRight && touchY in screenTop..screenBottom -> DragHandle.CENTER
                                else -> DragHandle.NONE
                            }
                        },
                        onDragEnd = {
                            activeHandle = DragHandle.NONE
                        },
                        onDragCancel = {
                            activeHandle = DragHandle.NONE
                        },
                        onDrag = { _, dragAmount ->
                            if (activeHandle == DragHandle.NONE) return@detectDragGestures

                            val dxInBitmap = dragAmount.x / scale
                            val dyInBitmap = dragAmount.y / scale

                            var left = cropRect.left
                            var top = cropRect.top
                            var right = cropRect.right
                            var bottom = cropRect.bottom

                            when (activeHandle) {
                                DragHandle.TOP_LEFT -> {
                                    left = (left + dxInBitmap).coerceIn(0f, right - minBoxSizePx)
                                    top = (top + dyInBitmap).coerceIn(0f, bottom - minBoxSizePx)
                                }
                                DragHandle.TOP_RIGHT -> {
                                    right = (right + dxInBitmap).coerceIn(left + minBoxSizePx, bitmap.width.toFloat())
                                    top = (top + dyInBitmap).coerceIn(0f, bottom - minBoxSizePx)
                                }
                                DragHandle.BOTTOM_LEFT -> {
                                    left = (left + dxInBitmap).coerceIn(0f, right - minBoxSizePx)
                                    bottom = (bottom + dyInBitmap).coerceIn(top + minBoxSizePx, bitmap.height.toFloat())
                                }
                                DragHandle.BOTTOM_RIGHT -> {
                                    right = (right + dxInBitmap).coerceIn(left + minBoxSizePx, bitmap.width.toFloat())
                                    bottom = (bottom + dyInBitmap).coerceIn(top + minBoxSizePx, bitmap.height.toFloat())
                                }
                                DragHandle.CENTER -> {
                                    val width = right - left
                                    val height = bottom - top

                                    left += dxInBitmap
                                    top += dyInBitmap

                                    if (left < 0f) left = 0f
                                    if (top < 0f) top = 0f
                                    if (left + width > bitmap.width) left = bitmap.width - width
                                    if (top + height > bitmap.height) top = bitmap.height - height

                                    right = left + width
                                    bottom = top + height
                                }
                                DragHandle.NONE -> {}
                            }

                            onCropRectChanged(RectF(left, top, right, bottom))
                        }
                    )
                }
        ) {
            // Draw original bitmap
            drawImage(
                image = imageBitmap,
                dstOffset = androidx.compose.ui.unit.IntOffset(offsetX.toInt(), offsetY.toInt()),
                dstSize = IntSize(displayedWidth.toInt(), displayedHeight.toInt())
            )

            // Dimmed overlay outside crop rect
            val overlayPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRect(Rect(screenLeft, screenTop, screenRight, screenBottom))
            }
            drawPath(
                path = overlayPath,
                color = Color.Black.copy(alpha = 0.55f)
            )

            // Draw crop rect frame
            drawRect(
                color = Color.White,
                topLeft = Offset(screenLeft, screenTop),
                size = Size(screenRight - screenLeft, screenBottom - screenTop),
                style = Stroke(width = 3.dp.toPx())
            )

            // Grid lines inside crop box (3x3 grid)
            val boxW = screenRight - screenLeft
            val boxH = screenBottom - screenTop
            val col1 = screenLeft + boxW / 3f
            val col2 = screenLeft + boxW * 2f / 3f
            val row1 = screenTop + boxH / 3f
            val row2 = screenTop + boxH * 2f / 3f

            val gridColor = Color.White.copy(alpha = 0.35f)
            val gridStroke = Stroke(width = 1.dp.toPx())

            drawLine(gridColor, Offset(col1, screenTop), Offset(col1, screenBottom), strokeWidth = gridStroke.width)
            drawLine(gridColor, Offset(col2, screenTop), Offset(col2, screenBottom), strokeWidth = gridStroke.width)
            drawLine(gridColor, Offset(screenLeft, row1), Offset(screenRight, row1), strokeWidth = gridStroke.width)
            drawLine(gridColor, Offset(screenLeft, row2), Offset(screenRight, row2), strokeWidth = gridStroke.width)

            // Draw 4 corner handles
            val cornerColor = Color(0xFF00E676) // Vibrant green
            val corners = listOf(
                Offset(screenLeft, screenTop),
                Offset(screenRight, screenTop),
                Offset(screenLeft, screenBottom),
                Offset(screenRight, screenBottom)
            )

            for (corner in corners) {
                drawCircle(
                    color = Color.White,
                    radius = handleRadiusPx,
                    center = corner
                )
                drawCircle(
                    color = cornerColor,
                    radius = handleRadiusPx * 0.7f,
                    center = corner
                )
            }
        }
    }
}

private fun detectBookBoundingBox(bitmap: Bitmap, onResult: (RectF) -> Unit) {
    try {
        val image = InputImage.fromBitmap(bitmap, 0)
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()

        val detector = ObjectDetection.getClient(options)
        detector.process(image)
            .addOnSuccessListener { detectedObjects ->
                if (detectedObjects.isNotEmpty()) {
                    // Search for a detected object labeled as book, paper, media, or take largest object
                    val bookObject = detectedObjects.find { obj ->
                        obj.labels.any { label ->
                            val text = label.text.lowercase()
                            text.contains("book") || text.contains("paper") || text.contains("media") || text.contains("novel")
                        }
                    } ?: detectedObjects.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }

                    if (bookObject != null) {
                        val rect = bookObject.boundingBox
                        val resultRect = RectF(
                            rect.left.toFloat().coerceIn(0f, bitmap.width.toFloat()),
                            rect.top.toFloat().coerceIn(0f, bitmap.height.toFloat()),
                            rect.right.toFloat().coerceIn(0f, bitmap.width.toFloat()),
                            rect.bottom.toFloat().coerceIn(0f, bitmap.height.toFloat())
                        )
                        if (resultRect.width() > 20f && resultRect.height() > 20f) {
                            onResult(resultRect)
                            return@addOnSuccessListener
                        }
                    }
                }
                // Fallback default box (10% margin)
                onResult(
                    RectF(
                        bitmap.width * 0.1f,
                        bitmap.height * 0.1f,
                        bitmap.width * 0.9f,
                        bitmap.height * 0.9f
                    )
                )
            }
            .addOnFailureListener { e ->
                Log.e("ImageConfirm", "ML Kit Object Detection failed", e)
                onResult(
                    RectF(
                        bitmap.width * 0.1f,
                        bitmap.height * 0.1f,
                        bitmap.width * 0.9f,
                        bitmap.height * 0.9f
                    )
                )
            }
    } catch (e: Exception) {
        Log.e("ImageConfirm", "Error setting up ML Kit Object Detector", e)
        onResult(
            RectF(
                bitmap.width * 0.1f,
                bitmap.height * 0.1f,
                bitmap.width * 0.9f,
                bitmap.height * 0.9f
            )
        )
    }
}

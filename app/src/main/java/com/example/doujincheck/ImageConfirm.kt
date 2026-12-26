package com.example.doujincheck

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private const val MIN_BOX_SIZE_PX = 50f
private val DETECTION_RESUME_DELAY = 100.milliseconds

private enum class DragHandle {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageConfirm(
    onNavigateBack: () -> Unit,
    onNavigateImageCheck: () -> Unit = {},
    onCancelBatch: () -> Unit = {}
) {
    val bitmap = PhotoBuffer.capturedBitmap
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    val handleBack = {
        if (PhotoBuffer.isBatchActive) {
            PhotoBuffer.clearBatch()
            onCancelBatch()
        } else {
            PhotoBuffer.clear()
            onNavigateBack()
        }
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

    val minBoxSize = remember(bitmap) {
        minOf(MIN_BOX_SIZE_PX, bitmap.width.toFloat(), bitmap.height.toFloat()).coerceAtLeast(1f)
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

    // Text states for the 4 edges (shared by the 4 corner X/Y fields)
    var leftText by remember(bitmap) { mutableStateOf(cropRect.left.roundToInt().toString()) }
    var topText by remember(bitmap) { mutableStateOf(cropRect.top.roundToInt().toString()) }
    var rightText by remember(bitmap) { mutableStateOf(cropRect.right.roundToInt().toString()) }
    var bottomText by remember(bitmap) { mutableStateOf(cropRect.bottom.roundToInt().toString()) }

    fun syncTextFromRect(rect: RectF) {
        leftText = rect.left.roundToInt().toString()
        topText = rect.top.roundToInt().toString()
        rightText = rect.right.roundToInt().toString()
        bottomText = rect.bottom.roundToInt().toString()
    }

    fun applyClampedTextToRect(): RectF {
        val rawLeft = leftText.toFloatOrNull() ?: cropRect.left
        val rawTop = topText.toFloatOrNull() ?: cropRect.top
        val rawRight = rightText.toFloatOrNull() ?: cropRect.right
        val rawBottom = bottomText.toFloatOrNull() ?: cropRect.bottom

        val maxW = bitmap.width.toFloat()
        val maxH = bitmap.height.toFloat()

        val clampedLeft = rawLeft.coerceIn(0f, (maxW - minBoxSize).coerceAtLeast(0f))
        val clampedRight = rawRight.coerceIn((clampedLeft + minBoxSize).coerceAtMost(maxW), maxW)
        val clampedTop = rawTop.coerceIn(0f, (maxH - minBoxSize).coerceAtLeast(0f))
        val clampedBottom = rawBottom.coerceIn((clampedTop + minBoxSize).coerceAtMost(maxH), maxH)

        val updated = RectF(clampedLeft, clampedTop, clampedRight, clampedBottom)
        cropRect = updated
        syncTextFromRect(updated)
        return updated
    }

    var isDetecting by remember(bitmap) { mutableStateOf(false) }
    var isManipulating by remember(bitmap) { mutableStateOf(false) }
    var hasUserManipulated by remember(bitmap) { mutableStateOf(false) }
    var isDetectionEnabled by remember(bitmap) { mutableStateOf(true) }

    // Disable detectBookBoundingBox during manipulation and for 0.1s after manipulation stops
    LaunchedEffect(bitmap, isManipulating, isImeVisible) {
        if (isManipulating || isImeVisible) {
            isDetectionEnabled = false
            isDetecting = false
        } else {
            delay(DETECTION_RESUME_DELAY)
            isDetectionEnabled = true
        }
    }

    // Run ML Kit Object Detection once when enabled and user has not manually adjusted the box
    LaunchedEffect(bitmap, isDetectionEnabled) {
        if (!isDetectionEnabled || hasUserManipulated) return@LaunchedEffect
        isDetecting = true
        detectBookBoundingBox(bitmap) { detectedRect ->
            if (isDetectionEnabled && !hasUserManipulated && !isManipulating) {
                cropRect = detectedRect
                syncTextFromRect(detectedRect)
            }
            isDetecting = false
        }
    }

    Scaffold(
        topBar = {
            if (!isImeVisible) {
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
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            if (PhotoBuffer.isBatchActive && !isImeVisible) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Batch Check: Image ${PhotoBuffer.batchCurrentNumber} of ${PhotoBuffer.batchTotalCount}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        OutlinedButton(
                            onClick = {
                                PhotoBuffer.clearBatch()
                                onCancelBatch()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("Cancel Batch")
                        }
                    }
                }
            }

            if (!isImeVisible) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    ImageCropOverlay(
                        bitmap = bitmap,
                        cropRect = cropRect,
                        minBoxSizePx = minBoxSize,
                        onManipulationChanged = { manipulating ->
                            isManipulating = manipulating
                            if (manipulating) {
                                hasUserManipulated = true
                                isDetectionEnabled = false
                                isDetecting = false
                            }
                        },
                        onCropRectChanged = { newRect ->
                            cropRect = newRect
                            syncTextFromRect(newRect)
                        }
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

            val onConfirmCrop: () -> Unit = {
                val finalRect = applyClampedTextToRect()
                val left = finalRect.left.toInt().coerceIn(0, bitmap.width - 1)
                val top = finalRect.top.toInt().coerceIn(0, bitmap.height - 1)
                val width = finalRect.width().toInt().coerceIn(1, bitmap.width - left)
                val height = finalRect.height().toInt().coerceIn(1, bitmap.height - top)

                try {
                    val cropped = Bitmap.createBitmap(bitmap, left, top, width, height)
                    PhotoBuffer.croppedBitmap = cropped
                    PhotoBuffer.capturedBitmap = cropped
                    onNavigateImageCheck()
                } catch (e: Exception) {
                    Log.e("ImageConfirm", "Error cropping bitmap", e)
                }
            }

            CornerCoordinatesPanel(
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                leftText = leftText,
                topText = topText,
                rightText = rightText,
                bottomText = bottomText,
                showDoneButton = isImeVisible,
                onConfirmCrop = onConfirmCrop,
                onLeftChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    leftText = filtered
                    hasUserManipulated = true
                    isDetectionEnabled = false
                    val value = filtered.toFloatOrNull()
                    if (value != null && value >= 0f && value <= cropRect.right - minBoxSize) {
                        cropRect = RectF(value, cropRect.top, cropRect.right, cropRect.bottom)
                    }
                },
                onTopChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    topText = filtered
                    hasUserManipulated = true
                    isDetectionEnabled = false
                    val value = filtered.toFloatOrNull()
                    if (value != null && value >= 0f && value <= cropRect.bottom - minBoxSize) {
                        cropRect = RectF(cropRect.left, value, cropRect.right, cropRect.bottom)
                    }
                },
                onRightChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    rightText = filtered
                    hasUserManipulated = true
                    isDetectionEnabled = false
                    val value = filtered.toFloatOrNull()
                    if (value != null && value <= bitmap.width.toFloat() && value >= cropRect.left + minBoxSize) {
                        cropRect = RectF(cropRect.left, cropRect.top, value, cropRect.bottom)
                    }
                },
                onBottomChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    bottomText = filtered
                    hasUserManipulated = true
                    isDetectionEnabled = false
                    val value = filtered.toFloatOrNull()
                    if (value != null && value <= bitmap.height.toFloat() && value >= cropRect.top + minBoxSize) {
                        cropRect = RectF(cropRect.left, cropRect.top, cropRect.right, value)
                    }
                },
                onDone = {
                    applyClampedTextToRect()
                    focusManager.clearFocus()
                },
                modifier = if (isImeVisible) {
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }
            )
        }
    }
}

@Composable
private fun CornerCoordinatesPanel(
    imageWidth: Int,
    imageHeight: Int,
    leftText: String,
    topText: String,
    rightText: String,
    bottomText: String,
    showDoneButton: Boolean,
    onConfirmCrop: () -> Unit,
    onLeftChange: (String) -> Unit,
    onTopChange: (String) -> Unit,
    onRightChange: (String) -> Unit,
    onBottomChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Corner Coordinates (px)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Image size: $imageWidth × $imageHeight px",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showDoneButton) {
                    Button(onClick = onDone) {
                        Text("Done")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CornerInputGroup(
                    label = "Top-Left",
                    xValue = leftText,
                    yValue = topText,
                    onXChange = onLeftChange,
                    onYChange = onTopChange,
                    onDone = onDone,
                    modifier = Modifier.weight(1f)
                )
                CornerInputGroup(
                    label = "Top-Right",
                    xValue = rightText,
                    yValue = topText,
                    onXChange = onRightChange,
                    onYChange = onTopChange,
                    onDone = onDone,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CornerInputGroup(
                    label = "Bottom-Left",
                    xValue = leftText,
                    yValue = bottomText,
                    onXChange = onLeftChange,
                    onYChange = onBottomChange,
                    onDone = onDone,
                    modifier = Modifier.weight(1f)
                )
                CornerInputGroup(
                    label = "Bottom-Right",
                    xValue = rightText,
                    yValue = bottomText,
                    onXChange = onRightChange,
                    onYChange = onBottomChange,
                    onDone = onDone,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = onConfirmCrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Confirm Crop",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun CornerInputGroup(
    label: String,
    xValue: String,
    yValue: String,
    onXChange: (String) -> Unit,
    onYChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PxField(
                label = "X",
                value = xValue,
                onValueChange = onXChange,
                onDone = onDone,
                modifier = Modifier.weight(1f)
            )
            PxField(
                label = "Y",
                value = yValue,
                onValueChange = onYChange,
                onDone = onDone,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PxField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyMedium,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
    )
}

@Composable
private fun ImageCropOverlay(
    bitmap: Bitmap,
    cropRect: RectF,
    minBoxSizePx: Float,
    onManipulationChanged: (Boolean) -> Unit,
    onCropRectChanged: (RectF) -> Unit
) {
    val handleRadiusPx = with(LocalDensity.current) { 20.dp.toPx() }
    val imagePaddingPx = with(LocalDensity.current) { 24.dp.toPx() }
    val currentCropRect by rememberUpdatedState(cropRect)
    val currentMinBoxSizePx by rememberUpdatedState(minBoxSizePx)
    val currentOnManipulationChanged by rememberUpdatedState(onManipulationChanged)
    val currentOnCropRectChanged by rememberUpdatedState(onCropRectChanged)

    var activeHandle by remember { mutableStateOf(DragHandle.NONE) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = constraints.maxWidth.toFloat()
        val containerHeight = constraints.maxHeight.toFloat()

        if (containerWidth <= 0f || containerHeight <= 0f) return@BoxWithConstraints

        val availWidth = (containerWidth - 2 * imagePaddingPx).coerceAtLeast(1f)
        val availHeight = (containerHeight - 2 * imagePaddingPx).coerceAtLeast(1f)

        val scale = minOf(availWidth / bitmap.width, availHeight / bitmap.height)
        val displayedWidth = bitmap.width * scale
        val displayedHeight = bitmap.height * scale
        val offsetX = (containerWidth - displayedWidth) / 2f
        val offsetY = (containerHeight - displayedHeight) / 2f

        val currentScale by rememberUpdatedState(scale)
        val currentOffsetX by rememberUpdatedState(offsetX)
        val currentOffsetY by rememberUpdatedState(offsetY)

        // Convert bitmap pixel rect to canvas rect
        val screenLeft = offsetX + cropRect.left * scale
        val screenTop = offsetY + cropRect.top * scale
        val screenRight = offsetX + cropRect.right * scale
        val screenBottom = offsetY + cropRect.bottom * scale

        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    detectDragGestures(
                        onDragStart = { touchOffset ->
                            val rect = currentCropRect
                            val s = currentScale
                            val ox = currentOffsetX
                            val oy = currentOffsetY

                            val leftPx = ox + rect.left * s
                            val topPx = oy + rect.top * s
                            val rightPx = ox + rect.right * s
                            val bottomPx = oy + rect.bottom * s

                            val touchX = touchOffset.x
                            val touchY = touchOffset.y

                            val distTL = hypot(touchX - leftPx, touchY - topPx)
                            val distTR = hypot(touchX - rightPx, touchY - topPx)
                            val distBL = hypot(touchX - leftPx, touchY - bottomPx)
                            val distBR = hypot(touchX - rightPx, touchY - bottomPx)

                            val touchThreshold = handleRadiusPx * 2.5f

                            activeHandle = when {
                                distTL <= touchThreshold -> DragHandle.TOP_LEFT
                                distTR <= touchThreshold -> DragHandle.TOP_RIGHT
                                distBL <= touchThreshold -> DragHandle.BOTTOM_LEFT
                                distBR <= touchThreshold -> DragHandle.BOTTOM_RIGHT
                                touchX in leftPx..rightPx && touchY in topPx..bottomPx -> DragHandle.CENTER
                                else -> DragHandle.NONE
                            }

                            if (activeHandle != DragHandle.NONE) {
                                currentOnManipulationChanged(true)
                            }
                        },
                        onDragEnd = {
                            if (activeHandle != DragHandle.NONE) {
                                currentOnManipulationChanged(false)
                            }
                            activeHandle = DragHandle.NONE
                        },
                        onDragCancel = {
                            if (activeHandle != DragHandle.NONE) {
                                currentOnManipulationChanged(false)
                            }
                            activeHandle = DragHandle.NONE
                        },
                        onDrag = { _, dragAmount ->
                            if (activeHandle == DragHandle.NONE) return@detectDragGestures

                            val s = currentScale
                            val minSize = currentMinBoxSizePx
                            val rect = currentCropRect

                            val dxInBitmap = dragAmount.x / s
                            val dyInBitmap = dragAmount.y / s

                            var left = rect.left
                            var top = rect.top
                            var right = rect.right
                            var bottom = rect.bottom

                            when (activeHandle) {
                                DragHandle.TOP_LEFT -> {
                                    left = (left + dxInBitmap).coerceIn(0f, right - minSize)
                                    top = (top + dyInBitmap).coerceIn(0f, bottom - minSize)
                                }
                                DragHandle.TOP_RIGHT -> {
                                    right = (right + dxInBitmap).coerceIn(left + minSize, bitmap.width.toFloat())
                                    top = (top + dyInBitmap).coerceIn(0f, bottom - minSize)
                                }
                                DragHandle.BOTTOM_LEFT -> {
                                    left = (left + dxInBitmap).coerceIn(0f, right - minSize)
                                    bottom = (bottom + dyInBitmap).coerceIn(top + minSize, bitmap.height.toFloat())
                                }
                                DragHandle.BOTTOM_RIGHT -> {
                                    right = (right + dxInBitmap).coerceIn(left + minSize, bitmap.width.toFloat())
                                    bottom = (bottom + dyInBitmap).coerceIn(top + minSize, bitmap.height.toFloat())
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

                            currentOnCropRectChanged(RectF(left, top, right, bottom))
                        }
                    )
                }
        ) {
            // Draw original bitmap
            drawImage(
                image = imageBitmap,
                dstOffset = IntOffset(offsetX.toInt(), offsetY.toInt()),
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
            .addOnCompleteListener {
                detector.close()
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

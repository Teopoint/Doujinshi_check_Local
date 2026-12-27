package com.example.doujincheck

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.doujincheck.db.DatabaseManager
import com.example.doujincheck.db.DoujinDocument
import com.example.doujincheck.db.DoujinDocument_
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val TAG = "ImageCheck"
private const val EMBEDDER_MODEL_ASSET = "mobilenet_v3_small.tflite"

private sealed interface ImageCheckState {
    data object Idle : ImageCheckState
    data object Loading : ImageCheckState
    data class MatchFound(val document: DoujinDocument, val distance: Double) : ImageCheckState
    data class NoMatch(val closestDistance: Double?) : ImageCheckState
    data class Error(val message: String) : ImageCheckState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageCheck(
    onNavigateBack: () -> Unit,
    onNavigateHome: () -> Unit,
    onNavigateDataEntry: () -> Unit,
    onNextBatchImage: () -> Unit = {},
    onCancelBatch: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val bitmap = PhotoBuffer.croppedBitmap ?: PhotoBuffer.capturedBitmap
    var embedding by remember(bitmap) { mutableStateOf<FloatArray?>(null) }
    var ignoredIds by remember(bitmap) { mutableStateOf<Set<Long>>(emptySet()) }
    var checkState by remember(bitmap) { mutableStateOf<ImageCheckState>(ImageCheckState.Idle) }

    var isSaving by remember { mutableStateOf(false) }
    var showQuickAddDialog by remember { mutableStateOf(false) }
    var quickAddTitleInput by remember { mutableStateOf("") }

    fun performQuickAdd(titleToUse: String) {
        if (isSaving || bitmap == null) return
        isSaving = true
        coroutineScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val rawTitle = titleToUse.ifBlank { generateDefaultTitle() }
                    val documentTitle = normalizeUnicodeText(rawTitle)
                    val imagePath = saveBitmapToGallery(context.applicationContext, bitmap, documentTitle)
                    val thumbPath = generateAndSaveThumbnail(context.applicationContext, bitmap, documentTitle)
                    val vectorCopy = embedding?.copyOf()

                    val document = DoujinDocument(
                        title = documentTitle,
                        imageLink = imagePath,
                        thumbnailLink = thumbPath,
                        vector = vectorCopy,
                        genre = emptyList(),
                        artist = emptyList(),
                        parody = emptyList()
                    )
                    DatabaseManager.doujinBox.put(document)
                }
                isSaving = false
                showQuickAddDialog = false
                if (PhotoBuffer.isBatchActive && PhotoBuffer.hasNextBatchItem) {
                    onNextBatchImage()
                } else {
                    PhotoBuffer.clearBatch()
                    onNavigateHome()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to quick add DoujinDocument", e)
                isSaving = false
            }
        }
    }

    val onQuickAddClick: () -> Unit = {
        val existingTitle = PhotoBuffer.imageTitle
        if (!existingTitle.isNullOrBlank()) {
            performQuickAdd(existingTitle)
        } else {
            quickAddTitleInput = ""
            showQuickAddDialog = true
        }
    }

    LaunchedEffect(bitmap) {
        if (bitmap == null) {
            embedding = null
            PhotoBuffer.embedding = null
            checkState = ImageCheckState.Idle
            return@LaunchedEffect
        }
        checkState = ImageCheckState.Loading
        try {
            val computed = withContext(Dispatchers.Default) {
                computeEmbedding(context.applicationContext, bitmap)
            }
            if (computed == null || computed.isEmpty()) {
                embedding = null
                PhotoBuffer.embedding = null
                checkState = ImageCheckState.Error("Failed to generate image embedding.")
            } else {
                embedding = computed
                PhotoBuffer.embedding = computed
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during image embedding", e)
            embedding = null
            PhotoBuffer.embedding = null
            checkState = ImageCheckState.Error(e.localizedMessage ?: "Failed to generate image embedding.")
        }
    }

    LaunchedEffect(embedding, ignoredIds) {
        val currentEmbedding = embedding ?: return@LaunchedEffect
        checkState = ImageCheckState.Loading
        checkState = withContext(Dispatchers.IO) {
            queryNextMatch(currentEmbedding, ignoredIds)
        }
    }

    val handleBack = {
        if (PhotoBuffer.isBatchActive) {
            PhotoBuffer.clearBatch()
            onCancelBatch()
        } else {
            PhotoBuffer.croppedBitmap = null
            PhotoBuffer.embedding = null
            onNavigateBack()
        }
    }

    BackHandler {
        handleBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image Check") },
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
        if (bitmap == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No image found for check.",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (PhotoBuffer.isBatchActive) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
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

            // Split comparison view: cropped bitmap on the left, matched image on the right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ImagePane(
                    title = "Cropped Image",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Cropped Image",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Fit
                    )
                }

                VerticalDivider()

                ImagePane(
                    title = if (checkState is ImageCheckState.MatchFound) "Matched Image" else "Database Match",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    MatchImagePaneContent(state = checkState)
                }
            }

            HorizontalDivider()

            when (val state = checkState) {
                ImageCheckState.Idle -> Unit

                ImageCheckState.Loading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Checking for matches...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is ImageCheckState.MatchFound -> {
                    MatchDetailsCard(
                        document = state.document,
                        distance = state.distance,
                        onIgnoreAndContinue = {
                            ignoredIds = ignoredIds + state.document.id
                        },
                        onNextBatchImage = onNextBatchImage,
                        onCancelBatch = onCancelBatch,
                        onNavigateHome = onNavigateHome
                    )
                }

                is ImageCheckState.NoMatch -> {
                    NoMatchCard(
                        closestDistance = state.closestDistance,
                        ignoredCount = ignoredIds.size,
                        onNavigateHome = {
                            PhotoBuffer.clearBatch()
                            onNavigateHome()
                        },
                        onNavigateDataEntry = {
                            PhotoBuffer.embedding = embedding
                            onNavigateDataEntry()
                        },
                        onQuickAdd = onQuickAddClick,
                        onNextBatchImage = onNextBatchImage,
                        onCancelBatch = onCancelBatch,
                        isSaving = isSaving
                    )
                }

                is ImageCheckState.Error -> {
                    ErrorCard(
                        message = state.message,
                        onCancelBatch = onCancelBatch
                    )
                }
            }
        }
    }

    if (showQuickAddDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showQuickAddDialog = false },
            title = { Text("Enter Title for Quick Add") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No title found for this image. Enter a title or tap Generate:")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = quickAddTitleInput,
                            onValueChange = { quickAddTitleInput = it },
                            label = { Text("Title") },
                            placeholder = { Text("Auto-title if blank") },
                            singleLine = true,
                            enabled = !isSaving,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { quickAddTitleInput = generateDefaultTitle() },
                            enabled = !isSaving,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Generate")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        performQuickAdd(quickAddTitleInput)
                    },
                    enabled = !isSaving
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showQuickAddDialog = false },
                    enabled = !isSaving
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ImagePane(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(8.dp),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

@Composable
private fun MatchImagePaneContent(state: ImageCheckState) {
    when (state) {
        ImageCheckState.Idle,
        ImageCheckState.Loading -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                Text(
                    text = "Searching...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        is ImageCheckState.MatchFound -> {
            val matchBitmap = remember(state.document.imageLink) {
                val file = File(state.document.imageLink)
                if (state.document.imageLink.isNotBlank() && file.exists()) {
                    try {
                        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
            }

            if (matchBitmap != null) {
                Image(
                    bitmap = matchBitmap,
                    contentDescription = state.document.title.ifBlank { "Matched Image" },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Image file unavailable",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        is ImageCheckState.NoMatch -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "No match",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        is ImageCheckState.Error -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = "Error",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun MatchDetailsCard(
    document: DoujinDocument,
    distance: Double,
    onIgnoreAndContinue: () -> Unit,
    onNextBatchImage: () -> Unit,
    onCancelBatch: () -> Unit,
    onNavigateHome: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Match Found",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = document.title.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "Cosine distance: ${"%.4f".format(Locale.US, distance)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (document.artist.isNotEmpty()) {
                    Text(
                        text = "Artist: ${document.artist.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (document.parody.isNotEmpty()) {
                    Text(
                        text = "Parody: ${document.parody.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (document.genre.isNotEmpty()) {
                    Text(
                        text = "Genre: ${document.genre.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            if (PhotoBuffer.isBatchActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onIgnoreAndContinue,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ignore Match")
                    }

                    if (PhotoBuffer.hasNextBatchItem) {
                        Button(
                            onClick = onNextBatchImage,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NavigateNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Next (${PhotoBuffer.batchCurrentNumber + 1}/${PhotoBuffer.batchTotalCount})")
                        }
                    } else {
                        Button(
                            onClick = {
                                PhotoBuffer.clearBatch()
                                onNavigateHome()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Finish Batch")
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onIgnoreAndContinue,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ignore & Continue Query")
                }
            }
        }
    }
}

@Composable
private fun NoMatchCard(
    closestDistance: Double?,
    ignoredCount: Int,
    onNavigateHome: () -> Unit,
    onNavigateDataEntry: () -> Unit,
    onQuickAdd: () -> Unit,
    onNextBatchImage: () -> Unit,
    onCancelBatch: () -> Unit,
    isSaving: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (ignoredCount > 0) "No more matches found" else "No match found",
                        style = MaterialTheme.typography.titleMedium
                    )
                    val detail = when {
                        closestDistance != null ->
                            "Closest remaining cosine distance: ${"%.4f".format(Locale.US, closestDistance)} (threshold < ${AppSettings.similarityDistanceThreshold})"
                        ignoredCount > 0 ->
                            "All $ignoredCount matching entries were ignored."
                        else ->
                            "No entries with embeddings in database yet."
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onNavigateHome,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Home", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = onQuickAdd,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FlashOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Quick Add", style = MaterialTheme.typography.labelMedium)
                    }

                    Button(
                        onClick = onNavigateDataEntry,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Data Entry", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (PhotoBuffer.isBatchActive && PhotoBuffer.hasNextBatchItem) {
                    Button(
                        onClick = onNextBatchImage,
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.NavigateNext,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Skip to Next Image (${PhotoBuffer.batchCurrentNumber + 1}/${PhotoBuffer.batchTotalCount})")
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onCancelBatch: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (PhotoBuffer.isBatchActive) {
                OutlinedButton(
                    onClick = {
                        PhotoBuffer.clearBatch()
                        onCancelBatch()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel Batch")
                }
            }
        }
    }
}

private fun computeEmbedding(context: Context, bitmap: Bitmap): FloatArray? {
    val baseOptions = BaseOptions.builder()
        .setModelAssetPath(EMBEDDER_MODEL_ASSET)
        .build()

    val options = ImageEmbedder.ImageEmbedderOptions.builder()
        .setBaseOptions(baseOptions)
        .setRunningMode(RunningMode.IMAGE)
        .setL2Normalize(true)
        .build()

    val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
        bitmap
    } else {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    return try {
        ImageEmbedder.createFromOptions(context, options).use { embedder ->
            val mpImage = BitmapImageBuilder(argbBitmap).build()
            val result = embedder.embed(mpImage)
            result.embeddingResult().embeddings().firstOrNull()?.floatEmbedding()
        }
    } finally {
        if (argbBitmap !== bitmap) {
            argbBitmap.recycle()
        }
    }
}

private fun queryNextMatch(embedding: FloatArray, ignoredIds: Set<Long>): ImageCheckState {
    return try {
        val searchLimit = AppSettings.maxNeighborResults + ignoredIds.size
        val results = DatabaseManager.doujinBox.query(
            DoujinDocument_.vector.nearestNeighbors(embedding, searchLimit)
        ).build().use { query ->
            query.findWithScores()
        }

        val bestMatch = results.firstOrNull { it.get().id !in ignoredIds }
        if (bestMatch != null && bestMatch.score < AppSettings.similarityDistanceThreshold) {
            ImageCheckState.MatchFound(bestMatch.get(), bestMatch.score)
        } else {
            ImageCheckState.NoMatch(bestMatch?.score)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Error during ObjectBox similarity search", e)
        ImageCheckState.Error(e.localizedMessage ?: "Failed to query database.")
    }
}

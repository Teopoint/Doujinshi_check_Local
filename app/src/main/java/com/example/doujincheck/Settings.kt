package com.example.doujincheck

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.doujincheck.db.DatabaseManager
import com.example.doujincheck.db.DoujinDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val TAG = "Settings"

private data class VerificationResult(
    val entriesWithoutImage: List<DoujinDocument>,
    val entriesWithoutThumbnail: List<DoujinDocument>,
    val orphanImages: List<File>,
    val orphanThumbnails: List<File>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Settings(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val maxSystemAlbumLimit = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                MediaStore.getPickImagesMaxLimit()
            } catch (_: Exception) {
                100
            }
        } else {
            100
        }
    }

    var currentDbCount by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            currentDbCount = DatabaseManager.doujinBox.count()
        }
    }

    var thresholdInput by remember { mutableStateOf(AppSettings.similarityDistanceThreshold.toString()) }
    var maxNeighborsInput by remember { mutableStateOf(AppSettings.maxNeighborResults.toString()) }
    var maxDatabaseSizeInput by remember { mutableStateOf(AppSettings.maxDatabaseSize.toString()) }
    var maxAlbumImagesInput by remember { mutableStateOf(AppSettings.maxAlbumImages.toString()) }
    var thumbnailSizeInput by remember { mutableStateOf(AppSettings.thumbnailSize.toString()) }
    var slidingWindowPagesInput by remember { mutableStateOf(AppSettings.slidingWindowPages.toString()) }

    var thresholdError by remember { mutableStateOf<String?>(null) }
    var maxNeighborsError by remember { mutableStateOf<String?>(null) }
    var maxDatabaseSizeError by remember { mutableStateOf<String?>(null) }
    var maxAlbumImagesError by remember { mutableStateOf<String?>(null) }
    var thumbnailSizeError by remember { mutableStateOf<String?>(null) }
    var slidingWindowPagesError by remember { mutableStateOf<String?>(null) }

    var isExportingDatabase by remember { mutableStateOf(false) }
    var isExportingImages by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var isRegeneratingThumbnails by remember { mutableStateOf(false) }
    var isCleaningUp by remember { mutableStateOf(false) }
    var verifyCheckedCount by remember { mutableIntStateOf(0) }
    var verifyTotalCount by remember { mutableIntStateOf(0) }
    var verifyJob by remember { mutableStateOf<Job?>(null) }
    var verificationResult by remember { mutableStateOf<VerificationResult?>(null) }

    val isBusy = isExportingDatabase || isExportingImages || isVerifying || isRegeneratingThumbnails || isCleaningUp

    val exportDatabaseLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExportingDatabase = true
        coroutineScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    exportDatabaseToUri(context, uri)
                }
                snackbarHostState.showSnackbar("Exported $count database entries.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to export database", e)
                snackbarHostState.showSnackbar(e.localizedMessage ?: "Failed to export database.")
            } finally {
                isExportingDatabase = false
            }
        }
    }

    val exportImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExportingImages = true
        coroutineScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    exportImagesToUri(context, uri)
                }
                if (count == 0) {
                    snackbarHostState.showSnackbar("No images found to export.")
                } else {
                    snackbarHostState.showSnackbar("Exported $count images.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to export images", e)
                snackbarHostState.showSnackbar(e.localizedMessage ?: "Failed to export images.")
            } finally {
                isExportingImages = false
            }
        }
    }

    BackHandler(enabled = !isBusy) {
        onNavigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        enabled = !isBusy
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Search & Database",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Current Database Entries: $currentDbCount",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = thresholdInput,
                onValueChange = {
                    thresholdInput = it
                    thresholdError = null
                },
                label = { Text("Similarity Distance Threshold") },
                supportingText = {
                    Text(
                        thresholdError
                            ?: "Cosine distance threshold for matches (default: ${AppSettings.DEFAULT_SIMILARITY_DISTANCE_THRESHOLD})"
                    )
                },
                isError = thresholdError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = maxNeighborsInput,
                onValueChange = {
                    maxNeighborsInput = it
                    maxNeighborsError = null
                },
                label = { Text("Max Neighbor Results") },
                supportingText = {
                    Text(
                        maxNeighborsError
                            ?: "Number of nearest neighbors queried (default: ${AppSettings.DEFAULT_MAX_NEIGHBOR_RESULTS})"
                    )
                },
                isError = maxNeighborsError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = maxDatabaseSizeInput,
                onValueChange = {
                    maxDatabaseSizeInput = it
                    maxDatabaseSizeError = null
                },
                label = { Text("Max Database Size") },
                supportingText = {
                    Text(
                        maxDatabaseSizeError
                            ?: "Maximum number of entries (1 - 100,000, default: ${AppSettings.DEFAULT_MAX_DATABASE_SIZE})"
                    )
                },
                isError = maxDatabaseSizeError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = maxAlbumImagesInput,
                onValueChange = {
                    maxAlbumImagesInput = it
                    maxAlbumImagesError = null
                },
                label = { Text("Max Photo Album Multi-Select Images") },
                supportingText = {
                    Text(
                        maxAlbumImagesError
                            ?: "Maximum number of photos in album multi-select (1 - $maxSystemAlbumLimit, default: ${AppSettings.DEFAULT_MAX_ALBUM_IMAGES})"
                    )
                },
                isError = maxAlbumImagesError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = "Gallery Performance & Display",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = thumbnailSizeInput,
                onValueChange = {
                    thumbnailSizeInput = it
                    thumbnailSizeError = null
                },
                label = { Text("Thumbnail Size (Pixels)") },
                supportingText = {
                    Text(
                        thumbnailSizeError
                            ?: ("Pixel dimension for gallery thumbnails (default: ${AppSettings.DEFAULT_THUMBNAIL_SIZE}).\n" +
                                    "Effect: Larger values increase preview sharpness at the cost of higher RAM usage and slower decoding times. Smaller values reduce memory usage and take less processing.\n" +
                                    "Also takes less space for the thumbnail library")
                    )
                },
                isError = thumbnailSizeError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = slidingWindowPagesInput,
                onValueChange = {
                    slidingWindowPagesInput = it
                    slidingWindowPagesError = null
                },
                label = { Text("Sliding Memory Window (Pages)") },
                supportingText = {
                    Text(
                        slidingWindowPagesError
                            ?: ("Number of adjacent pages kept in memory before and after current page (default: ${AppSettings.DEFAULT_SLIDING_WINDOW_PAGES}).\n" +
                                    "Effect: A larger window preloads more pages for smoother flipping but uses more RAM. A smaller window uses less memory but will show brief loading indicators during rapid navigation for less powerful phones.")
                    )
                },
                isError = slidingWindowPagesError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        thresholdInput = AppSettings.DEFAULT_SIMILARITY_DISTANCE_THRESHOLD.toString()
                        maxNeighborsInput = AppSettings.DEFAULT_MAX_NEIGHBOR_RESULTS.toString()
                        maxDatabaseSizeInput = AppSettings.DEFAULT_MAX_DATABASE_SIZE.toString()
                        maxAlbumImagesInput = AppSettings.DEFAULT_MAX_ALBUM_IMAGES.toString()
                        thumbnailSizeInput = AppSettings.DEFAULT_THUMBNAIL_SIZE.toString()
                        slidingWindowPagesInput = AppSettings.DEFAULT_SLIDING_WINDOW_PAGES.toString()
                        thresholdError = null
                        maxNeighborsError = null
                        maxDatabaseSizeError = null
                        maxAlbumImagesError = null
                        thumbnailSizeError = null
                        slidingWindowPagesError = null
                    },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset Defaults")
                }

                Button(
                    onClick = {
                        val parsedThreshold = thresholdInput.trim().toDoubleOrNull()
                        val parsedMaxNeighbors = maxNeighborsInput.trim().toIntOrNull()
                        val parsedMaxDbSize = maxDatabaseSizeInput.trim().toIntOrNull()
                        val parsedMaxAlbumImages = maxAlbumImagesInput.trim().toIntOrNull()
                        val parsedThumbnailSize = thumbnailSizeInput.trim().toIntOrNull()
                        val parsedSlidingWindow = slidingWindowPagesInput.trim().toIntOrNull()

                        var valid = true
                        if (parsedThreshold == null || parsedThreshold <= 0.0 || parsedThreshold > 2.0) {
                            thresholdError = "Enter a number between 0 (exclusive) and 2.0"
                            valid = false
                        }
                        if (parsedMaxNeighbors == null || parsedMaxNeighbors < 1) {
                            maxNeighborsError = "Enter an integer of at least 1"
                            valid = false
                        }
                        if (parsedMaxDbSize == null || parsedMaxDbSize < 1 || parsedMaxDbSize > AppSettings.MAX_DATABASE_SIZE_LIMIT) {
                            maxDatabaseSizeError = "Enter an integer between 1 and 100,000"
                            valid = false
                        }
                        if (parsedMaxAlbumImages == null || parsedMaxAlbumImages < 1 || parsedMaxAlbumImages > maxSystemAlbumLimit) {
                            maxAlbumImagesError = "Enter an integer between 1 and $maxSystemAlbumLimit"
                            valid = false
                        }
                        if (parsedThumbnailSize == null || parsedThumbnailSize < 50 || parsedThumbnailSize > 2000) {
                            thumbnailSizeError = "Enter a size between 50 and 2000 pixels"
                            valid = false
                        }
                        if (parsedSlidingWindow == null || parsedSlidingWindow < 1 || parsedSlidingWindow > 20) {
                            slidingWindowPagesError = "Enter a page count between 1 and 20"
                            valid = false
                        }

                        if (valid && parsedThreshold != null && parsedMaxNeighbors != null && parsedMaxDbSize != null && parsedMaxAlbumImages != null && parsedThumbnailSize != null && parsedSlidingWindow != null) {
                            AppSettings.update(
                                similarityDistanceThreshold = parsedThreshold,
                                maxNeighborResults = parsedMaxNeighbors,
                                maxDatabaseSize = parsedMaxDbSize,
                                maxAlbumImages = parsedMaxAlbumImages,
                                thumbnailSize = parsedThumbnailSize,
                                slidingWindowPages = parsedSlidingWindow
                            )
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Settings saved")
                            }
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                text = "Export Data",
                style = MaterialTheme.typography.titleMedium
            )

            Button(
                onClick = {
                    exportDatabaseLauncher.launch("doujincheck_database_${System.currentTimeMillis()}.json")
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isExportingDatabase) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Exporting Database...")
                } else {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export Database (JSON)")
                }
            }

            Button(
                onClick = {
                    exportImagesLauncher.launch("doujincheck_images_${System.currentTimeMillis()}.zip")
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isExportingImages) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Exporting Images...")
                } else {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export All Images (ZIP)")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                text = "Maintenance",
                style = MaterialTheme.typography.titleMedium
            )

            Button(
                onClick = {
                    if (isBusy) return@Button
                    isVerifying = true
                    verifyCheckedCount = 0
                    verifyTotalCount = 0
                    verificationResult = null

                    verifyJob = coroutineScope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) {
                                verifyDatabaseAndImages(
                                    context = context.applicationContext,
                                    onTotalKnown = { total ->
                                        verifyTotalCount = total
                                    },
                                    onProgress = { checked ->
                                        verifyCheckedCount = checked
                                    }
                                )
                            }
                            isVerifying = false
                            verifyJob = null
                            if (result.entriesWithoutImage.isEmpty() && result.entriesWithoutThumbnail.isEmpty() && result.orphanImages.isEmpty() && result.orphanThumbnails.isEmpty()) {
                                snackbarHostState.showSnackbar("All entries, images, and thumbnails are valid.")
                            } else {
                                verificationResult = result
                            }
                        } catch (_: CancellationException) {
                            isVerifying = false
                            verifyJob = null
                            snackbarHostState.showSnackbar("Verification cancelled.")
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to verify database", e)
                            isVerifying = false
                            verifyJob = null
                            snackbarHostState.showSnackbar(
                                e.localizedMessage ?: "Failed to verify database."
                            )
                        }
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.FactCheck,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Verify Database & Images")
            }

            Button(
                onClick = {
                    if (isBusy) return@Button
                    isRegeneratingThumbnails = true
                    coroutineScope.launch {
                        try {
                            val count = withContext(Dispatchers.IO) {
                                regenerateMissingThumbnails(context.applicationContext)
                            }
                            isRegeneratingThumbnails = false
                            snackbarHostState.showSnackbar("Regenerated $count missing thumbnails.")
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to regenerate thumbnails", e)
                            isRegeneratingThumbnails = false
                            snackbarHostState.showSnackbar(e.localizedMessage ?: "Failed to regenerate thumbnails.")
                        }
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRegeneratingThumbnails) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Regenerating Thumbnails...")
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Regenerate Missing Thumbnails")
                }
            }
        }
    }

    if (isVerifying) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = { Text("Verifying Database") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (verifyTotalCount > 0) {
                        val progress = (verifyCheckedCount.toFloat() / verifyTotalCount.toFloat())
                            .coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = "$verifyCheckedCount / $verifyTotalCount entries checked",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        verifyJob?.cancel()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val pendingResult = verificationResult
    if (pendingResult != null) {
        val missingCount = pendingResult.entriesWithoutImage.size
        val missingThumbCount = pendingResult.entriesWithoutThumbnail.size
        val orphanCount = pendingResult.orphanImages.size
        val orphanThumbCount = pendingResult.orphanThumbnails.size

        AlertDialog(
            onDismissRequest = {
                if (!isCleaningUp) {
                    verificationResult = null
                }
            },
            properties = DialogProperties(
                dismissOnBackPress = !isCleaningUp,
                dismissOnClickOutside = !isCleaningUp
            ),
            title = { Text("Verification Issues Found") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (missingCount > 0) {
                        Text(
                            text = "$missingCount database ${if (missingCount == 1) "entry has" else "entries have"} no image file:",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        pendingResult.entriesWithoutImage.take(10).forEach { doc ->
                            val label = doc.title.ifBlank { "Entry #${doc.id}" }
                            Text(
                                text = "• $label",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (missingThumbCount > 0) {
                        Text(
                            text = "$missingThumbCount database ${if (missingThumbCount == 1) "entry has" else "entries have"} no valid thumbnail.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (orphanCount > 0) {
                        Text(
                            text = "$orphanCount image ${if (orphanCount == 1) "file has" else "files have"} no database entry.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (orphanThumbCount > 0) {
                        Text(
                            text = "$orphanThumbCount thumbnail ${if (orphanThumbCount == 1) "file has" else "files have"} no database entry.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Do you want to clean them up / delete invalid items?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isCleaningUp) return@Button
                        isCleaningUp = true
                        coroutineScope.launch {
                            try {
                                val (deletedEntries, deletedImages, deletedThumbs) = withContext(Dispatchers.IO) {
                                    var removedDocs = 0
                                    if (pendingResult.entriesWithoutImage.isNotEmpty()) {
                                        val ids = pendingResult.entriesWithoutImage.map { it.id }
                                        DatabaseManager.doujinBox.removeByIds(ids)
                                        removedDocs = ids.size
                                    }

                                    var removedFiles = 0
                                    for (file in pendingResult.orphanImages) {
                                        if (!file.exists() || file.delete()) {
                                            removedFiles++
                                        }
                                    }

                                    var removedThumbs = 0
                                    for (file in pendingResult.orphanThumbnails) {
                                        if (!file.exists() || file.delete()) {
                                            removedThumbs++
                                        }
                                    }
                                    Triple(removedDocs, removedFiles, removedThumbs)
                                }
                                verificationResult = null
                                withContext(Dispatchers.IO) {
                                    currentDbCount = DatabaseManager.doujinBox.count()
                                }
                                snackbarHostState.showSnackbar(
                                    "Cleaned up $deletedEntries entries, $deletedImages images, and $deletedThumbs thumbnails."
                                )
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to clean up invalid entries/images", e)
                                snackbarHostState.showSnackbar(
                                    e.localizedMessage ?: "Failed to clean up."
                                )
                            } finally {
                                isCleaningUp = false
                            }
                        }
                    },
                    enabled = !isCleaningUp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    if (isCleaningUp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cleaning...")
                    } else {
                        Text("Clean Up")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { verificationResult = null },
                    enabled = !isCleaningUp
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private suspend fun verifyDatabaseAndImages(
    context: Context,
    onTotalKnown: suspend (Int) -> Unit,
    onProgress: suspend (Int) -> Unit
): VerificationResult {
    val documents = DatabaseManager.doujinBox.all
    val total = documents.size
    withContext(Dispatchers.Main) {
        onTotalKnown(total)
        onProgress(0)
    }

    val entriesWithoutImage = mutableListOf<DoujinDocument>()
    val entriesWithoutThumbnail = mutableListOf<DoujinDocument>()
    val linkedImagePaths = HashSet<String>(documents.size)
    val linkedThumbPaths = HashSet<String>(documents.size)
    val updateStep = if (total > 200) maxOf(1, total / 100) else 1

    for ((index, doc) in documents.withIndex()) {
        currentCoroutineContext().ensureActive()
        val imageLink = doc.imageLink
        val imageFile = if (imageLink.isNotBlank()) File(imageLink) else null
        if (imageFile == null || !imageFile.isFile) {
            entriesWithoutImage.add(doc)
        } else {
            linkedImagePaths.add(normalizedPath(imageFile))
        }

        val thumbLink = doc.thumbnailLink
        val thumbFile = if (thumbLink.isNotBlank()) File(thumbLink) else null
        if (thumbFile == null || !thumbFile.isFile) {
            entriesWithoutThumbnail.add(doc)
        } else {
            linkedThumbPaths.add(normalizedPath(thumbFile))
        }

        val checked = index + 1
        if (checked % updateStep == 0 || checked == total) {
            withContext(Dispatchers.Main) {
                onProgress(checked)
            }
        }
    }

    currentCoroutineContext().ensureActive()
    val galleryFolder = File(context.filesDir, "pictures")
    val validExtensions = setOf("jpg", "jpeg", "png", "webp")
    val imageFiles = galleryFolder.listFiles { file ->
        file.isFile && file.extension.lowercase() in validExtensions
    }?.toList().orEmpty()

    val orphanImages = mutableListOf<File>()
    for (file in imageFiles) {
        currentCoroutineContext().ensureActive()
        if (normalizedPath(file) !in linkedImagePaths) {
            orphanImages.add(file)
        }
    }

    val thumbFolder = File(context.filesDir, "thumbnails")
    val thumbFiles = thumbFolder.listFiles { file ->
        file.isFile && file.extension.lowercase() in validExtensions
    }?.toList().orEmpty()

    val orphanThumbnails = mutableListOf<File>()
    for (file in thumbFiles) {
        currentCoroutineContext().ensureActive()
        if (normalizedPath(file) !in linkedThumbPaths) {
            orphanThumbnails.add(file)
        }
    }

    return VerificationResult(
        entriesWithoutImage = entriesWithoutImage,
        entriesWithoutThumbnail = entriesWithoutThumbnail,
        orphanImages = orphanImages,
        orphanThumbnails = orphanThumbnails
    )
}

private fun regenerateMissingThumbnails(context: Context): Int {
    val documents = DatabaseManager.doujinBox.all
    var regeneratedCount = 0

    for (doc in documents) {
        val thumbFile = if (doc.thumbnailLink.isNotBlank()) File(doc.thumbnailLink) else null
        if (thumbFile == null || !thumbFile.isFile) {
            val imageFile = if (doc.imageLink.isNotBlank()) File(doc.imageLink) else null
            if (imageFile != null && imageFile.isFile) {
                val newThumbPath = generateAndSaveThumbnailFromFile(
                    context,
                    imageFile,
                    doc.title.ifBlank { imageFile.nameWithoutExtension }
                )
                doc.thumbnailLink = newThumbPath
                DatabaseManager.doujinBox.put(doc)
                regeneratedCount++
            }
        }
    }
    return regeneratedCount
}

private fun normalizedPath(file: File): String {
    return try {
        file.canonicalPath
    } catch (_: Exception) {
        file.absolutePath
    }
}

private fun exportDatabaseToUri(context: Context, uri: Uri): Int {
    val documents = DatabaseManager.doujinBox.all
    val jsonArray = JSONArray()

    for (doc in documents) {
        val obj = JSONObject().apply {
            put("id", doc.id)
            put("title", doc.title)
            put("imageLink", doc.imageLink)
            put("thumbnailLink", doc.thumbnailLink)
            put("genre", JSONArray(doc.genre))
            put("artist", JSONArray(doc.artist))
            put("parody", JSONArray(doc.parody))
            doc.vector?.let { vec ->
                val vecArray = JSONArray()
                for (value in vec) {
                    vecArray.put(value.toDouble())
                }
                put("vector", vecArray)
            }
        }
        jsonArray.put(obj)
    }

    val outputStream = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Unable to open destination file.")
    outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
        writer.write(jsonArray.toString(2))
    }

    return documents.size
}

private fun exportImagesToUri(context: Context, uri: Uri): Int {
    val galleryFolder = File(context.filesDir, "pictures")
    val imageFiles = galleryFolder.listFiles { file -> file.isFile }?.toList().orEmpty()
    if (imageFiles.isEmpty()) {
        return 0
    }

    val outputStream = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Unable to open destination file.")
    ZipOutputStream(outputStream.buffered()).use { zipOut ->
        val buffer = ByteArray(8192)
        for (file in imageFiles) {
            zipOut.putNextEntry(ZipEntry(file.name))
            FileInputStream(file).use { input ->
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    zipOut.write(buffer, 0, bytesRead)
                }
            }
            zipOut.closeEntry()
        }
    }

    return imageFiles.size
}

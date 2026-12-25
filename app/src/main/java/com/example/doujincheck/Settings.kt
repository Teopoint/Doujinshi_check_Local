package com.example.doujincheck

import android.content.Context
import android.net.Uri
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.doujincheck.db.DatabaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val TAG = "Settings"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Settings(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var thresholdInput by remember { mutableStateOf(AppSettings.similarityDistanceThreshold.toString()) }
    var maxNeighborsInput by remember { mutableStateOf(AppSettings.maxNeighborResults.toString()) }
    var maxDatabaseSizeInput by remember { mutableStateOf(AppSettings.maxDatabaseSize.toString()) }

    var thresholdError by remember { mutableStateOf<String?>(null) }
    var maxNeighborsError by remember { mutableStateOf<String?>(null) }
    var maxDatabaseSizeError by remember { mutableStateOf<String?>(null) }

    var isExportingDatabase by remember { mutableStateOf(false) }
    var isExportingImages by remember { mutableStateOf(false) }
    val isExporting = isExportingDatabase || isExportingImages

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

    BackHandler(enabled = !isExporting) {
        onNavigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        enabled = !isExporting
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
                enabled = !isExporting,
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
                enabled = !isExporting,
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
                            ?: "Maximum number of entries (default: ${AppSettings.DEFAULT_MAX_DATABASE_SIZE})"
                    )
                },
                isError = maxDatabaseSizeError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !isExporting,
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
                        thresholdError = null
                        maxNeighborsError = null
                        maxDatabaseSizeError = null
                    },
                    enabled = !isExporting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset Defaults")
                }

                Button(
                    onClick = {
                        val parsedThreshold = thresholdInput.trim().toDoubleOrNull()
                        val parsedMaxNeighbors = maxNeighborsInput.trim().toIntOrNull()
                        val parsedMaxDbSize = maxDatabaseSizeInput.trim().toIntOrNull()

                        var valid = true
                        if (parsedThreshold == null || parsedThreshold <= 0.0 || parsedThreshold > 2.0) {
                            thresholdError = "Enter a number between 0 (exclusive) and 2.0"
                            valid = false
                        }
                        if (parsedMaxNeighbors == null || parsedMaxNeighbors < 1) {
                            maxNeighborsError = "Enter an integer of at least 1"
                            valid = false
                        }
                        if (parsedMaxDbSize == null || parsedMaxDbSize < 1) {
                            maxDatabaseSizeError = "Enter an integer of at least 1"
                            valid = false
                        }

                        if (valid && parsedThreshold != null && parsedMaxNeighbors != null && parsedMaxDbSize != null) {
                            AppSettings.update(
                                similarityDistanceThreshold = parsedThreshold,
                                maxNeighborResults = parsedMaxNeighbors,
                                maxDatabaseSize = parsedMaxDbSize
                            )
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Settings saved")
                            }
                        }
                    },
                    enabled = !isExporting,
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
                enabled = !isExporting,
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
                enabled = !isExporting,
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
        }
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

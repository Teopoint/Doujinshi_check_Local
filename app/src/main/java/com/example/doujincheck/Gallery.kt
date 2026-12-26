package com.example.doujincheck

import android.graphics.BitmapFactory
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.doujincheck.db.DatabaseManager
import com.example.doujincheck.db.DoujinDocument
import com.example.doujincheck.db.DoujinDocument_
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "Gallery"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Gallery(
    onNavigateBack: () -> Unit,
    onNavigateCamera: () -> Unit,
    isDatabaseFull: Boolean = false,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Target folder inside app internal storage for gallery pictures
    val galleryFolder = remember(context) {
        File(context.filesDir, "pictures").apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    var imageFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    var editingFile by remember { mutableStateOf<File?>(null) }
    var editingDocument by remember { mutableStateOf<DoujinDocument?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(galleryFolder, refreshTrigger) {
        val files = withContext(Dispatchers.IO) {
            galleryFolder.listFiles { file ->
                file.isFile && (file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp"))
            }?.toList() ?: emptyList()
        }
        imageFiles = files
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gallery") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            BottomAppBar {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back button on the left
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }

                    // Camera button in the middle
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = onNavigateCamera,
                            enabled = !isDatabaseFull
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = "Camera"
                            )
                        }
                    }

                    // Spacer on the right to balance middle button
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (imageFiles.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No pictures yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Folder path: ${galleryFolder.absolutePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(imageFiles, key = { it.absolutePath }) { file ->
                        val bitmap = remember(file) {
                            try {
                                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                            } catch (_: Exception) {
                                null
                            }
                        }

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    coroutineScope.launch {
                                        val document = withContext(Dispatchers.IO) {
                                            findDocumentForFile(file)
                                        }
                                        if (document != null) {
                                            saveError = null
                                            editingFile = file
                                            editingDocument = document
                                        } else {
                                            snackbarHostState.showSnackbar(
                                                "No database entry found for ${file.name}"
                                            )
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val currentDocument = editingDocument
    val currentFile = editingFile
    if (currentDocument != null && currentFile != null) {
        EditEntryDialog(
            document = currentDocument,
            isSaving = isSaving,
            isDeleting = isDeleting,
            errorMessage = saveError,
            onDismiss = {
                if (!isSaving && !isDeleting) {
                    editingDocument = null
                    editingFile = null
                    saveError = null
                }
            },
            onSave = { newTitle, newGenre, newArtist, newParody ->
                if (isSaving || isDeleting) return@EditEntryDialog
                isSaving = true
                saveError = null

                val trimmedTitle = normalizeUnicodeText(newTitle)
                val genreList = parseTagList(newGenre)
                val artistList = parseTagList(newArtist)
                val parodyList = parseTagList(newParody)

                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val updatedFile = renameFileToTitle(currentFile, trimmedTitle)
                            currentDocument.title = trimmedTitle
                            currentDocument.imageLink = updatedFile.absolutePath
                            currentDocument.genre = genreList
                            currentDocument.artist = artistList
                            currentDocument.parody = parodyList
                            DatabaseManager.doujinBox.put(currentDocument)
                        }
                        isSaving = false
                        editingDocument = null
                        editingFile = null
                        refreshTrigger++
                        snackbarHostState.showSnackbar("Entry updated")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update entry", e)
                        saveError = e.localizedMessage ?: "Failed to update entry."
                        isSaving = false
                    }
                }
            },
            onDelete = {
                if (isSaving || isDeleting) return@EditEntryDialog
                isDeleting = true
                saveError = null

                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (currentFile.exists() && !currentFile.delete()) {
                                throw IllegalStateException("Failed to delete image file: ${currentFile.name}")
                            }
                            DatabaseManager.doujinBox.remove(currentDocument.id)
                        }
                        isDeleting = false
                        editingDocument = null
                        editingFile = null
                        refreshTrigger++
                        snackbarHostState.showSnackbar("Entry deleted")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to delete entry", e)
                        saveError = e.localizedMessage ?: "Failed to delete entry."
                        isDeleting = false
                    }
                }
            }
        )
    }

    BackHandler(enabled = editingDocument == null) {
        onNavigateBack.invoke()
    }
}

@Composable
private fun EditEntryDialog(
    document: DoujinDocument,
    isSaving: Boolean,
    isDeleting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (title: String, genre: String, artist: String, parody: String) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(document.id) { mutableStateOf(document.title) }
    var genreInput by remember(document.id) { mutableStateOf(document.genre.joinToString(", ")) }
    var artistInput by remember(document.id) { mutableStateOf(document.artist.joinToString(", ")) }
    var parodyInput by remember(document.id) { mutableStateOf(document.parody.joinToString(", ")) }
    var showDeleteConfirmation by remember(document.id) { mutableStateOf(false) }

    val isBusy = isSaving || isDeleting

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genreInput,
                    onValueChange = { genreInput = it },
                    label = { Text("Genre") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artistInput,
                    onValueChange = { artistInput = it },
                    label = { Text("Artist") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = parodyInput,
                    onValueChange = { parodyInput = it },
                    label = { Text("Parody") },
                    placeholder = { Text("Separate with , 、 or ，") },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showDeleteConfirmation = true },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Deleting...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete Entry")
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, genreInput, artistInput, parodyInput) },
                enabled = !isBusy
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy
            ) {
                Text("Cancel")
            }
        }
    )

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = {
                if (!isDeleting) showDeleteConfirmation = false
            },
            title = { Text("Delete Image?") },
            text = {
                Text(
                    "This will permanently delete \"${document.title.ifBlank { "this entry" }}\" and its image file."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        onDelete()
                    },
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmation = false },
                    enabled = !isDeleting
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun findDocumentForFile(file: File): DoujinDocument? {
    return DatabaseManager.doujinBox
        .query(DoujinDocument_.imageLink.equal(file.absolutePath))
        .build()
        .use { it.findFirst() }
}

private fun renameFileToTitle(file: File, title: String): File {
    val sanitized = sanitizeFileName(title)
    if (sanitized.isEmpty()) {
        return file
    }
    val parent = file.parentFile ?: return file
    val extension = file.extension.ifEmpty { "jpg" }

    // If the file already matches the target title (without a new collision), keep it as-is.
    if (file.nameWithoutExtension == sanitized) {
        return file
    }

    var target = File(parent, "$sanitized.$extension")
    var suffix = 1
    while (target.exists() && target.absolutePath != file.absolutePath) {
        target = File(parent, "${sanitized}_$suffix.$extension")
        suffix++
    }

    if (target.absolutePath == file.absolutePath) {
        return file
    }

    if (!file.renameTo(target)) {
        throw IllegalStateException("Failed to rename ${file.name} to ${target.name}")
    }
    return target
}

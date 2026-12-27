package com.example.doujincheck

import android.graphics.Bitmap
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.doujincheck.db.DatabaseManager
import com.example.doujincheck.db.DoujinDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "DataEntry"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataEntry(
    onNavigateBack: () -> Unit,
    onNavigateHome: () -> Unit,
    onNextBatchImage: () -> Unit = {},
    onCancelBatch: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val bitmap = PhotoBuffer.croppedBitmap ?: PhotoBuffer.capturedBitmap
    val vector = PhotoBuffer.embedding

    var title by remember { mutableStateOf(PhotoBuffer.imageTitle.orEmpty()) }
    var genreInput by remember { mutableStateOf("") }
    var artistInput by remember { mutableStateOf("") }
    var parodyInput by remember { mutableStateOf("") }

    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val handleBack = {
        if (PhotoBuffer.isBatchActive) {
            PhotoBuffer.clearBatch()
            onCancelBatch()
        } else {
            onNavigateBack()
        }
    }

    BackHandler(enabled = !isSaving) {
        handleBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Data Entry") },
                navigationIcon = {
                    IconButton(
                        onClick = handleBack,
                        enabled = !isSaving
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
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
                            enabled = !isSaving,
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

            if (bitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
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
            }

            if (vector != null) {
                Text(
                    text = "Embedding vector ready (${vector.size} dimensions)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Warning: No embedding vector found for this image.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("Leave blank or tap Generate to auto-title") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { title = generateDefaultTitle() },
                    enabled = !isSaving,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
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

            OutlinedTextField(
                value = genreInput,
                onValueChange = { genreInput = it },
                label = { Text("Genre") },
                placeholder = { Text("Separate with , 、 or ，") },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = artistInput,
                onValueChange = { artistInput = it },
                label = { Text("Artist") },
                placeholder = { Text("Separate with , 、 or ，") },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = parodyInput,
                onValueChange = { parodyInput = it },
                label = { Text("Parody") },
                placeholder = { Text("Separate with , 、 or ，") },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

            errorMessage?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        PhotoBuffer.clearBatch()
                        onNavigateHome()
                    },
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (PhotoBuffer.isBatchActive) "Cancel Batch" else "Home")
                }

                Button(
                    onClick = {
                        if (isSaving) return@Button
                        isSaving = true
                        errorMessage = null

                        val titleToUse = title.ifBlank { generateDefaultTitle() }
                        val documentTitle = normalizeUnicodeText(titleToUse)
                        val genreList = parseTagList(genreInput)
                        val artistList = parseTagList(artistInput)
                        val parodyList = parseTagList(parodyInput)
                        val vectorCopy = vector?.copyOf()

                        coroutineScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val imagePath = if (bitmap != null) {
                                        saveBitmapToGallery(context.applicationContext, bitmap, documentTitle)
                                    } else {
                                        ""
                                    }

                                    val thumbPath = if (bitmap != null) {
                                        generateAndSaveThumbnail(context.applicationContext, bitmap, documentTitle)
                                    } else {
                                        ""
                                    }

                                    val document = DoujinDocument(
                                        title = documentTitle,
                                        imageLink = imagePath,
                                        thumbnailLink = thumbPath,
                                        vector = vectorCopy,
                                        genre = genreList,
                                        artist = artistList,
                                        parody = parodyList
                                    )
                                    DatabaseManager.doujinBox.put(document)
                                }
                                if (PhotoBuffer.isBatchActive && PhotoBuffer.hasNextBatchItem) {
                                    isSaving = false
                                    onNextBatchImage()
                                } else {
                                    PhotoBuffer.clearBatch()
                                    onNavigateHome()
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to save DoujinDocument", e)
                                errorMessage = e.localizedMessage ?: "Failed to save entry."
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Saving...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (PhotoBuffer.isBatchActive && PhotoBuffer.hasNextBatchItem)
                                "Save & Next (${PhotoBuffer.batchCurrentNumber + 1}/${PhotoBuffer.batchTotalCount})"
                            else
                                "Save Entry"
                        )
                    }
                }
            }
        }
    }
}



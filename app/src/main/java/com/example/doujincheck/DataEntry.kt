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
import java.text.Normalizer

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

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )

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

                        val documentTitle = normalizeUnicodeText(title)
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

internal fun normalizeUnicodeText(raw: String): String {
    return Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
}

internal fun parseTagList(raw: String): List<String> {
    return Normalizer.normalize(raw, Normalizer.Form.NFC)
        .split(',', '、', '，', '､')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

internal fun sanitizeFileName(raw: String, maxUtf8Bytes: Int = 200): String {
    val sanitized = normalizeUnicodeText(raw)
        .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
        .trim()
        .trimEnd('.')
    return truncateToUtf8Bytes(sanitized, maxUtf8Bytes).trimEnd('.')
}

private fun truncateToUtf8Bytes(input: String, maxBytes: Int): String {
    val result = StringBuilder()
    var bytesUsed = 0
    var i = 0
    while (i < input.length) {
        val codePoint = input.codePointAt(i)
        val charCount = Character.charCount(codePoint)
        val chunk = input.substring(i, i + charCount)
        val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size
        if (bytesUsed + chunkBytes > maxBytes) {
            break
        }
        result.append(chunk)
        bytesUsed += chunkBytes
        i += charCount
    }
    return result.toString()
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, title: String): String {
    val galleryFolder = File(context.filesDir, "pictures").apply {
        if (!exists()) {
            mkdirs()
        }
    }
    val baseName = sanitizeFileName(title).ifEmpty { "doujin_${System.currentTimeMillis()}" }
    var file = File(galleryFolder, "$baseName.jpg")
    var suffix = 1
    while (file.exists()) {
        file = File(galleryFolder, "${baseName}_$suffix.jpg")
        suffix++
    }
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
    }
    return file.absolutePath
}

internal fun generateAndSaveThumbnail(context: Context, sourceBitmap: Bitmap, title: String): String {
    val thumbFolder = File(context.filesDir, "thumbnails").apply {
        if (!exists()) {
            mkdirs()
        }
    }
    val baseName = sanitizeFileName(title).ifEmpty { "thumb_${System.currentTimeMillis()}" }
    var file = File(thumbFolder, "$baseName.jpg")
    var suffix = 1
    while (file.exists()) {
        file = File(thumbFolder, "${baseName}_$suffix.jpg")
        suffix++
    }

    val targetSize = AppSettings.thumbnailSize
    val width = sourceBitmap.width
    val height = sourceBitmap.height
    val scale = minOf(targetSize.toFloat() / width, targetSize.toFloat() / height, 1.0f)
    val thumbBitmap = if (scale < 1.0f) {
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(sourceBitmap, newWidth, newHeight, true)
    } else {
        sourceBitmap
    }

    FileOutputStream(file).use { out ->
        thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
    }
    if (thumbBitmap !== sourceBitmap && !thumbBitmap.isRecycled) {
        thumbBitmap.recycle()
    }
    return file.absolutePath
}

internal fun generateAndSaveThumbnailFromFile(context: Context, imageFile: File, title: String): String {
    val thumbFolder = File(context.filesDir, "thumbnails").apply {
        if (!exists()) {
            mkdirs()
        }
    }
    val baseName = sanitizeFileName(title).ifEmpty { "thumb_${System.currentTimeMillis()}" }
    var file = File(thumbFolder, "$baseName.jpg")
    var suffix = 1
    while (file.exists()) {
        file = File(thumbFolder, "${baseName}_$suffix.jpg")
        suffix++
    }

    val targetSize = AppSettings.thumbnailSize
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeFile(imageFile.absolutePath, options)
    val photoWidth = options.outWidth
    val photoHeight = options.outHeight

    var scaleFactor = 1
    if (photoWidth > targetSize || photoHeight > targetSize) {
        val halfWidth = photoWidth / 2
        val halfHeight = photoHeight / 2
        while ((halfWidth / scaleFactor) >= targetSize && (halfHeight / scaleFactor) >= targetSize) {
            scaleFactor *= 2
        }
    }

    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = scaleFactor
        inJustDecodeBounds = false
    }
    val bitmap = BitmapFactory.decodeFile(imageFile.absolutePath, decodeOptions)

    if (bitmap != null) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bitmap.recycle()
    } else {
        file.createNewFile()
    }
    return file.absolutePath
}

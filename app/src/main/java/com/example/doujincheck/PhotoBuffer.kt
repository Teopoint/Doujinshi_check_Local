package com.example.doujincheck

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class BatchItem(
    val uri: Uri,
    val title: String?
)

/**
 * Buffer object to hold captured/cropped photos and handle multi-image batch queueing.
 */
object PhotoBuffer {
    var capturedBitmap by mutableStateOf<Bitmap?>(null)
    var croppedBitmap by mutableStateOf<Bitmap?>(null)
    var embedding by mutableStateOf<FloatArray?>(null)
    var imageTitle by mutableStateOf<String?>(null)

    // Batch management
    var batchItems by mutableStateOf<List<BatchItem>>(emptyList())
        private set
    var currentBatchIndex by mutableIntStateOf(0)
        private set

    val isBatchActive: Boolean
        get() = batchItems.size > 1

    val batchTotalCount: Int
        get() = batchItems.size

    val batchCurrentNumber: Int
        get() = if (batchItems.isNotEmpty()) currentBatchIndex + 1 else 0

    val hasNextBatchItem: Boolean
        get() = currentBatchIndex < batchItems.size - 1

    fun setBatch(items: List<BatchItem>) {
        batchItems = items
        currentBatchIndex = 0
    }

    fun loadBatchItem(context: Context, index: Int): Boolean {
        if (index !in batchItems.indices) return false
        val item = batchItems[index]
        currentBatchIndex = index
        val bitmap = decodeBitmapFromUri(context, item.uri)
        capturedBitmap = bitmap
        imageTitle = item.title
        croppedBitmap = null
        embedding = null
        return bitmap != null
    }

    fun advanceToNextBatchItem(context: Context): Boolean {
        if (!hasNextBatchItem) return false
        return loadBatchItem(context, currentBatchIndex + 1)
    }

    fun clearBatch() {
        batchItems = emptyList()
        currentBatchIndex = 0
        clear()
    }

    fun clear() {
        capturedBitmap = null
        croppedBitmap = null
        embedding = null
        imageTitle = null
    }

    fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true

                val maxDimension = 4096
                val width = info.size.width
                val height = info.size.height
                if (width > maxDimension || height > maxDimension) {
                    val scale = maxDimension.toFloat() / maxOf(width, height).toFloat()
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("PhotoBuffer", "Error decoding bitmap from URI: $uri", e)
            null
        }
    }
}

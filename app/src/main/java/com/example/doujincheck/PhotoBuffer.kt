package com.example.doujincheck

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Buffer object to hold the captured and cropped photo for passing between screens.
 */
object PhotoBuffer {
    var capturedBitmap by mutableStateOf<Bitmap?>(null)
    var croppedBitmap by mutableStateOf<Bitmap?>(null)
    var embedding by mutableStateOf<FloatArray?>(null)
    var imageTitle by mutableStateOf<String?>(null)

    fun clear() {
        capturedBitmap = null
        croppedBitmap = null
        embedding = null
        imageTitle = null
    }
}

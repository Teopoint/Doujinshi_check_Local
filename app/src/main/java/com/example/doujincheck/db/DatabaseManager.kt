package com.example.doujincheck.db

import android.content.Context
import android.util.Log
import com.example.doujincheck.generateAndSaveThumbnailFromFile
import com.example.doujincheck.normalizeUnicodeText
import io.objectbox.Box
import io.objectbox.BoxStore
import java.io.File

object DatabaseManager {
    private lateinit var boxStore: BoxStore
    lateinit var doujinBox: Box<DoujinDocument>
        private set

    fun init(context: Context) {
        // ObjectBox will automatically create the database files in the app's internal files directory
        boxStore = MyObjectBox.builder()
            .androidContext(context.applicationContext)
            .build()

        doujinBox = boxStore.boxFor(DoujinDocument::class.java)
    }

    fun runDatabaseMigrationChecksWithProgress(context: Context, onStatusUpdate: (String) -> Unit) {
        try {
            onStatusUpdate("Loading database records...")
            val documents = doujinBox.all
            val total = documents.size
            var updatedCount = 0
            val docsToUpdate = mutableListOf<DoujinDocument>()

            for ((index, doc) in documents.withIndex()) {
                if (total > 0 && (index % 10 == 0 || index == total - 1)) {
                    onStatusUpdate("Checking entry ${index + 1} of $total...")
                }
                var modified = false

                // 1. Check title
                if (doc.title.isBlank() && doc.imageLink.isNotBlank()) {
                    val file = File(doc.imageLink)
                    if (file.exists()) {
                        doc.title = normalizeUnicodeText(file.nameWithoutExtension)
                        modified = true
                    }
                }

                // 2. Check thumbnailLink (old entries missing thumbnail var or invalid thumbnail)
                val thumbFile = if (doc.thumbnailLink.isNotBlank()) File(doc.thumbnailLink) else null
                if (thumbFile == null || !thumbFile.isFile) {
                    val imageFile = if (doc.imageLink.isNotBlank()) File(doc.imageLink) else null
                    if (imageFile != null && imageFile.isFile) {
                        onStatusUpdate("Generating thumbnail for ${doc.title.ifBlank { "entry #${doc.id}" }}...")
                        val newThumbPath = generateAndSaveThumbnailFromFile(
                            context,
                            imageFile,
                            doc.title.ifBlank { imageFile.nameWithoutExtension }
                        )
                        doc.thumbnailLink = newThumbPath
                        modified = true
                    }
                }

                // 3. General check for all fields / variables for future schema compatibility
                if (doc.genre.isEmpty() && doc.genre !is List) {
                    doc.genre = emptyList()
                    modified = true
                }
                if (doc.artist.isEmpty() && doc.artist !is List) {
                    doc.artist = emptyList()
                    modified = true
                }
                if (doc.parody.isEmpty() && doc.parody !is List) {
                    doc.parody = emptyList()
                    modified = true
                }

                if (modified) {
                    docsToUpdate.add(doc)
                    updatedCount++
                }
            }

            if (docsToUpdate.isNotEmpty()) {
                onStatusUpdate("Saving updated entries ($updatedCount)...")
                doujinBox.put(docsToUpdate)
                Log.i("DatabaseManager", "Migrated and updated $updatedCount legacy database entries.")
            }
            onStatusUpdate("Ready")
        } catch (e: Exception) {
            Log.e("DatabaseManager", "Failed to run database migration checks", e)
            onStatusUpdate("Ready")
        }
    }

    fun close() {
        if (::boxStore.isInitialized) {
            boxStore.close()
        }
    }
}

package com.example.doujincheck.db

import android.content.Context
import io.objectbox.Box
import io.objectbox.BoxStore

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

    fun close() {
        if (::boxStore.isInitialized) {
            boxStore.close()
        }
    }
}

package com.example.doujincheck

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

object AppSettings {
    private const val PREFS_NAME = "doujincheck_settings"
    private const val KEY_SIMILARITY_DISTANCE_THRESHOLD = "similarity_distance_threshold"
    private const val KEY_MAX_NEIGHBOR_RESULTS = "max_neighbor_results"
    private const val KEY_MAX_DATABASE_SIZE = "max_database_size"
    private const val KEY_MAX_ALBUM_IMAGES = "max_album_images"

    const val DEFAULT_SIMILARITY_DISTANCE_THRESHOLD = 0.22
    const val DEFAULT_MAX_NEIGHBOR_RESULTS = 5
    const val DEFAULT_MAX_DATABASE_SIZE = 10000
    const val DEFAULT_MAX_ALBUM_IMAGES = 10

    private var prefs: SharedPreferences? = null

    var similarityDistanceThreshold by mutableDoubleStateOf(DEFAULT_SIMILARITY_DISTANCE_THRESHOLD)
        private set

    var maxNeighborResults by mutableIntStateOf(DEFAULT_MAX_NEIGHBOR_RESULTS)
        private set

    var maxDatabaseSize by mutableIntStateOf(DEFAULT_MAX_DATABASE_SIZE)
        private set

    var maxAlbumImages by mutableIntStateOf(DEFAULT_MAX_ALBUM_IMAGES)
        private set

    fun init(context: Context) {
        val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sharedPrefs
        similarityDistanceThreshold = sharedPrefs
            .getFloat(KEY_SIMILARITY_DISTANCE_THRESHOLD, DEFAULT_SIMILARITY_DISTANCE_THRESHOLD.toFloat())
            .toDouble()
        maxNeighborResults = sharedPrefs.getInt(KEY_MAX_NEIGHBOR_RESULTS, DEFAULT_MAX_NEIGHBOR_RESULTS)
        maxDatabaseSize = sharedPrefs.getInt(KEY_MAX_DATABASE_SIZE, DEFAULT_MAX_DATABASE_SIZE)
        maxAlbumImages = sharedPrefs.getInt(KEY_MAX_ALBUM_IMAGES, DEFAULT_MAX_ALBUM_IMAGES)
    }

    fun update(
        similarityDistanceThreshold: Double,
        maxNeighborResults: Int,
        maxDatabaseSize: Int,
        maxAlbumImages: Int = DEFAULT_MAX_ALBUM_IMAGES
    ) {
        this.similarityDistanceThreshold = similarityDistanceThreshold
        this.maxNeighborResults = maxNeighborResults
        this.maxDatabaseSize = maxDatabaseSize
        this.maxAlbumImages = maxAlbumImages

        prefs?.edit()
            ?.putFloat(KEY_SIMILARITY_DISTANCE_THRESHOLD, similarityDistanceThreshold.toFloat())
            ?.putInt(KEY_MAX_NEIGHBOR_RESULTS, maxNeighborResults)
            ?.putInt(KEY_MAX_DATABASE_SIZE, maxDatabaseSize)
            ?.putInt(KEY_MAX_ALBUM_IMAGES, maxAlbumImages)
            ?.apply()
    }
}

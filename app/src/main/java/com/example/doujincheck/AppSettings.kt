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
    private const val KEY_THUMBNAIL_SIZE = "thumbnail_size"
    private const val KEY_SLIDING_WINDOW_PAGES = "sliding_window_pages"

    const val DEFAULT_SIMILARITY_DISTANCE_THRESHOLD = 0.22
    const val DEFAULT_MAX_NEIGHBOR_RESULTS = 5
    const val DEFAULT_MAX_DATABASE_SIZE = 10000
    const val DEFAULT_MAX_ALBUM_IMAGES = 10
    const val DEFAULT_THUMBNAIL_SIZE = 300
    const val DEFAULT_SLIDING_WINDOW_PAGES = 4
    const val MAX_DATABASE_SIZE_LIMIT = 100_000

    private var prefs: SharedPreferences? = null

    var similarityDistanceThreshold by mutableDoubleStateOf(DEFAULT_SIMILARITY_DISTANCE_THRESHOLD)
        private set

    var maxNeighborResults by mutableIntStateOf(DEFAULT_MAX_NEIGHBOR_RESULTS)
        private set

    var maxDatabaseSize by mutableIntStateOf(DEFAULT_MAX_DATABASE_SIZE)
        private set

    var maxAlbumImages by mutableIntStateOf(DEFAULT_MAX_ALBUM_IMAGES)
        private set

    var thumbnailSize by mutableIntStateOf(DEFAULT_THUMBNAIL_SIZE)
        private set

    var slidingWindowPages by mutableIntStateOf(DEFAULT_SLIDING_WINDOW_PAGES)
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
        thumbnailSize = sharedPrefs.getInt(KEY_THUMBNAIL_SIZE, DEFAULT_THUMBNAIL_SIZE)
        slidingWindowPages = sharedPrefs.getInt(KEY_SLIDING_WINDOW_PAGES, DEFAULT_SLIDING_WINDOW_PAGES)
    }

    fun update(
        similarityDistanceThreshold: Double,
        maxNeighborResults: Int,
        maxDatabaseSize: Int,
        maxAlbumImages: Int = DEFAULT_MAX_ALBUM_IMAGES,
        thumbnailSize: Int = DEFAULT_THUMBNAIL_SIZE,
        slidingWindowPages: Int = DEFAULT_SLIDING_WINDOW_PAGES
    ) {
        this.similarityDistanceThreshold = similarityDistanceThreshold
        this.maxNeighborResults = maxNeighborResults
        this.maxDatabaseSize = maxDatabaseSize
        this.maxAlbumImages = maxAlbumImages
        this.thumbnailSize = thumbnailSize
        this.slidingWindowPages = slidingWindowPages

        prefs?.edit()
            ?.putFloat(KEY_SIMILARITY_DISTANCE_THRESHOLD, similarityDistanceThreshold.toFloat())
            ?.putInt(KEY_MAX_NEIGHBOR_RESULTS, maxNeighborResults)
            ?.putInt(KEY_MAX_DATABASE_SIZE, maxDatabaseSize)
            ?.putInt(KEY_MAX_ALBUM_IMAGES, maxAlbumImages)
            ?.putInt(KEY_THUMBNAIL_SIZE, thumbnailSize)
            ?.putInt(KEY_SLIDING_WINDOW_PAGES, slidingWindowPages)
            ?.apply()
    }
}

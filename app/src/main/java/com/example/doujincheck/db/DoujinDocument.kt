package com.example.doujincheck.db

import io.objectbox.annotation.Convert
import io.objectbox.annotation.Entity
import io.objectbox.annotation.HnswIndex
import io.objectbox.annotation.Id
import io.objectbox.annotation.VectorDistanceType

/**
 * NoSQL Document Entity for Doujin records.
 * Supports fast native HNSW vector search on the image embedding vector.
 */
@Entity
data class DoujinDocument(
    @Id var id: Long = 0,
    var title: String = "",
    
    /**
     * Link/path to image file stored in gallery folder (context.filesDir/pictures/).
     */
    var imageLink: String = "",

    /**
     * Link/path to thumbnail file stored in thumbnail folder (context.filesDir/thumbnails/).
     */
    var thumbnailLink: String = "",

    /**
     * Native HNSW vector index for ultra-fast approximate nearest neighbor similarity search.
     */
    @HnswIndex(dimensions = 1024, distanceType = VectorDistanceType.COSINE)
    var vector: FloatArray? = null,
    
    /**
     * Multi-value list for Genre tags.
     */
    @Convert(converter = StringListConverter::class, dbType = String::class)
    var genre: List<String> = emptyList(),
    
    /**
     * Multi-value list for Artist names.
     */
    @Convert(converter = StringListConverter::class, dbType = String::class)
    var artist: List<String> = emptyList(),
    
    /**
     * Multi-value list for Parody / Series names.
     */
    @Convert(converter = StringListConverter::class, dbType = String::class)
    var parody: List<String> = emptyList()
) {
    /**
     * No-arg constructor required by ObjectBox for instantiating entities from storage
     * without triggering Kotlin non-null parameter checks on newly added fields.
     */
    constructor() : this(0, "", "", "", null, emptyList(), emptyList(), emptyList())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DoujinDocument) return false

        if (id != other.id) return false
        if (title != other.title) return false
        if (imageLink != other.imageLink) return false
        if (thumbnailLink != other.thumbnailLink) return false
        if (vector != null) {
            if (other.vector == null) return false
            if (!vector.contentEquals(other.vector)) return false
        } else if (other.vector != null) return false
        if (genre != other.genre) return false
        if (artist != other.artist) return false
        if (parody != other.parody) return false

        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + imageLink.hashCode()
        result = 31 * result + thumbnailLink.hashCode()
        result = 31 * result + (vector?.contentHashCode() ?: 0)
        result = 31 * result + genre.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + parody.hashCode()
        return result
    }
}

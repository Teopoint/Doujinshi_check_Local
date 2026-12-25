package com.example.doujincheck.db

import io.objectbox.converter.PropertyConverter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * ObjectBox property converter to store List<String> (for multi-value fields like genre, artist, parody)
 * as a JSON String in the database.
 */
class StringListConverter : PropertyConverter<List<String>?, String?> {

    override fun convertToEntityProperty(databaseValue: String?): List<String> {
        if (databaseValue.isNullOrBlank()) return emptyList()
        return try {
            Json.decodeFromString<List<String>>(databaseValue)
        } catch (_: Exception) {
            databaseValue.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    override fun convertToDatabaseValue(entityProperty: List<String>?): String? {
        if (entityProperty.isNullOrEmpty()) return "[]"
        return Json.encodeToString(entityProperty)
    }
}

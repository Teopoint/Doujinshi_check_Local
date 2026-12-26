package com.example.doujincheck.db

import io.objectbox.converter.PropertyConverter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.Normalizer

/**
 * ObjectBox property converter to store List<String> (for multi-value fields like genre, artist, parody)
 * as a UTF-8 JSON String in the database (supports Japanese, Chinese, and other Unicode text).
 */
class StringListConverter : PropertyConverter<List<String>?, String?> {

    override fun convertToEntityProperty(databaseValue: String?): List<String> {
        if (databaseValue.isNullOrBlank()) return emptyList()
        return try {
            Json.decodeFromString<List<String>>(databaseValue)
                .map { Normalizer.normalize(it, Normalizer.Form.NFC) }
        } catch (_: Exception) {
            databaseValue.split(',', '、', '，', '､')
                .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC) }
                .filter { it.isNotEmpty() }
        }
    }

    override fun convertToDatabaseValue(entityProperty: List<String>?): String? {
        if (entityProperty.isNullOrEmpty()) return "[]"
        val normalized = entityProperty.map { Normalizer.normalize(it, Normalizer.Form.NFC) }
        return Json.encodeToString(normalized)
    }
}

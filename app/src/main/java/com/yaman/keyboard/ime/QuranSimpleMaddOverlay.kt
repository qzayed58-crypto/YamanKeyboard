package com.yaman.keyboard.ime

import android.content.Context

/** Applies only verified maddah/omitted-long-letter insertions to the optional Simple text. */
internal object QuranSimpleMaddOverlay {
    private const val ASSET_NAME = "quran_simple_madd_overlay.tsv"
    private val allowedInsertedChars = setOf('\u0653', '\u0648', '\u064A')
    private val referencePattern = Regex("^[1-9][0-9]{0,2}:[1-9][0-9]{0,2}$")

    fun load(context: Context): Map<String, String> =
        context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
            parseLines(reader.readLines())
        }

    internal fun parseLines(lines: Iterable<String>): Map<String, String> = buildMap {
        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank() || line.startsWith("#")) continue
            val separator = line.indexOf('\t')
            require(separator > 0 && separator < line.lastIndex) { "Invalid Quran madd overlay row" }
            val reference = line.substring(0, separator)
            val edits = line.substring(separator + 1)
            require(referencePattern.matches(reference)) { "Invalid Quran reference in madd overlay" }
            validateEdits(edits)
            require(put(reference, edits) == null) { "Duplicate Quran reference in madd overlay: $reference" }
        }
    }

    fun apply(baseText: String, encodedEdits: String?): String {
        if (encodedEdits.isNullOrBlank()) return baseText
        val edits = validateEdits(encodedEdits)
        require(edits.all { it.offset in 0..baseText.length }) { "Quran madd overlay offset is out of bounds" }
        val result = StringBuilder(baseText)
        edits.sortedByDescending { it.offset }.forEach { edit ->
            result.insert(edit.offset, edit.text)
        }
        return result.toString()
    }

    private data class Insertion(val offset: Int, val text: String)

    private fun validateEdits(encodedEdits: String): List<Insertion> {
        val records = encodedEdits.split(';')
        val insertions = records.map { record ->
            val separator = record.indexOf('=')
            require(separator > 0 && separator < record.lastIndex) { "Invalid Quran madd overlay edit" }
            val offset = record.substring(0, separator).toIntOrNull()
                ?: error("Invalid Quran madd overlay offset")
            val text = record.substring(separator + 1).split('+').joinToString("") { codePointHex ->
                val codePoint = codePointHex.toIntOrNull(16)
                    ?: error("Invalid code point in Quran madd overlay")
                require(codePoint in 0x0000..0xFFFF) { "Non-BMP Quran overlay code point is unsupported" }
                codePoint.toChar().toString()
            }
            require(text.isNotEmpty() && text.all { it in allowedInsertedChars }) {
                "Unexpected inserted character in Quran madd overlay"
            }
            Insertion(offset, text)
        }
        require(insertions.map { it.offset }.distinct().size == insertions.size) {
            "Duplicate insertion offset in Quran madd overlay"
        }
        return insertions
    }
}

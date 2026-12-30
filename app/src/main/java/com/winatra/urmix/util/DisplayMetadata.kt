package com.winatra.urmix.util

object DisplayMetadata {
    private val OFFICIAL_REGEX = Regex(
        "\\s*[\\(\\[]\\s*official(\\s+(music\\s+video|video|audio|lyric\\s+video|visualizer))?\\s*[\\)\\]]",
        RegexOption.IGNORE_CASE
    )
    private val VEVO_REGEX = Regex("\\bVEVO\\b", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    @JvmStatic
    fun cleanTitle(value: String?): String {
        val raw = value.orEmpty()
        if (raw.isBlank()) return ""
        return raw
            .replace(OFFICIAL_REGEX, "")
            .replace(VEVO_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .trimEnd('-', ' ')
            .trim()
    }

    @JvmStatic
    fun artistName(value: String?): String {
        val raw = value.orEmpty().removeSuffix(" - Topic").trim()
        if (raw.isBlank()) return ""
        val withoutVevo = if (raw.endsWith("VEVO", ignoreCase = true) && raw.length > 4) {
            raw.dropLast(4).trim()
        } else {
            raw
        }
        return withoutVevo.ifBlank { raw }
    }
}

package com.autolyrics.lyrics

object MetadataCleaner {

    private val QUALITY_PATTERN = Regex(
        """\b(lossless|hi-?res|hires|flac|hi-?fi|hifi|dolby\s*atmos|spatial\s*audio|atmos|mqa)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BITRATE_PATTERN = Regex("""\b\d{2,3}\s*kbps\b""", RegexOption.IGNORE_CASE)
    private val BIT_DEPTH_PATTERN = Regex("""\b\d{2}-?bit\b""", RegexOption.IGNORE_CASE)
    private val SAMPLE_RATE_PATTERN = Regex("""\b\d{2,3}(\.\d)?\s*khz\b""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s{2,}""")

    fun cleanArtist(raw: String): String {
        val primary = raw.split(Regex("""\s*[•·|]\s*""")).first().trim()
        val noDash = primary.split(Regex("""\s+[-–—]\s+""")).first().trim()
        val cleaned = removeQualityTags(noDash)
        return cleaned.ifBlank { raw.split(Regex("""\s*[•·|]\s*""")).first().trim() }
    }

    fun cleanTitle(raw: String): String {
        var s = raw.trim()
        s = s.replace(
            Regex("""\s*[\(\[].*?\b(official|video|lyric|audio|visualizer|live|acoustic)\b.*?[\)\]]""", RegexOption.IGNORE_CASE),
            ""
        )
        s = removeQualityTags(s)
        return s.trim().ifBlank { raw.trim() }
    }

    fun cleanAlbum(raw: String): String {
        var s = raw.trim()
        s = removeQualityTags(s)
        s = s.replace(
            Regex("""\s*[\(\[].*?\b(deluxe|remaster|expanded|bonus|anniversary|edition|explicit)\b.*?[\)\]]""", RegexOption.IGNORE_CASE),
            ""
        )
        return s.trim().ifBlank { raw.trim() }
    }

    // --- Search variants: progressively simpler title/artist pairs ---

    private val BRACKET_NOISE = Regex(
        """\s*[(\[][^)\]]*\b(remaster(ed)?|feat|ft|featuring|with|from|version|versione|edit|mix|mono|stereo|deluxe|bonus|explicit|official|ufficiale|video|lyrics?|testo|audio|visuali[sz]er|live|acoustic|hd|hq|4k)\b[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val DASH_NOISE = Regex(
        """\s+[-–—]\s+[^-–—]*\b(remaster(ed)?|version|versione|edit|mix|mono|stereo|live|acoustic|bonus|soundtrack|from|official|lyrics?|audio|video)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_TAIL = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATOR = Regex(
        """\s*[,;/]\s*|\s+(?:&|x|feat\.?|ft\.?|featuring|with|vs\.?)\s+""",
        RegexOption.IGNORE_CASE
    )
    private val DASH = Regex("""\s+[-–—]\s+""")

    fun simplifyTitle(title: String): String {
        val s = title
            .replace(BRACKET_NOISE, "")
            .replace(DASH_NOISE, "")
            .replace(FEAT_TAIL, "")
            .replace(MULTI_SPACE, " ")
            .trim()
        return s.ifBlank { title }
    }

    fun firstArtist(artist: String): String {
        val s = artist
            .replace(Regex("""VEVO$"""), "")
            .split(ARTIST_SEPARATOR)
            .first()
            .trim()
        return s.ifBlank { artist }
    }

    /** Pairs of (title, artist) to look up, from the most to the least specific. */
    fun searchVariants(title: String, artist: String): List<Pair<String, String>> {
        val simple = simplifyTitle(title)
        val variants = linkedSetOf(
            title to artist,
            simple to artist,
            simple to firstArtist(artist)
        )
        // Video-style titles: "Artist - Song"
        val parts = simple.split(DASH, limit = 2)
        if (parts.size == 2 && parts.all { it.isNotBlank() }) {
            variants.add(parts[1].trim() to firstArtist(parts[0].trim()))
        }
        return variants.toList()
    }

    /** Lowercase, no accents or punctuation: used to compare titles. */
    fun normalize(s: String): String {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
    }

    private fun removeQualityTags(s: String): String {
        return s
            .replace(QUALITY_PATTERN, "")
            .replace(BITRATE_PATTERN, "")
            .replace(BIT_DEPTH_PATTERN, "")
            .replace(SAMPLE_RATE_PATTERN, "")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trimEnd('-', '–', '—', ',', ';', ':', '•', '·', '(', '[')
            .trimStart('-', '–', '—', ',', ';', ':', '•', '·', ')', ']')
            .trim()
    }
}

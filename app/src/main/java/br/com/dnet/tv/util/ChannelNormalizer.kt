package br.com.dnet.tv.util

import java.text.Normalizer

/**
 * Normaliza nomes de canais para agrupar rotas equivalentes:
 * "GLOBO RJ FHD", "Globo RJ 1080p Backup" e "TV GLOBO RJ"  ->  "globo rj".
 * A região (RJ, SP...) e o número (2, 3...) são mantidos: canais diferentes não se misturam.
 */
object ChannelNormalizer {
    private val ACCENTS = Regex("""\p{Mn}+""")
    private val BRACKETS = Regex("""[\[({][^\])}]*[\])}]""")
    private val QUALITY = Regex("""\b(?:2160|1080|720|576|480)\s?[pi]?\b|\bfull\s?hd\b|\bh\s?\.?\s?26[45]\b|\b\d{2}\s?fps\b""")
    private val SOURCE_TAG = Regex("""\b(?:opcao|op|sinal|rota|source|fonte|link)\s?\d+\b""")
    private val NON_ALNUM = Regex("""[^a-z0-9]+""")
    private val WORD_HD = Regex("""\bhd\b""")

    private val NOISE = setOf(
        "fhd", "uhd", "hd", "sd", "4k", "hevc", "avc", "backup", "bkp", "bak",
        "alt", "alternativo", "alternate", "br", "brasil", "hq", "lq", "full",
    )

    /** Casos conhecidos em que o mesmo canal é escrito de jeitos diferentes. */
    private val ALIASES = listOf("sport tv" to "sportv")

    private fun fold(raw: String): String =
        Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")

    fun normalize(raw: String): String {
        var s = fold(raw)
        s = BRACKETS.replace(s, " ")
        s = QUALITY.replace(s, " ")
        s = SOURCE_TAG.replace(s, " ")
        s = NON_ALNUM.replace(s, " ")
        val tokens = s.trim().split(' ').filter { it.isNotEmpty() && it !in NOISE }.toMutableList()
        while (tokens.firstOrNull() == "tv") tokens.removeAt(0)
        var out = tokens.joinToString(" ")
        for ((from, to) in ALIASES) out = out.replace(from, to)
        // nome só com símbolos/ruído: não perde o canal
        return out.ifEmpty { NON_ALNUM.replace(fold(raw), " ").trim() }
    }

    /** Nome para mostrar ao usuário: o original sem os rótulos de qualidade/backup. */
    fun displayName(raw: String): String {
        var s = BRACKETS.replace(raw, " ")
        s = Regex(QUALITY.pattern, RegexOption.IGNORE_CASE).replace(s, " ")
        s = s.split(Regex("""\s+""")).filter { it.isNotEmpty() && fold(it).filter(Char::isLetterOrDigit) !in NOISE }.joinToString(" ")
        return s.trim().ifEmpty { raw.trim() }
    }

    fun qualityRank(raw: String): Int {
        val s = raw.lowercase()
        return when {
            "4k" in s || "2160" in s || "uhd" in s -> 4
            "fhd" in s || "1080" in s || "full hd" in s || "fullhd" in s -> 3
            "sd" in s.split(' ', '-', '_', '|') || "480" in s || "576" in s -> 1
            WORD_HD.containsMatchIn(s) || "720" in s -> 2
            else -> 2
        }
    }

    /** True se um conjunto de palavras contém o outro (ex.: "globo" cabe em "globo rj"). */
    fun compatible(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return true
        val ta = a.split(' ').toSet()
        val tb = b.split(' ').toSet()
        return ta.containsAll(tb) || tb.containsAll(ta)
    }
}

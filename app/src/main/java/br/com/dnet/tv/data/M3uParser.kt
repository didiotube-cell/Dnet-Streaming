package br.com.dnet.tv.data

import br.com.dnet.tv.util.ChannelNormalizer

/** Lê listas M3U/M3U8 (#EXTINF com tvg-id, tvg-name, tvg-logo, group-title). */
object M3uParser {
    private val ATTR = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parse(text: String): List<StreamSource> {
        val out = ArrayList<StreamSource>()
        var attrs: Map<String, String> = emptyMap()
        var name = ""
        var extGroup = ""
        var pending = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    attrs = ATTR.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = ATTR.replace(line, "").substringAfterLast(',').trim()
                    pending = true
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> extGroup = line.substringAfter(':').trim()
                line.isEmpty() || line.startsWith("#") -> Unit
                pending -> {
                    val title = name.ifEmpty { attrs["tvg-name"].orEmpty() }
                    out += StreamSource(
                        id = "s${out.size}",
                        name = title,
                        url = line,
                        tvgId = attrs["tvg-id"].orEmpty(),
                        tvgName = attrs["tvg-name"].orEmpty(),
                        group = attrs["group-title"].orEmpty().ifEmpty { extGroup },
                        logo = attrs["tvg-logo"].orEmpty(),
                        quality = ChannelNormalizer.qualityRank(title),
                    )
                    pending = false
                    extGroup = ""
                }
            }
        }
        return out
    }
}

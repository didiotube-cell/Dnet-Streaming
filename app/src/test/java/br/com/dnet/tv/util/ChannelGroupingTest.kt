package br.com.dnet.tv.util

import br.com.dnet.tv.data.ChannelGroupBuilder
import br.com.dnet.tv.data.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ChannelGroupingTest {
    @Test fun variacoesDoMesmoCanalViramUmaChave() {
        val keys = listOf("GLOBO RJ FHD", "Globo RJ 1080p Backup", "TV GLOBO RJ", "[BR] Globo RJ H265")
            .map(ChannelNormalizer::normalize).toSet()
        assertEquals(setOf("globo rj"), keys)
    }

    @Test fun regioesDiferentesNaoSeMisturam() =
        assertNotEquals(ChannelNormalizer.normalize("Globo RJ FHD"), ChannelNormalizer.normalize("Globo SP FHD"))

    @Test fun sportvComEspacoOuSem() =
        assertEquals(ChannelNormalizer.normalize("Sport TV 2 HD"), ChannelNormalizer.normalize("SporTV 2 FHD"))

    @Test fun parserEBuilderFormamPoolDeFailover() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="GloboRJ.br" tvg-logo="http://l/g.png" group-title="Abertos",GLOBO RJ FHD
            http://a/1
            #EXTINF:-1 tvg-id="GloboRJ.br" group-title="Abertos",Globo RJ 1080p Backup
            http://b/2
            #EXTINF:-1 group-title="Abertos",TV GLOBO RJ
            http://c/3
            #EXTINF:-1 tvg-id="GloboRJ.br" group-title="Abertos",Globo SP FHD
            http://d/4
            #EXTINF:-1 group-title="Abertos",TV GLOBO RJ
            http://c/3
        """.trimIndent()
        val groups = ChannelGroupBuilder.build(M3uParser.parse(m3u))
        assertEquals(2, groups.size)                                   // Globo RJ e Globo SP
        assertEquals(listOf("http://a/1", "http://b/2", "http://c/3"), groups[0].candidates.map { it.url })
        assertEquals("globo rj", groups[0].key)
    }
}

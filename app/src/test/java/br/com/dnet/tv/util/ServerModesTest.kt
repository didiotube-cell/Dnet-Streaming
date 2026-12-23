package br.com.dnet.tv.util

import br.com.dnet.tv.data.ServerMode
import br.com.dnet.tv.data.ServerModes
import br.com.dnet.tv.data.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerModesTest {
    private fun src(url: String, name: String = "Canal A HD") = StreamSource(url, name, url)

    private val lists = mapOf(
        ServerMode.IPTV to listOf(src("http://i/1"), src("http://i/2")),
        ServerMode.P2P to listOf(src("http://p/1", "CANAL A FHD")),
    )

    @Test fun juntaOsDoisServidoresIntercalados() {
        val g = ServerModes.build(lists, ServerMode.IPTV).single()
        assertEquals(listOf("http://i/1", "http://p/1", "http://i/2"), g.candidates.map { it.url })
        assertEquals(3, g.candidates.map { it.id }.distinct().size)
    }

    @Test fun modoEscolhidoVemPrimeiro() =
        assertEquals("P2P", ServerModes.build(lists, ServerMode.P2P).single().candidates.first().server)

    @Test fun umaListaSoContinuaFuncionando() =
        assertEquals(2, ServerModes.build(mapOf(ServerMode.IPTV to lists.getValue(ServerMode.IPTV)), ServerMode.P2P)
            .single().candidates.size)

    @Test fun trocaDeServidor() {
        val c = ServerModes.build(lists, ServerMode.IPTV).single().candidates
        assertEquals(1, ServerModes.nextOnOtherServer(c, 0))
        assertEquals(-1, ServerModes.nextOnOtherServer(c.filter { it.server == "IPTV" }, 0))
    }
}

package br.com.dnet.tv.ui.catalog

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import br.com.dnet.tv.data.ChannelGroup
import br.com.dnet.tv.data.ChannelGroupBuilder
import br.com.dnet.tv.data.M3uParser
import br.com.dnet.tv.data.ServerMode
import br.com.dnet.tv.data.ServerModes
import br.com.dnet.tv.data.StreamSource
import br.com.dnet.tv.player.PlayerActivity
import br.com.dnet.tv.util.ImageModule
import okhttp3.Request

/**
 * Lista de canais (navegável por D-pad) com os dois modos de servidor: IPTV e P2P.
 * Sem nenhum link configurado, mostra a lista de demonstração (DEMO_M3U).
 */
class DemoCatalogActivity : Activity() {
    private val sp by lazy { getSharedPreferences("servers", Context.MODE_PRIVATE) }
    private lateinit var list: ListView
    private lateinit var modeButton: Button
    private var groups: List<ChannelGroup> = emptyList()
    private var lists: Map<ServerMode, List<StreamSource>> = emptyMap()
    private var loadId = 0

    private var mode: ServerMode
        get() = if (sp.getString("mode", null) == ServerMode.P2P.name) ServerMode.P2P else ServerMode.IPTV
        set(v) = sp.edit().putString("mode", v.name).apply()

    private fun url(m: ServerMode) = sp.getString("url.${m.name}", "").orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        modeButton = Button(this).apply {
            setOnClickListener { mode = mode.other(); render() }
        }
        val setup = Button(this).apply {
            text = "Configurar listas"
            setOnClickListener { showSetup() }
        }
        val reload = Button(this).apply {
            text = "Atualizar"
            setOnClickListener { load() }
        }
        val bar = LinearLayout(this).apply { addView(modeButton); addView(setup); addView(reload) }
        list = ListView(this).apply {
            setOnItemClickListener { _, _, i, _ -> open(groups[i]) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(list)
        })
        load()
    }

    private fun open(g: ChannelGroup) {
        // Com listas configuradas, começa sempre no servidor escolhido (rota 0).
        if (lists.isEmpty()) PlayerActivity.start(this, "demo", g)
        else PlayerActivity.start(this, "servers", g, startIndex = 0)
    }

    private fun load() {
        val id = ++loadId
        val urls = ServerMode.values().associateWith { url(it) }.filterValues { it.isNotBlank() }
        lists = emptyMap()
        groups = emptyList()
        render()
        if (urls.isEmpty()) return
        modeButton.text = "Carregando…"
        modeButton.isEnabled = false
        Thread {
            val loaded = HashMap<ServerMode, List<StreamSource>>()
            val failed = ArrayList<String>()
            for ((m, u) in urls) {
                val sources = runCatching { download(u) }.getOrNull()
                if (sources.isNullOrEmpty()) failed += m.label else loaded[m] = sources
            }
            runOnUiThread {
                if (id != loadId || isDestroyed) return@runOnUiThread
                modeButton.isEnabled = true
                lists = loaded
                render()
                if (failed.isNotEmpty()) {
                    Toast.makeText(this, "Não carregou a lista: ${failed.joinToString()}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun download(u: String): List<StreamSource> =
        ImageModule.listClient.newCall(Request.Builder().url(u).build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            M3uParser.parse(r.body!!.string())
        }

    private fun render() {
        modeButton.text = "Modo: ${mode.label}"
        val configured = ServerMode.values().any { url(it).isNotBlank() }
        groups = when {
            lists.isNotEmpty() -> ServerModes.build(lists, mode)
            configured -> emptyList()
            else -> ChannelGroupBuilder.build(M3uParser.parse(DEMO_M3U))
        }
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, groups.map { g ->
            val servers = g.candidates.map { it.server }.filter { it.isNotEmpty() }.distinct()
            val tag = if (servers.isEmpty()) "" else " · ${servers.joinToString(" + ")}"
            "${g.displayName}   (${g.candidates.size} rotas$tag)"
        })
    }

    private fun showSetup() {
        val fields = ServerMode.values().associateWith { m ->
            EditText(this).apply {
                hint = "Link M3U do modo ${m.label}"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setSingleLine()
                setText(url(m))
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fields.values.forEach { addView(it) }
        }
        AlertDialog.Builder(this).setTitle("Listas dos servidores").setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                val e = sp.edit()
                fields.forEach { (m, f) -> e.putString("url.${m.name}", f.text.toString().trim()) }
                e.apply()
                load()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private companion object {
        const val DEMO_M3U = """#EXTM3U
#EXTINF:-1 tvg-id="GloboRJ.br" group-title="Abertos",GLOBO RJ FHD
http://SEU-SERVIDOR/canal1.m3u8
#EXTINF:-1 tvg-id="GloboRJ.br" group-title="Abertos",Globo RJ 1080p Backup
http://SEU-SERVIDOR/canal1-backup.m3u8
#EXTINF:-1 group-title="Abertos",TV GLOBO RJ
http://OUTRO-SERVIDOR/globo-rj.ts
"""
    }
}

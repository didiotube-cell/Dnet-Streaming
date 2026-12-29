package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import java.io.File

/**
 * Mantém a lista aberta igual à do painel, sem precisar fechar o app:
 *  - mudou servidor/usuário/senha/link no painel: baixa a lista nova e recarrega a tela;
 *  - passaram 24 h: baixa a lista de novo (só troca quando o usuário está na tela de canais, para não cortar filme).
 * Se o download falhar, a lista atual continua funcionando e tenta de novo depois.
 */
object ListSync {
    private const val ID = "lic"
    private const val RETRY_MS = 5L * 60 * 1000

    private class Ready(val info: ListInfo, val catalog: Catalog, val changed: Boolean)

    // usados só na thread principal
    private var loading = false
    private var ready: Ready? = null
    private var wanted = ""
    private var failedSig = ""
    private var failedAt = 0L

    fun listFor(e: License.Entry): ListInfo {
        val type = if (e.servidor.isEmpty() && e.url.isNotEmpty()) "m3u" else "xtream"
        return ListInfo(ID, e.cliente, type, e.servidor, e.usuario, e.senha, e.url)
    }

    /** Nome da lista para mostrar na tela: o digitado no painel ou, sem ele, o endereço do servidor (sem usuário e senha). */
    fun listName(e: License.Entry): String {
        if (e.lista.isNotEmpty()) return e.lista
        val address = e.servidor.ifEmpty { e.url }.trim()
        val host = address.substringAfter("://").substringBefore('/').substringBefore('?').substringAfter('@')
        return host.substringBefore(':').ifEmpty { "Lista local" }
    }

    private fun sig(i: ListInfo): String = listOf(i.type, i.server, i.user, i.pass, i.url).joinToString("\n")

    private fun prefs(c: Context) = c.getSharedPreferences("dnet_sync", Context.MODE_PRIVATE)

    /** Baixa e monta a lista (rede; fora da thread da tela). O segundo valor diz se veio mesmo do servidor (e não da cópia salva). */
    fun download(c: Context, info: ListInfo): Pair<Catalog?, Boolean> {
        val old = prefs(c).getString("sig", "") ?: ""
        if (info.id == ID && old.isNotEmpty() && old != sig(info)) {
            // lista trocada: apaga a cópia da anterior para as duas nunca se misturarem
            c.filesDir.listFiles()?.filter { it.name.startsWith("cache_${ID}_") }?.forEach { it.delete() }
            File(c.cacheDir, "epg").deleteRecursively()
        }
        val start = System.currentTimeMillis()
        val cat = Loader.build(c, info, false)
        val fresh = Loader.cacheAgeMs(c, info) <= System.currentTimeMillis() - start + 2000
        if (cat != null && cat.live.isNotEmpty()) {
            prefs(c).edit().putString("sig", sig(info)).apply()
            if (fresh) Store.markAutoRefresh(c, info.id)
        }
        return Pair(cat, fresh)
    }

    /** Chamado depois de cada conferência OK com o painel (thread principal). */
    fun onChecked(act: Activity, e: License.Entry) {
        (act as? ChannelsActivity)?.paintAccount()
        val current = Session.info ?: return
        if (Session.catalog == null || !e.hasSource()) return
        val info = listFor(e)
        val s = sig(info)
        wanted = s
        val changed = s != sig(current)
        if (!changed) current.name = info.name
        applyReady(act)
        if (loading || ready != null) return
        val app = act.applicationContext
        val due = Store.autoRefreshDue(app, ID)
        if (!changed && !due) return
        if (s == failedSig && SystemClock.elapsedRealtime() - failedAt < RETRY_MS) return
        loading = true
        if (changed) Toast.makeText(app, "Carregando a nova lista…", Toast.LENGTH_LONG).show()
        Thread {
            val result = try { download(app, info) } catch (x: Throwable) { Pair<Catalog?, Boolean>(null, false) }
            Net.ui.post {
                loading = false
                val cat = result.first
                // na atualização de 24 h, a cópia antiga não conta como atualizada
                if (cat == null || cat.live.isEmpty() || (!changed && !result.second)) {
                    failedSig = s
                    failedAt = SystemClock.elapsedRealtime()
                } else {
                    failedSig = ""
                    ready = Ready(info, cat, changed)
                    LicenseGuard.current()?.let { applyReady(it) }
                }
            }
        }.start()
    }

    /** Troca a lista na tela, se já houver uma pronta. */
    fun applyReady(act: Activity) {
        val r = ready ?: return
        if (act.isFinishing || LicenseGuard.blocked != null) return
        if (sig(r.info) != wanted) { ready = null; return }   // o painel mudou de novo durante o download
        if (!r.changed && act !is ChannelsActivity) return
        ready = null
        Session.info = r.info
        Session.catalog = r.catalog
        Session.queue = emptyList()
        Toast.makeText(act.applicationContext, "Lista atualizada", Toast.LENGTH_SHORT).show()
        // recria a tela de canais (e fecha o que estiver por cima dela)
        if (act is ChannelsActivity) act.recreate()
        else act.startActivity(Intent(act, ChannelsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(RELOAD_EXTRA, true))
    }

    /** O app acabou de abrir e carregar a lista: descarta pendências antigas. */
    fun reset() {
        ready = null
        failedSig = ""
    }
}

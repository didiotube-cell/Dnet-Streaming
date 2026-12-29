package br.com.streamhub

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Rotas do canal (HLS e .ts), memória de qual funciona em cada servidor e registro das travadas. */
object LiveNet {
    private fun host(url: String) = try { java.net.URI(url).host ?: "?" } catch (e: Exception) { "?" }
    fun format(url: String) = if (url.substringBefore('?').endsWith(".m3u8")) "hls" else "ts"
    private fun prefs(c: Context) = c.getSharedPreferences("rotas", Context.MODE_PRIVATE)

    /** Anti-travas ligado prefere HLS (estável); desligado prefere .ts (abre rápido). O histórico pode inverter. */
    fun routes(c: Context, url: String): List<String> {
        if (!url.contains("/live/") || !url.endsWith(".m3u8")) return listOf(url)
        val ts = url.removeSuffix(".m3u8") + ".ts"
        val list = if (Store.antiFreeze(c)) listOf(url, ts) else listOf(ts, url)
        val h = host(url)
        val bad = list.map { prefs(c).getInt("$h:${format(it)}", 0) }
        return if (bad[0] > bad[1] + 2) list.reversed() else list
    }

    fun failed(c: Context, url: String) {
        val k = host(url) + ":" + format(url)
        prefs(c).edit().putInt(k, minOf(prefs(c).getInt(k, 0) + 1, 10)).apply()
    }

    fun worked(c: Context, url: String) {
        prefs(c).edit().remove(host(url) + ":" + format(url)).apply()
    }

    /** Grava em files/travadas.csv. Nunca grava o link inteiro (tem usuário e senha). */
    fun log(c: Context, screen: String, channel: String, label: String, url: String, buffered: Long, event: String, ms: Long) {
        val line = listOf(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()), screen,
            channel.replace(';', ','), label, host(url), format(url), buffered, event, ms).joinToString(";")
        Log.i("Travadas", line)
        val f = File(c.applicationContext.filesDir, "travadas.csv")
        Net.bg.execute {
            try {
                if (f.length() > 200_000) f.renameTo(File(f.path + ".old"))
                f.appendText(line + "\n")
            } catch (e: Exception) { }
        }
    }
}

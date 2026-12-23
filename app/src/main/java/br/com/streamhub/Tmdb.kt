package br.com.streamhub

import android.content.Context

/** Versão reduzida: sem consulta ao TMDB (usa só as capas que vêm na lista). */
object Tmdb {
    class Art(val logo: String = "")
    class Basic(val poster: String = "", val backdrop: String = "")
    class Info(val cert: String = "", val genres: String = "")

    fun peekArt(c: Context, title: String, kind: Int): Art? = null
    fun art(c: Context, title: String, kind: Int, cb: (Art) -> Unit) {}
    fun peekInfo(c: Context, title: String, kind: Int): Info? = null
    fun info(c: Context, title: String, kind: Int, prio: Int, cb: (Info) -> Unit) {}
    fun basic(c: Context, title: String, kind: Int, prio: Int, cb: (Basic) -> Unit) {}
    fun stills(c: Context, name: String, season: Int, cb: (Map<Int, String>) -> Unit) {}
}

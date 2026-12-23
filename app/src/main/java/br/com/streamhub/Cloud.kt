package br.com.streamhub

import android.content.Context

/**
 * Versão reduzida: a conta na nuvem (Firebase) fica desligada porque as chaves não vieram neste projeto.
 * Com configured = false a licença é conferida só pelo Gist (clientes.json).
 */
object Cloud {
    const val FIREBASE_API_KEY = ""
    const val FIREBASE_PROJECT_ID = ""
    val configured: Boolean get() = FIREBASE_API_KEY.isNotEmpty() && FIREBASE_PROJECT_ID.isNotEmpty()
    fun changed(c: Context) {}
    fun flush(c: Context) {}
}

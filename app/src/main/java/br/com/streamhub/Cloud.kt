package br.com.streamhub

import android.content.Context

/**
 * Ligação com o Painel Dnet TV (Firestore, projeto dnet-tv--acesso).
 * A licença é conferida primeiro no painel; se o ID não estiver lá, no Gist (clientes.json).
 * A conta na nuvem (changed/flush) continua desligada nesta versão.
 */
object Cloud {
    const val FIREBASE_API_KEY = "AIzaSyBCD_czSyn_Ga-xFzk2eZOHZQJZilqDZ-I"
    const val FIREBASE_PROJECT_ID = "dnet-tv--acesso"
    val configured: Boolean get() = FIREBASE_API_KEY.isNotEmpty() && FIREBASE_PROJECT_ID.isNotEmpty()
    fun changed(c: Context, light: Boolean = false) {}
    fun flush(c: Context) {}
}

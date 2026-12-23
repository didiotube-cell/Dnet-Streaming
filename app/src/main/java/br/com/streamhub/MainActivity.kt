package br.com.streamhub

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Entrada do app: confere a licença, carrega a lista do cliente e abre os canais. */
class MainActivity : Activity() {
    private lateinit var message: TextView
    private lateinit var retry: Button
    private var loading = false
    private var opened = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        message = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
        }
        retry = Button(this).apply {
            text = "Tentar novamente"
            setOnClickListener { load() }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0A1330.toInt())
            setPadding(40, 40, 40, 40)
            addView(message)
            addView(retry, LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP))
        })
        load()
    }

    /** Chamado quando a licença cai e o app volta para cá. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened = false
        load()
    }

    override fun onResume() {
        super.onResume()
        if (opened) finish()   // voltou da tela de canais: sai do app
    }

    private fun show(text: String, canRetry: Boolean) {
        message.text = text
        retry.visibility = if (canRetry) android.view.View.VISIBLE else android.view.View.GONE
        if (canRetry) retry.requestFocus()
    }

    private fun load() {
        if (loading) return
        loading = true
        show("Carregando…", false)
        val app = applicationContext
        val id = License.deviceId(app)
        Net.bg.execute {
            var error = ""
            var info: ListInfo? = null
            var catalog: Catalog? = null
            try {
                val r = License.check(app)
                if (r.status != License.Status.OK) {
                    error = when (r.status) {
                        License.Status.NOT_FOUND -> "Aparelho não ativado."
                        License.Status.EXPIRED -> "Acesso vencido."
                        License.Status.BLOCKED -> "Acesso bloqueado."
                        else -> "Sem conexão para conferir o acesso."
                    }
                } else {
                    LicenseGuard.blocked = null
                    val e = r.entry
                    info = if (e != null && e.hasSource()) {
                        val type = if (e.servidor.isEmpty() && e.url.isNotEmpty()) "m3u" else "xtream"
                        ListInfo("lic", e.cliente, type, e.servidor, e.usuario, e.senha, e.url)
                    } else Store.lists(app).firstOrNull()
                    val i = info
                    if (i == null) error = "Nenhuma lista cadastrada para este aparelho."
                    else {
                        catalog = Loader.build(app, i, false)
                        if (catalog == null || catalog.live.isEmpty()) error = "A lista não trouxe canais."
                    }
                }
            } catch (e: Exception) {
                error = "Não foi possível carregar a lista."
            }
            Net.ui.post {
                loading = false
                if (isFinishing) return@post
                if (error.isNotEmpty()) {
                    show("$error\n\nID do aparelho: $id\nContato: $LIC_CONTATO", true)
                } else {
                    Session.info = info
                    Session.catalog = catalog
                    Store.setActive(app, info!!.id)
                    opened = true
                    startActivity(Intent(this, ChannelsActivity::class.java))
                }
            }
        }
    }
}

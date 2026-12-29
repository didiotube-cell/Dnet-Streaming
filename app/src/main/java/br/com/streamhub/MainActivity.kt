package br.com.streamhub

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Entrada do app: confere a licença, carrega a lista do cliente e abre os canais. */
class MainActivity : Activity() {
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var idBox: View
    private lateinit var contact: View
    private lateinit var retry: TextView
    private lateinit var network: TextView
    private var loading = false
    private var opened = false
    private var failed = false

    /** Na tela de erro/bloqueio, confere sozinho a cada 30 s: ativou ou corrigiu no painel, o app entra. */
    private val autoRetry = Runnable { load(true) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        buildScreen()
        load()
    }

    /** Tela inicial: a foto de fundo (1344x756) com o cartão real por cima do cartão desenhado nela. */
    private fun buildScreen() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val s = maxOf(w / 1344f, h / 756f)          // mesma escala do centerCrop da foto
        val dx = (w - 1344f * s) / 2f
        val dy = (h - 756f * s) / 2f
        fun px(v: Float) = (v * s).toInt()

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.bg_inicio)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        fun shape(fill: Int, r: Float, stroke: Int = 0) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = r * s
            if (stroke != 0) setStroke(px(1.5f).coerceAtLeast(1), stroke)
        }
        fun focusable(normal: GradientDrawable, focused: GradientDrawable) = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
        fun txt(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s)
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        fun row(top: Float, wd: Float? = null, ht: Float? = null) = LinearLayout.LayoutParams(
            if (wd == null) Ui.WRAP else px(wd), if (ht == null) Ui.WRAP else px(ht)
        ).apply { topMargin = px(top) }

        val gray = 0xFFB4BCC8.toInt()
        val gold = 0xFFF0A92E.toInt()
        val id = License.deviceId(applicationContext)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = shape(0xFF1C222E.toInt(), 22f, 0x40FFFFFF)
        }
        title = txt("", 28f, Color.WHITE, true)
        card.addView(title, row(0f))
        message = txt("", 17f, gray)
        message.setPadding(px(20f), 0, px(20f), 0)
        card.addView(message, row(6f))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            background = focusable(shape(0x14FFFFFF, 14f, 0x33FFFFFF), shape(0x26FFFFFF, 14f, Color.WHITE))
            setOnClickListener {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("ID", id))
                Toast.makeText(this@MainActivity, "ID copiado", Toast.LENGTH_SHORT).show()
            }
        }
        box.addView(txt("ID DO APARELHO", 16f, gray))
        box.addView(txt(id, 32f, Color.WHITE, true))
        idBox = box
        card.addView(box, row(20f, 500f, 96f))

        val ct = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        ct.addView(txt("Para ativar ou renovar seu acesso, entre em contato:", 16f, gray))
        ct.addView(txt("WhatsApp: $LIC_CONTATO", 20f, gold, true).apply {
            background = shape(0x14FFFFFF, 10f, 0x33FFFFFF)
            setPadding(px(22f), px(10f), px(22f), px(10f))
        }, row(10f))
        contact = ct
        card.addView(ct, row(22f))

        retry = txt("TENTAR NOVAMENTE  ↻", 18f, Color.WHITE, true).apply {
            isFocusable = true
            isClickable = true
            background = focusable(shape(0xFFC98A1E.toInt(), 30f), shape(0xFFF0A92E.toInt(), 30f, Color.WHITE))
            setOnClickListener { load() }
        }
        card.addView(retry, row(22f, 270f, 52f))

        network = txt("Verificar conexão", 16f, gray).apply {
            isFocusable = true
            isClickable = true
            setPadding(px(18f), px(6f), px(18f), px(6f))
            background = focusable(shape(0, 16f), shape(0x26FFFFFF, 16f, Color.WHITE))
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
        card.addView(network, row(10f))

        root.addView(card, FrameLayout.LayoutParams(px(576f), px(474f)).apply {
            leftMargin = (dx + 384f * s).toInt()
            topMargin = (dy + 199f * s).toInt()
        })
        root.addView(txt("Dnet TV  •  Suporte disponível  •  ID: $id", 14f, gray),
            FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = (dy + 686f * s).toInt() })
        setContentView(root)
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
        else if (failed) load(true)
    }

    override fun onPause() {
        super.onPause()
        Net.ui.removeCallbacks(autoRetry)
    }

    /** [titulo] vazio de erro = carregando (só o cartão com o ID e o aviso). */
    private fun show(titulo: String, texto: String, erro: Boolean) {
        title.text = titulo
        message.text = texto
        val v = if (erro) View.VISIBLE else View.INVISIBLE
        contact.visibility = v
        retry.visibility = v
        network.visibility = v
        idBox.isFocusable = erro
        if (erro) retry.requestFocus()
    }

    private fun load(silent: Boolean = false) {
        if (loading) return
        loading = true
        Net.ui.removeCallbacks(autoRetry)
        if (!silent) show("Carregando…", "Conferindo seu acesso.", false)
        val app = applicationContext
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
                    info = if (e != null && e.hasSource()) ListSync.listFor(e) else Store.lists(app).firstOrNull()
                    val i = info
                    if (i == null) error = "Nenhuma lista cadastrada para este aparelho."
                    else {
                        catalog = ListSync.download(app, i).first
                        if (catalog == null || catalog.live.isEmpty()) error = "A lista não trouxe canais."
                    }
                }
            } catch (e: Exception) {
                error = "Não foi possível carregar a lista."
            }
            Net.ui.post {
                loading = false
                if (isFinishing) return@post
                failed = error.isNotEmpty()
                if (failed) {
                    Net.ui.postDelayed(autoRetry, 30_000L)
                    val detalhe = if (error.startsWith("Acesso") || error.startsWith("Aparelho"))
                        "Sua assinatura ou período de teste expirou ou não está ativo."
                    else "Confira sua internet e tente novamente."
                    if (!silent || title.text.toString() != "⚠ $error") show("⚠ $error", detalhe, true)
                } else {
                    ListSync.reset()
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

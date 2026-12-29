package br.com.streamhub

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load

/** Abas Filmes e Séries: categorias à esquerda, capas à direita; série abre temporadas e episódios. */
class VodActivity : Activity() {

    companion object {
        private const val COLS = 6
        fun start(c: Context, kind: Int) {
            c.startActivity(Intent(c, VodActivity::class.java).putExtra("kind", kind))
        }
    }

    private var kind = K_MOVIE
    private var groups: List<Pair<String, List<Item>>> = emptyList()
    private var catIdx = 0
    private var shown: List<Item> = emptyList()
    private var query = ""

    // série aberta (null = navegando nas capas)
    private var serie: Item? = null
    private var data: SeriesData? = null
    private var seasons: List<Int> = emptyList()
    private var seasonIdx = 0
    private var request = 0   // descarta resposta atrasada de uma série já fechada

    private lateinit var tabFilmes: TextView
    private lateinit var tabSeries: TextView
    private lateinit var heading: TextView
    private lateinit var search: EditText
    private lateinit var leftRv: RecyclerView
    private lateinit var mainRv: RecyclerView
    private lateinit var empty: TextView

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Session.catalog == null || Session.info == null) { finish(); return }
        kind = intent.getIntExtra("kind", K_MOVIE)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF0A1330.toInt(), 0xFF150F38.toInt(), 0xFF070A16.toInt()))
        root.setPadding(dp(20f), dp(12f), dp(20f), dp(12f))

        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo_nav)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_START
        }, LinearLayout.LayoutParams(Ui.WRAP, dp(40f)).apply { rightMargin = dp(20f) })
        top.addView(Ui.navTab(this, "Canais") { finish() })
        tabFilmes = Ui.navTab(this, "Filmes") { switchKind(K_MOVIE) }
        tabSeries = Ui.navTab(this, "Séries") { switchKind(K_SERIES) }
        top.addView(tabFilmes)
        top.addView(tabSeries)
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        search = Ui.edit(this, "Buscar")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = normTitle(s.toString())
                if (serie == null) showItems()
            }
        })
        top.addView(search, LinearLayout.LayoutParams(dp(220f), Ui.WRAP))
        root.addView(top)

        heading = Ui.text(this, "", 16f, true, Color.WHITE)
        heading.maxLines = 2
        heading.ellipsize = TextUtils.TruncateAt.END
        heading.setPadding(0, dp(8f), 0, dp(8f))
        root.addView(heading)

        val body = LinearLayout(this)
        leftRv = RecyclerView(this)
        leftRv.layoutManager = LinearLayoutManager(this)
        leftRv.itemAnimator = null
        body.addView(leftRv, LinearLayout.LayoutParams(dp(180f), Ui.MATCH))
        val area = FrameLayout(this)
        mainRv = RecyclerView(this)
        mainRv.itemAnimator = null
        mainRv.setItemViewCacheSize(COLS * 2)
        area.addView(mainRv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        empty = Ui.text(this, "", 14f, false, 0xFF9AA0AE.toInt())
        empty.gravity = Gravity.CENTER
        area.addView(empty, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        body.addView(area, LinearLayout.LayoutParams(0, Ui.MATCH, 1f).apply { leftMargin = dp(14f) })
        root.addView(body, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        setContentView(root)
        switchKind(kind)
        (if (kind == K_MOVIE) tabFilmes else tabSeries).requestFocus()
    }

    private fun switchKind(k: Int) {
        kind = k
        serie = null
        request++
        tabFilmes.setTextColor(if (k == K_MOVIE) 0xFFFFD60A.toInt() else Color.WHITE)
        tabSeries.setTextColor(if (k == K_SERIES) 0xFFFFD60A.toInt() else Color.WHITE)
        buildGroups()
        catIdx = 0
        showCategories()
    }

    private fun buildGroups() {
        val cat = Session.catalog ?: return
        val out = ArrayList<Pair<String, List<Item>>>()
        // continuar assistindo: uma entrada por filme e uma por série
        val cont = Store.history(this).filter { it.kind == kind }
            .mapNotNull { cat.byKey[if (kind == K_SERIES && it.series.isNotEmpty()) it.series else it.key] }
            .distinctBy { it.key }
        if (cont.isNotEmpty()) out.add(Pair("Continuar assistindo", cont))
        out.add(Pair("Todos", cat.all(kind)))
        for ((name, list) in cat.groups(kind)) out.add(Pair(name, list))
        groups = out
    }

    private fun showCategories() {
        search.visibility = View.VISIBLE
        leftRv.adapter = Rows(groups.size, { groups[it].first }, { it == catIdx }) { i ->
            val old = catIdx
            catIdx = i
            leftRv.adapter?.notifyItemChanged(old)
            leftRv.adapter?.notifyItemChanged(i)
            showItems()
        }
        showItems()
    }

    private fun showItems() {
        val g = groups.getOrNull(catIdx) ?: return
        val source = if (query.isEmpty()) g.second else (Session.catalog?.all(kind) ?: emptyList())
        shown = if (query.isEmpty()) source else source.filter { normTitle(it.title).contains(query) }
        heading.text = if (query.isEmpty()) g.first + "  •  " + shown.size else "Resultados  •  " + shown.size
        mainRv.layoutManager = GridLayoutManager(this, COLS)
        mainRv.adapter = Posters()
        empty.text = if (shown.isEmpty()) "Nada encontrado." else ""
    }

    private fun open(x: Item) {
        // item com link direto (filme, ou episódio de lista M3U): toca na hora
        if (x.direct) {
            Session.queue = emptyList()
            Session.queueTitle = ""
            Session.queueKey = ""
            PlayerActivity.start(this, x.key, x.title, x.poster, x.url, x.kind)
        } else openSeries(x)
    }

    private fun openSeries(x: Item) {
        val info = Session.info ?: return
        val mine = ++request
        serie = x
        data = null
        search.visibility = View.GONE
        heading.text = x.title
        leftRv.adapter = null
        mainRv.adapter = null
        empty.text = "Carregando episódios…"
        Net.bg.execute {
            val sd = try { Loader.seriesCache[x.key] ?: Loader.seriesInfo(info, x) } catch (e: Exception) { null }
            Net.ui.post {
                if (mine != request || isFinishing) return@post
                if (sd == null || sd.seasons.isEmpty()) {
                    empty.text = "Não foi possível carregar os episódios. Volte e tente de novo."
                    mainRv.requestFocus()
                    return@post
                }
                data = sd
                seasons = sd.seasons.keys.toList()
                // abre na temporada do último episódio assistido
                val last = Store.history(this).firstOrNull { it.series == x.key }?.key
                seasonIdx = seasons.indexOfFirst { s -> sd.seasons[s]?.any { it.key == last } == true }.coerceAtLeast(0)
                if (sd.plot.isNotEmpty()) heading.text = x.title + "\n" + sd.plot
                leftRv.adapter = Rows(seasons.size, { "Temporada " + seasons[it] }, { it == seasonIdx }) { i ->
                    val old = seasonIdx
                    seasonIdx = i
                    leftRv.adapter?.notifyItemChanged(old)
                    leftRv.adapter?.notifyItemChanged(i)
                    showEpisodes(false)
                }
                showEpisodes(true)
            }
        }
    }

    private fun showEpisodes(focus: Boolean) {
        val x = serie ?: return
        val sd = data ?: return
        val eps = sd.seasons[seasons.getOrNull(seasonIdx)] ?: return
        val last = Store.history(this).firstOrNull { it.series == x.key }?.key
        empty.text = ""
        mainRv.layoutManager = LinearLayoutManager(this)
        mainRv.adapter = Rows(eps.size, { i ->
            val e = eps[i]
            val mark = if (Store.isWatched(this, e.key)) "✓  " else if (e.key == last) "▶  " else ""
            mark + e.num + ". " + e.title
        }, { false }) { i -> play(x, sd, eps[i]) }
        if (focus) {
            val at = eps.indexOfFirst { it.key == last }.coerceAtLeast(0)
            mainRv.scrollToPosition(at)
            mainRv.post { mainRv.findViewHolderForAdapterPosition(at)?.itemView?.requestFocus() }
        }
    }

    private fun play(x: Item, sd: SeriesData, e: Episode) {
        Session.queue = sd.seasons.values.flatten()
        Session.queueTitle = x.title
        Session.queuePoster = x.poster
        Session.queueKey = x.key
        PlayerActivity.start(this, e.key, x.title + " – T" + e.season + " E" + e.num, x.poster, e.url, K_SERIES)
    }

    override fun onResume() {
        super.onResume()
        LicenseGuard.start(this) { LicenseGuard.kick(this) }
        // voltou do player: atualiza marcas de assistido
        if (serie != null && data != null) showEpisodes(true)
    }

    override fun onPause() {
        super.onPause()
        LicenseGuard.stop(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (serie != null) {
            serie = null
            data = null
            request++
            showCategories()
            (mainRv).post { mainRv.requestFocus() }
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    /** Lista de texto: categorias, temporadas e episódios. */
    private inner class Rows(
        val size: Int, val textOf: (Int) -> String, val selected: (Int) -> Boolean, val click: (Int) -> Unit
    ) : RecyclerView.Adapter<RowVH>() {
        override fun getItemCount() = size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowVH {
            val t = Ui.text(parent.context, "", 14f, true, Color.WHITE)
            t.maxLines = 2
            t.ellipsize = TextUtils.TruncateAt.END
            t.setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            t.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(0, dp(2f), 0, dp(2f)) }
            t.isFocusable = true
            t.isClickable = true
            t.background = ProfileUi.states(parent.context, 10f, 0x12FFFFFF, 0,
                0x40FFFFFF, Color.WHITE, 0x33FFD60A, 0x88FFD60A.toInt())
            return RowVH(t)
        }

        override fun onBindViewHolder(h: RowVH, i: Int) {
            h.t.text = textOf(i)
            h.t.isSelected = selected(i)
            h.t.setOnClickListener { click(i) }
        }
    }

    private class RowVH(val t: TextView) : RecyclerView.ViewHolder(t)

    private inner class Posters : RecyclerView.Adapter<PosterVH>() {
        override fun getItemCount() = shown.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PosterVH {
            val c = parent.context
            val root = LinearLayout(c)
            root.orientation = LinearLayout.VERTICAL
            root.setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            root.layoutParams = RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP)
            root.isFocusable = true
            root.isClickable = true
            root.background = ProfileUi.states(c, 10f, 0, 0, 0x40FFFFFF, Color.WHITE, 0, 0)
            val img = ImageView(c)
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            img.setBackgroundColor(0xFF1A1F33.toInt())
            val colW = (resources.displayMetrics.widthPixels - dp(40f + 180f + 14f)) / COLS - dp(8f)
            root.addView(img, LinearLayout.LayoutParams(Ui.MATCH, colW * 3 / 2))
            val name = Ui.text(c, "", 12f, false, Color.WHITE)
            name.maxLines = 1
            name.ellipsize = TextUtils.TruncateAt.END
            root.addView(name)
            return PosterVH(root, img, name, colW)
        }

        override fun onBindViewHolder(h: PosterVH, i: Int) {
            val x = shown[i]
            h.name.text = x.title
            h.img.setImageDrawable(null)
            if (x.poster.isNotEmpty()) h.img.load(Img.card(x.poster)) {
                size(h.w, h.w * 3 / 2)
                crossfade(false)
            }
            h.itemView.setOnClickListener { open(x) }
        }
    }

    private class PosterVH(root: View, val img: ImageView, val name: TextView, val w: Int) : RecyclerView.ViewHolder(root)
}

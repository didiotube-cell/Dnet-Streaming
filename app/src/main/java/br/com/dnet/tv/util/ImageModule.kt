package br.com.dnet.tv.util

import android.content.Context
import android.widget.ImageView
import androidx.annotation.DrawableRes
import coil.ImageLoader
import coil.disk.DiskCache
import coil.load
import coil.memory.MemoryCache
import coil.request.Disposable
import coil.request.ImageRequest
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** OkHttp + Coil centralizados: RAM controlada, disco para reaproveitar, RGB565 em capas/avatares. */
object ImageModule {

    /** Cliente único: pool e dispatcher compartilhados por API, imagens e download de listas. */
    val okHttp: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply { maxRequests = 36; maxRequestsPerHost = 10 }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Para baixar listas M3U grandes: mesmo pool, leitura mais paciente. */
    val listClient: OkHttpClient by lazy {
        okHttp.newBuilder().readTimeout(90, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()
    }

    @Volatile private var loader: ImageLoader? = null

    fun imageLoader(ctx: Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: ImageLoader.Builder(ctx.applicationContext)
            .okHttpClient(okHttp)
            .memoryCache { MemoryCache.Builder(ctx.applicationContext).maxSizePercent(0.12).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(ctx.applicationContext.cacheDir.resolve("img"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .allowRgb565(true)      // metade da RAM por capa/avatar
            .crossfade(false)       // listas não seguram quadros de transição
            .respectCacheHeaders(false)
            .build()
            .also { loader = it }
    }

    /** Primeiro quadro: avatar local na hora; a foto entra por cima quando chegar (tamanho exato do componente). */
    fun ImageView.loadAvatar(url: String?, @DrawableRes local: Int, sizePx: Int) {
        if (url.isNullOrBlank()) { setImageResource(local); return }
        load(url, ImageModule.imageLoader(context)) {
            size(sizePx)
            allowRgb565(true)
            crossfade(false)
            placeholder(local); error(local); fallback(local)
        }
    }

    /** Capa de card/lista no tamanho do componente. */
    fun ImageView.loadCover(url: String?, w: Int, h: Int, @DrawableRes placeholder: Int) {
        load(TmdbImg.card(url), ImageModule.imageLoader(context)) {
            size(w, h)
            allowRgb565(true)
            crossfade(false)
            placeholder(placeholder); error(placeholder); fallback(placeholder)
        }
    }

    /** Na abertura: só avatares pequenos. Nunca banners/backdrops (w780/w1280). */
    fun warmProfiles(ctx: Context, avatarUrls: List<String>, sizePx: Int) {
        val l = imageLoader(ctx)
        for (u in avatarUrls.distinct()) {
            if (u.isBlank() || TmdbImg.isBig(u)) continue
            l.enqueue(ImageRequest.Builder(ctx).data(u).size(sizePx).allowRgb565(true).build())
        }
    }
}

/** Tamanhos TMDB conforme o uso (evita baixar w1280 para um card). */
object TmdbImg {
    private val SIZE = Regex("""(image\.tmdb\.org/t/p/)[^/]+/""")
    fun thumb(u: String?) = swap(u, "w185")
    fun card(u: String?) = swap(u, "w342")
    fun hero(u: String?) = swap(u, "w780")
    fun backdrop(u: String?) = swap(u, "w1280")
    fun isBig(u: String) = "/w780/" in u || "/w1280/" in u || "/original/" in u
    private fun swap(u: String?, size: String): String? =
        if (u != null && "image.tmdb.org/t/p/" in u) SIZE.replace(u, "$1$size/") else u
}

/** Quanto o prefetch pode trabalhar agora, conforme o player. */
object PrefetchGate {
    enum class Mode { NORMAL, REDUCED, PAUSED }
    @Volatile var mode: Mode = Mode.NORMAL

    /** BUFFERING pausa; 1080p reduz; senão normal. */
    fun onPlayer(buffering: Boolean, videoHeight: Int) {
        mode = when {
            buffering -> Mode.PAUSED
            videoHeight >= 1080 -> Mode.REDUCED
            else -> Mode.NORMAL
        }
    }
    fun maxInFlight(): Int = when (mode) { Mode.NORMAL -> 3; Mode.REDUCED -> 1; Mode.PAUSED -> 0 }
}

/** Prefetch só da janela focada (item focado + próximos 3), com no máximo N downloads simultâneos. */
class ImagePrefetcher(private val ctx: Context) {
    private val inFlight = AtomicInteger(0)
    private val active = ArrayList<Disposable>()

    fun prefetchWindow(urls: List<String?>, focused: Int, w: Int, h: Int) {
        cancel()                                                    // nova janela substitui a anterior
        val from = focused.coerceAtLeast(0)
        val window = urls.drop(from).take(4)
        val loader = ImageModule.imageLoader(ctx)
        for (u in window) {
            if (u.isNullOrBlank()) continue
            if (inFlight.get() >= PrefetchGate.maxInFlight()) break  // pausado/reduzido pelo player
            inFlight.incrementAndGet()
            val req = ImageRequest.Builder(ctx)
                .data(TmdbImg.card(u)).size(w, h).allowRgb565(true)
                .listener(
                    onCancel = { inFlight.decrementAndGet() },
                    onError = { _, _ -> inFlight.decrementAndGet() },
                    onSuccess = { _, _ -> inFlight.decrementAndGet() },
                ).build()
            active += loader.enqueue(req)
        }
    }

    fun cancel() { active.forEach { it.dispose() }; active.clear() }
}

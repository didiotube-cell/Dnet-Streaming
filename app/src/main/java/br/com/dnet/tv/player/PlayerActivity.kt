package br.com.dnet.tv.player

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.PlayerView
import br.com.dnet.tv.data.ChannelGroup
import br.com.dnet.tv.data.ProfilePrefs
import br.com.dnet.tv.data.ServerModes
import br.com.dnet.tv.data.StreamSource
import br.com.dnet.tv.player.FailoverController.Decision
import br.com.dnet.tv.player.FailoverController.Reason
import br.com.dnet.tv.util.PrefetchGate

/**
 * Player de TV ao vivo (Media3) com failover automático entre rotas equivalentes do mesmo canal.
 * Um único ExoPlayer é reaproveitado: trocar de rota ou de canal só faz setMediaItem + prepare.
 *
 * Controle remoto:  MENU/INFO = menu de rotas | AMARELO / MEDIA_NEXT = próxima rota | VOLTAR = sai.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var notice: TextView
    private lateinit var telemetry: TextView
    private lateinit var fc: FailoverController

    private var prefs: ProfilePrefs? = null
    private var groupKey = ""
    private var groupTitle = ""
    private var telemetryOn = false

    // vigilância (watchdog)
    private var bufferingSinceMs = 0L
    private var lastPos = -1L
    private var lastPosChangeMs = 0L
    private var switchStartedAt = 0L
    private var lastSwitchLatencyMs = 0L
    private var savedRouteFor = -1
    private var retestRunnable: Runnable? = null

    // ------------------------------------------------------------------ ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        buildUi()
        createPlayer()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {          // singleTop: outro canal reaproveita o MESMO player
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        player.playWhenReady = true
        ui.removeCallbacks(watchdog); ui.post(watchdog)
    }

    override fun onStop() {
        super.onStop()
        player.playWhenReady = false
        ui.removeCallbacks(watchdog)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        player.removeListener(listener)
        player.release()
        PrefetchGate.mode = PrefetchGate.Mode.NORMAL
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI (sem XML)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 3_000
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            keepScreenOn = true
        }
        root.addView(playerView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        notice = TextView(this).apply {          // aviso discreto, no canto: nunca bloqueia a tela
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = dp(8).toFloat() }
            visibility = android.view.View.GONE
            isFocusable = false
        }
        root.addView(notice, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END).apply { setMargins(dp(24), dp(24), dp(24), 0) })

        telemetry = TextView(this).apply {
            setTextColor(0xFF9CFF9C.toInt())
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setBackgroundColor(0x99000000.toInt())
            visibility = android.view.View.GONE
            isFocusable = false
        }
        root.addView(telemetry, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START).apply { setMargins(dp(24), dp(24), 0, 0) })
        setContentView(root)
    }

    // ------------------------------------------------------------------ player

    private fun createPlayer() {
        // Buffer equilibrado p/ TV Box: absorve micro-oscilações sem estourar a RAM (teto de 24 MB).
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* min */ 12_000, /* max */ 30_000,
                /* bufferForPlayback */ 2_000, /* afterRebuffer */ 4_000,
            )
            .setTargetBufferBytes(24 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(0, false)
            .build()

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android TV) DnetTV/1.0")
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
            .setAllowCrossProtocolRedirects(true)

        val trackSelector = DefaultTrackSelector(this).also {
            it.setParameters(it.buildUponParameters().setMaxVideoSize(1920, 1080))
        }

        player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { it.addListener(listener); it.playWhenReady = true }
        playerView.player = player
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_BUFFERING -> {
                    if (bufferingSinceMs == 0L) bufferingSinceMs = SystemClock.elapsedRealtime()
                    fc.onNotPlaying()
                    PrefetchGate.onPlayer(buffering = true, videoHeight = 0)       // sem prefetch pesado travando a banda
                }
                Player.STATE_READY -> {
                    bufferingSinceMs = 0L
                    lastPos = -1L; lastPosChangeMs = SystemClock.elapsedRealtime()
                    PrefetchGate.onPlayer(buffering = false, videoHeight = player.videoSize.height)
                    if (player.playWhenReady) fc.onPlaybackStarted()
                }
                Player.STATE_ENDED -> if (player.isCurrentMediaItemLive || player.duration == C.TIME_UNSET) {
                    failover(Reason.ENDED)                                           // canal ao vivo não "termina"
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) fc.onPlaybackStarted() else if (player.playbackState != Player.STATE_READY) fc.onNotPlaying()
        }

        override fun onRenderedFirstFrame() {
            lastSwitchLatencyMs = SystemClock.elapsedRealtime() - switchStartedAt
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            PrefetchGate.onPlayer(buffering = player.playbackState == Player.STATE_BUFFERING, videoHeight = videoSize.height)
        }

        // gatilho 1: erro fatal de rede/HTTP/parser/codec
        override fun onPlayerError(error: PlaybackException) = failover(Reason.PLAYER_ERROR)
    }

    /** Gatilhos 2 (buffering contínuo) e 3 (stall: posição parada) + janela de estabilidade. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!this@PlayerActivity::fc.isInitialized) { ui.postDelayed(this, 1_000); return }
            val t = SystemClock.elapsedRealtime()
            when {
                player.playbackState == Player.STATE_BUFFERING &&
                    bufferingSinceMs > 0 && t - bufferingSinceMs >= fc.cfg.bufferingLimitMs ->
                    failover(Reason.BUFFERING_TIMEOUT)

                player.playbackState == Player.STATE_READY && player.playWhenReady -> {
                    val pos = player.currentPosition
                    if (pos != lastPos) { lastPos = pos; lastPosChangeMs = t }
                    else if (t - lastPosChangeMs >= fc.cfg.stallWindowMs) failover(Reason.STALL)
                    if (fc.onStableCheck() && savedRouteFor != fc.index) {          // rota provada estável: lembra dela
                        savedRouteFor = fc.index
                        prefs?.savePreferredRoute(groupKey, fc.index)
                    }
                }
                else -> lastPos = -1L
            }
            updateTelemetry()
            ui.postDelayed(this, 1_000)
        }
    }

    // ------------------------------------------------------------------ canal / rota

    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    private fun handleIntent(i: Intent) {
        val list = (i.getSerializableExtra(X_CANDIDATES) as? ArrayList<StreamSource>)?.toList().orEmpty()
        if (list.isEmpty()) { finish(); return }
        cancelRetest()
        groupKey = i.getStringExtra(X_KEY).orEmpty()
        groupTitle = i.getStringExtra(X_TITLE).orEmpty()
        prefs = i.getStringExtra(X_PROFILE)?.let { ProfilePrefs(this, it) }
        prefs?.lastChannelKey = groupKey
        val asked = i.getIntExtra(X_START, -1)
        val start = if (asked >= 0) asked else (prefs?.preferredRoute(groupKey) ?: -1).takeIf { it in list.indices } ?: 0
        fc = FailoverController(list, start)
        savedRouteFor = -1
        playSource(fc.current)
        showNotice("$groupTitle  •  rota ${fc.index + 1}/${fc.size}${serverTag(fc.current)}", 2_500)
    }

    private fun playSource(src: StreamSource) {
        switchStartedAt = SystemClock.elapsedRealtime()
        bufferingSinceMs = 0L; lastPos = -1L; lastPosChangeMs = switchStartedAt      // zera a vigilância da rota anterior
        val item = MediaItem.Builder().setUri(src.url).apply {
            if (src.url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        player.setMediaItem(item)                                                     // mesmo player: sem recriar nada
        player.prepare()
        player.playWhenReady = true
    }

    private fun failover(reason: Reason) {
        when (val d = fc.onFailure(reason)) {
            is Decision.Switch -> {
                showNotice("Rota instável — alternando para $groupTitle #${d.index + 1}${serverTag(d.source)}…")
                playSource(d.source)
            }
            is Decision.AllFailed -> {
                player.stop()
                showNotice("Todas as rotas falharam — novo teste em ${d.delayMs / 1000}s", d.delayMs)
                cancelRetest()
                retestRunnable = Runnable {
                    showNotice("Retestando $groupTitle #${d.retryIndex + 1}…")
                    playSource(fc.retest(d.retryIndex))
                }.also { ui.postDelayed(it, d.delayMs) }                              // remoto continua responsivo
            }
            Decision.LimitReached -> { player.stop(); showLimitDialog() }
            Decision.Ignored -> Unit
        }
    }

    private fun cancelRetest() { retestRunnable?.let { ui.removeCallbacks(it) }; retestRunnable = null }

    // ------------------------------------------------------------------ menu / rotas (controle remoto)

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) when (e.keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_SETTINGS -> { showMenu(); return true }
            KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_MEDIA_NEXT -> { manualSwitch(fc.forceNext(), "próxima rota"); return true }
        }
        return super.dispatchKeyEvent(e)
    }

    private fun manualSwitch(src: StreamSource, why: String) {
        cancelRetest()
        showNotice("Trocando ($why) → $groupTitle #${fc.index + 1}/${fc.size}${serverTag(src)}")
        playSource(src)
    }

    private fun showMenu() {
        val items = arrayOf(
            "Próxima rota  (${fc.index + 1}/${fc.size})",
            "Escolher rota…",
            if (telemetryOn) "Ocultar diagnóstico" else "Mostrar diagnóstico",
            "Mudar de servidor (IPTV ⇄ P2P)",
            "Fechar",
        )
        AlertDialog.Builder(this).setTitle(groupTitle).setItems(items) { _, which ->
            when (which) {
                0 -> manualSwitch(fc.forceNext(), "próxima rota")
                1 -> showRoutes()
                2 -> { telemetryOn = !telemetryOn; telemetry.visibility = if (telemetryOn) android.view.View.VISIBLE else android.view.View.GONE }
                3 -> switchServer()
            }
        }.show()
    }

    private fun serverTag(s: StreamSource) = if (s.server.isEmpty()) "" else "  •  ${s.server}"

    private fun switchServer() {
        val i = ServerModes.nextOnOtherServer(fc.candidates, fc.index)
        if (i < 0) showNotice("Este canal só existe em um servidor")
        else manualSwitch(fc.select(i), "outro servidor")
    }

    private fun showRoutes() {
        val labels = fc.candidates.mapIndexed { i, s ->
            val cool = fc.cooldownRemainingMs(i)
            val q = when (s.quality) { 4 -> "4K"; 3 -> "FHD"; 1 -> "SD"; else -> "HD" }
            "${i + 1}/${fc.size}  ${s.name}  [$q]${serverTag(s)}" + (if (cool > 0) "  (em espera ${cool / 1000}s)" else "") + (if (i == fc.index) "  ◀ atual" else "")
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Rotas de $groupTitle")
            .setSingleChoiceItems(labels, fc.index) { d, which -> d.dismiss(); manualSwitch(fc.select(which), "rota escolhida") }
            .setNegativeButton("Voltar", null).show()
    }

    private fun showLimitDialog() {
        AlertDialog.Builder(this)
            .setTitle("Sinal instável")
            .setMessage("Várias rotas de $groupTitle falharam seguidas. O que deseja fazer?")
            .setItems(arrayOf("Tentar novamente", "Trocar canal", "Ver rotas")) { _, which ->
                when (which) {
                    0 -> manualSwitch(fc.resetCycle(), "nova tentativa")
                    1 -> finish()
                    2 -> showRoutes()
                }
            }
            .setCancelable(false).show()
    }

    // ------------------------------------------------------------------ avisos e diagnóstico

    private val hideNotice = Runnable { notice.visibility = android.view.View.GONE }

    private fun showNotice(text: String, forMs: Long = 3_500) {
        notice.text = text
        notice.visibility = android.view.View.VISIBLE
        ui.removeCallbacks(hideNotice)
        ui.postDelayed(hideNotice, forMs.coerceAtLeast(2_000))
    }

    private fun updateTelemetry() {
        if (!telemetryOn) return
        val f = player.videoFormat
        val res = f?.let { "${it.width}x${it.height}" } ?: "-"
        val codec = f?.sampleMimeType?.substringAfter('/') ?: "-"
        val bps = if (f != null && f.bitrate > 0) f.bitrate.toLong()
        else DefaultBandwidthMeter.getSingletonInstance(this).bitrateEstimate
        val buf = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0) / 1000.0
        telemetry.text = "$res  $codec  ${bps / 1000} kbps\n" +
            "buffer %.1fs  rota %d/%d\n".format(buf, fc.index + 1, fc.size) +
            "troca ${lastSwitchLatencyMs} ms  trocas ${fc.totalSwitches}"
    }

    companion object {
        private const val X_CANDIDATES = "candidates"
        private const val X_START = "start"
        private const val X_PROFILE = "profile"
        private const val X_KEY = "key"
        private const val X_TITLE = "title"

        /** startIndex = -1 usa a rota preferida salva do perfil (ou a 1ª). */
        fun start(ctx: Context, profileId: String, group: ChannelGroup, startIndex: Int = -1) {
            ctx.startActivity(
                Intent(ctx, PlayerActivity::class.java)
                    .putExtra(X_CANDIDATES, ArrayList(group.candidates))
                    .putExtra(X_START, startIndex)
                    .putExtra(X_PROFILE, profileId)
                    .putExtra(X_KEY, group.key)
                    .putExtra(X_TITLE, group.displayName),
            )
        }
    }
}

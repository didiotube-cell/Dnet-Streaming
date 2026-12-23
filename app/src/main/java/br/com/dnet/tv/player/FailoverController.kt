package br.com.dnet.tv.player

import android.os.SystemClock
import br.com.dnet.tv.data.StreamSource

/**
 * Cérebro do failover (sem dependência de player/UI, testável com relógio falso).
 *
 *  - fila circular de rotas do MESMO canal;
 *  - cooldown/blacklist temporária da rota que falhou (não volta nela logo em seguida);
 *  - anti "ping-pong": o contador de falhas só zera depois de [Config.stableMs] tocando de verdade;
 *  - limite de trocas automáticas por ciclo; se todas as rotas falharem, pede um reteste espaçado.
 */
class FailoverController(
    val candidates: List<StreamSource>,
    startIndex: Int = 0,
    val cfg: Config = Config(),
    private val now: () -> Long = { SystemClock.elapsedRealtime() },
) {
    data class Config(
        val cooldownMs: Long = 180_000L,       // rota que falhou fica 3 min fora da fila
        val bufferingLimitMs: Long = 5_000L,   // BUFFERING contínuo acima disso = falha
        val stallWindowMs: Long = 8_000L,      // posição parada em READY por esse tempo = falha
        val stableMs: Long = 12_000L,          // tocando assim = zera o contador de falhas
        val maxSwitchesPerCycle: Int = 6,      // trocas automáticas seguidas antes de pedir ajuda ao usuário
        val retestDelayMs: Long = 20_000L,     // espera entre retestes quando todas falharam
    )

    enum class Reason { PLAYER_ERROR, BUFFERING_TIMEOUT, STALL, ENDED }

    sealed interface Decision {
        data class Switch(val source: StreamSource, val index: Int) : Decision
        /** Todas as rotas estão em cooldown: reteste a rota [retryIndex] depois de [delayMs]. */
        data class AllFailed(val retryIndex: Int, val delayMs: Long) : Decision
        object LimitReached : Decision
        /** Já existe um reteste agendado: ignora falhas repetidas. */
        object Ignored : Decision
    }

    init { require(candidates.isNotEmpty()) { "O canal precisa de ao menos 1 rota" } }

    var index: Int = startIndex.coerceIn(0, candidates.lastIndex)
        private set
    val size: Int get() = candidates.size
    val current: StreamSource get() = candidates[index]
    var totalSwitches: Int = 0
        private set

    private val cooldownUntil = LongArray(candidates.size)
    private var switchesInCycle = 0
    private var stableSince = -1L
    private var retestPending = false

    // ---------- sinais vindos do player ----------

    /** Começou a tocar de verdade (READY + playWhenReady). */
    fun onPlaybackStarted() { if (stableSince < 0) stableSince = now() }

    /** Parou de tocar (buffering, pausa, erro). */
    fun onNotPlaying() { stableSince = -1L }

    /** Chamar a cada ~1 s. Devolve true quando a janela de estabilidade foi atingida (contador zerado). */
    fun onStableCheck(): Boolean {
        if (stableSince >= 0 && now() - stableSince >= cfg.stableMs) { switchesInCycle = 0; return true }
        return false
    }

    // ---------- falha e troca ----------

    fun onFailure(@Suppress("UNUSED_PARAMETER") reason: Reason): Decision {
        if (retestPending) return Decision.Ignored
        val t = now()
        stableSince = -1L
        cooldownUntil[index] = t + cfg.cooldownMs
        switchesInCycle++
        if (switchesInCycle > cfg.maxSwitchesPerCycle) return Decision.LimitReached
        for (step in 1 until size) {                       // fila circular: index+1, index+2...
            val i = (index + step) % size
            if (cooldownUntil[i] <= t) {
                index = i
                totalSwitches++
                return Decision.Switch(candidates[i], i)
            }
        }
        // nenhuma rota livre (ou canal de 1 rota só): reteste espaçado da que sai do cooldown primeiro
        var best = 0
        for (i in 1 until size) if (cooldownUntil[i] < cooldownUntil[best]) best = i
        retestPending = true
        val delay = (cooldownUntil[best] - t).coerceIn(1_000L, cfg.retestDelayMs)
        return Decision.AllFailed(best, delay)
    }

    /** Executa o reteste agendado por [Decision.AllFailed]. */
    fun retest(i: Int): StreamSource {
        retestPending = false
        index = i.coerceIn(0, candidates.lastIndex)
        cooldownUntil[index] = 0L
        switchesInCycle = 0
        stableSince = -1L
        return current
    }

    // ---------- ações manuais (ignoram cooldown e zeram o ciclo) ----------

    fun forceNext(): StreamSource = select((index + 1) % size)

    fun select(i: Int): StreamSource {
        retestPending = false
        index = i.coerceIn(0, candidates.lastIndex)
        cooldownUntil[index] = 0L
        switchesInCycle = 0
        stableSince = -1L
        return current
    }

    /** "Tentar novamente": limpa todos os cooldowns e recomeça na rota atual. */
    fun resetCycle(): StreamSource {
        cooldownUntil.fill(0L)
        return select(index)
    }

    fun cooldownRemainingMs(i: Int): Long = (cooldownUntil[i] - now()).coerceAtLeast(0L)
}

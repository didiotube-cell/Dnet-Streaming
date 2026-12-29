package br.com.streamhub

/**
 * Único decisor de recuperação do ao vivo (prévia e tela cheia), um passo por vez:
 * esperar o buffer -> reconectar -> outra rota -> outra variante -> pausa com espera crescente.
 * Sem dependências do Android: os estados são os mesmos números do Player (1..4).
 */
class LiveRecovery(private val host: Host) {
    interface Host {
        fun reconnect()
        fun nextRoute(): Boolean
        fun nextVariant(): Boolean
        fun restart()                 // nova rodada depois da pausa
        fun pause(waitMs: Long)
        fun blocked()                 // servidor recusou: parar de insistir
        fun log(event: String, ms: Long)
    }

    private var step = 0
    private var rounds = 0
    private var refused = 0
    private var everReady = false
    private var isBlocked = false
    private var openAt = -1L
    private var waitSince = -1L
    private var stallAt = -1L
    private var readySince = -1L
    private var lastPos = -1L
    private var posSince = 0L
    private var errorAt = -1L
    private var errorCause = ""
    private var resumeAt = -1L

    /** Canal ou qualidade escolhidos pelo usuário: começa do zero. */
    fun reset() {
        step = 0; rounds = 0; refused = 0; isBlocked = false
        openAt = -1L; stallAt = -1L; resumeAt = -1L
        loading()
    }

    /** Um novo link foi colocado no player. */
    fun loading() {
        everReady = false; waitSince = -1L; readySince = -1L; lastPos = -1L; errorAt = -1L
    }

    fun onError(code: Int, http: Int, now: Long) {
        if (isBlocked || resumeAt >= 0) return
        var delay = 1000L
        if (http == 401 || http == 403 || http == 429) {
            // uma segunda chance (endereço temporário vencido); depois para
            if (++refused > 1) { isBlocked = true; errorAt = -1L; host.log("recusado HTTP $http", 0); host.blocked(); return }
            delay = 5000L
        } else if (code in 3001..4999) step = 1      // formato/decodificador: repetir o mesmo link não resolve
        errorCause = "erro $code http $http"
        errorAt = now + delay
    }

    private fun tick(state: Int, playWhenReady: Boolean, pos: Long, now: Long) {
        if (isBlocked) return
        if (resumeAt >= 0) {
            if (now >= resumeAt) { resumeAt = -1L; step = 0; loading(); host.restart() }
            return
        }
        if (openAt < 0) openAt = now
        if (errorAt >= 0) {
            if (now >= errorAt) act(errorCause)
            return
        }
        if (!playWhenReady) { waitSince = -1L; readySince = -1L; lastPos = -1L; return }
        if (state == READY) {
            waitSince = -1L
            if (!everReady && stallAt < 0) host.log("abriu", now - openAt)
            if (stallAt >= 0) { host.log("voltou", now - stallAt); stallAt = -1L }
            everReady = true
            if (readySince < 0) readySince = now
            else if (now - readySince > STABLE_MS) { step = 0; rounds = 0; refused = 0 }
            if (pos != lastPos) { lastPos = pos; posSince = now }
            else if (now - posSince > FROZEN_MS) { stallAt = posSince; act("imagem congelada") }
            return
        }
        readySince = -1L; lastPos = -1L
        if (waitSince < 0) {
            waitSince = now
            if (everReady && stallAt < 0) { stallAt = now; host.log("travou", 0) }
        }
        val limit = when { state == ENDED -> ENDED_MS; everReady -> STALL_MS; else -> OPEN_MS }
        if (now - waitSince > limit) act(if (state == ENDED) "fluxo encerrado" else if (everReady) "sem dados" else "não abriu")
    }

    private fun act(cause: String) {
        host.log("agir: $cause (passo $step)", 0)
        loading()
        if (step == 0) { step = 1; host.reconnect(); return }
        if (host.nextRoute()) return
        if (host.nextVariant()) { step = 0; return }
        val wait = WAITS[minOf(rounds, WAITS.size - 1)]
        rounds++
        resumeAt = clock + wait
        host.pause(wait)
    }

    private var clock = 0L

    fun update(state: Int, playWhenReady: Boolean, pos: Long, now: Long) { clock = now; tick(state, playWhenReady, pos, now) }

    companion object {
        const val READY = 3
        const val ENDED = 4
        const val OPEN_MS = 20_000L     // abertura: conexão lenta não é travada
        const val STALL_MS = 12_000L    // no meio: dá tempo de o player repetir o trecho sozinho
        const val FROZEN_MS = 8_000L
        const val ENDED_MS = 1_500L
        const val STABLE_MS = 30_000L
        private val WAITS = longArrayOf(10_000, 20_000, 40_000, 60_000)   // nunca desiste
    }
}

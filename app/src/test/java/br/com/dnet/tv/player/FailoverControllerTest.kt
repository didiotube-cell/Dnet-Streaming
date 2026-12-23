package br.com.dnet.tv.player

import br.com.dnet.tv.data.StreamSource
import br.com.dnet.tv.player.FailoverController.Decision
import br.com.dnet.tv.player.FailoverController.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FailoverControllerTest {
    private var t = 0L
    private fun routes(n: Int) = (0 until n).map { StreamSource("s$it", "Globo RJ #$it", "http://x/$it") }
    private fun fc(n: Int, cfg: FailoverController.Config = FailoverController.Config()) =
        FailoverController(routes(n), 0, cfg) { t }

    @Test fun trocaParaProximaRotaCircular() {
        val c = fc(3)
        assertEquals(1, (c.onFailure(Reason.PLAYER_ERROR) as Decision.Switch).index)
    }

    @Test fun falhaImediataDaRotaNovaNaoEIgnorada() {
        val c = fc(3); c.onFailure(Reason.PLAYER_ERROR); t += 300
        assertEquals(2, (c.onFailure(Reason.PLAYER_ERROR) as Decision.Switch).index)
    }

    @Test fun naoVoltaNaRotaEmCooldown_eTodasFalhasPedemReteste() {
        val c = fc(3); c.onFailure(Reason.STALL); t += 300; c.onFailure(Reason.STALL); t += 300
        val d = c.onFailure(Reason.STALL) as Decision.AllFailed
        assertEquals(0, d.retryIndex)                         // a que sai do cooldown primeiro
        assertEquals(Decision.Ignored, c.onFailure(Reason.STALL))   // reteste agendado: ignora repetições
        assertEquals(0, c.retest(0).let { c.index })
    }

    @Test fun cooldownVencidoDevolveARotaParaAFila() {
        val c = fc(3, FailoverController.Config(cooldownMs = 1_000)); c.onFailure(Reason.STALL)
        t += 1_500; c.onFailure(Reason.STALL); t += 1_500
        assertEquals(0, (c.onFailure(Reason.STALL) as Decision.Switch).index)
    }

    @Test fun limiteDeTrocasPorCicloEvitaPingPong() {
        val c = fc(3, FailoverController.Config(maxSwitchesPerCycle = 2))
        c.onFailure(Reason.STALL); t += 2_000; c.onFailure(Reason.STALL); t += 2_000
        assertEquals(Decision.LimitReached, c.onFailure(Reason.STALL))
    }

    @Test fun estabilidadeZeraOContador() {
        val c = fc(3); c.onFailure(Reason.STALL); t += 2_000
        c.onPlaybackStarted(); t += 13_000
        assertTrue(c.onStableCheck())
        assertTrue(c.onFailure(Reason.STALL) is Decision.Switch)
    }

    @Test fun canalComUmaRotaSoFazRetesteEspacado() {
        val d = fc(1).onFailure(Reason.PLAYER_ERROR)
        assertTrue(d is Decision.AllFailed)
    }

    @Test fun escolhaManualIgnoraCooldown() {
        val c = fc(3); c.onFailure(Reason.STALL); t += 5_000; c.onFailure(Reason.STALL)
        assertEquals(0, c.select(0).let { c.index })
        assertEquals(0L, c.cooldownRemainingMs(0))
    }
}

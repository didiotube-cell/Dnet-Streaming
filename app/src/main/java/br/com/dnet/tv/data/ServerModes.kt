package br.com.dnet.tv.data

/** Os dois modos de servidor. [label] aparece na tela. */
enum class ServerMode(val label: String) {
    IPTV("IPTV"),
    P2P("P2P");

    fun other(): ServerMode = if (this == IPTV) P2P else IPTV
}

/**
 * Junta as listas dos dois modos num só catálogo. Cada canal fica com as rotas intercaladas
 * (preferido, outro, preferido, outro...), então a 1ª falha já leva o canal para o outro servidor.
 */
object ServerModes {

    fun build(lists: Map<ServerMode, List<StreamSource>>, preferred: ServerMode): List<ChannelGroup> {
        val all = listOf(preferred, preferred.other()).flatMap { mode ->
            lists[mode].orEmpty().map { it.copy(id = "${mode.name}-${it.id}", server = mode.label) }
        }
        return ChannelGroupBuilder.build(all).map { g ->
            val (first, second) = g.candidates.partition { it.server == preferred.label }
            g.copy(candidates = interleave(first, second))
        }
    }

    private fun interleave(a: List<StreamSource>, b: List<StreamSource>): List<StreamSource> =
        (0 until maxOf(a.size, b.size)).flatMap { listOfNotNull(a.getOrNull(it), b.getOrNull(it)) }

    /** Próxima rota (em círculo) que está em outro servidor; -1 se o canal só existe em um. */
    fun nextOnOtherServer(candidates: List<StreamSource>, current: Int): Int =
        (1 until candidates.size)
            .map { (current + it) % candidates.size }
            .firstOrNull { candidates[it].server != candidates[current].server } ?: -1
}

package br.com.streamhub

/** Rotas de um mesmo link (TS, HLS e DNS alternativo) e o descanso das que falharam há pouco. */
object RouteQueue {
    const val COOLDOWN_MS = 2L * 60 * 1000
    const val STABLE_MS = 15_000L
    const val BUFFER_LIMIT_MS = 8_000L
    const val STALL_MS = 8_000L
    const val SWITCH_DELAY_MS = 500L

    /** DNS reserva. Só é usado em links do próprio provedor, para não mandar usuário e senha a outro servidor. */
    private const val PROVIDER = "raidenplay"
    private const val ALT_HOST = "raidenplay2.top"

    private val failedAt = HashMap<String, Long>()

    fun fail(url: String, now: Long) { failedAt[url] = now }
    fun cooling(url: String, now: Long): Boolean = failedAt[url]?.let { now - it < COOLDOWN_MS } ?: false
    fun clear(urls: Collection<String>) { for (u in urls) failedAt.remove(u) }

    fun isHls(url: String): Boolean =
        url.substringBefore('?').endsWith(".m3u8", true) || url.contains("output=hls", true) || url.contains("output=m3u8", true)

    /** A outra forma de transporte do mesmo link; null se o formato não permitir. */
    private fun otherTransport(url: String): String? {
        val path = url.substringBefore('?')
        val query = url.removePrefix(path)
        return when {
            url.contains("output=mpegts", true) -> url.replace("output=mpegts", "output=hls", true)
            url.contains("output=ts", true) -> url.replace("output=ts", "output=hls", true)
            url.contains("output=hls", true) -> url.replace("output=hls", "output=mpegts", true)
            url.contains("output=m3u8", true) -> url.replace("output=m3u8", "output=ts", true)
            !path.contains("/live/") -> null
            path.endsWith(".m3u8", true) -> path.dropLast(5) + ".ts" + query
            path.endsWith(".ts", true) -> path.dropLast(3) + ".m3u8" + query
            else -> null
        }
    }

    private fun altDns(url: String): String? {
        val m = Regex("""^(https?://)([^/:?#@]+)(.*)$""", RegexOption.IGNORE_CASE).find(url) ?: return null
        val (scheme, host, rest) = m.destructured
        if (!host.contains(PROVIDER, true) || host.equals(ALT_HOST, true)) return null
        return scheme + ALT_HOST + rest
    }

    /** Fila do nível 1. No formato Xtream o TS vem primeiro, porque abre mais rápido. */
    fun routes(url: String): List<String> {
        val other = otherTransport(url)
        val tsFirst = other != null && url.contains("/live/") && url.substringBefore('?').endsWith(".m3u8", true)
        val base = if (tsFirst) listOf(other!!, url) else listOfNotNull(url, other)
        return (base + base.mapNotNull { altDns(it) }).distinct()
    }
}

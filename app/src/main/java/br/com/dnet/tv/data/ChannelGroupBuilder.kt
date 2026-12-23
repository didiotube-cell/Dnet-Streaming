package br.com.dnet.tv.data

import br.com.dnet.tv.util.ChannelNormalizer

/**
 * Agrupa rotas equivalentes de um mesmo canal (pool de failover).
 * Une por nome normalizado e, adicionalmente, por tvg-id — mas só quando os nomes são compatíveis,
 * para que "Globo RJ" e "Globo SP" com o mesmo tvg-id genérico NÃO virem o mesmo grupo.
 */
object ChannelGroupBuilder {

    fun build(sources: List<StreamSource>, sortByQuality: Boolean = false): List<ChannelGroup> {
        val n = sources.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var a = x
            while (parent[a] != a) { parent[a] = parent[parent[a]]; a = parent[a] }
            return a
        }
        fun union(a: Int, b: Int) {
            val ra = find(a); val rb = find(b)
            if (ra != rb) { if (ra < rb) parent[rb] = ra else parent[ra] = rb }   // raiz = 1ª aparição
        }

        val nameKeys = Array(n) { ChannelNormalizer.normalize(sources[it].name) }
        val byName = HashMap<String, Int>()
        val byTvg = HashMap<String, MutableList<Int>>()
        for (i in 0 until n) {
            val nk = nameKeys[i]
            if (nk.isNotEmpty()) { val prev = byName[nk]; if (prev == null) byName[nk] = i else union(prev, i) }
            val tk = sources[i].tvgId.trim().lowercase()
            if (tk.isNotEmpty()) {
                val bucket = byTvg.getOrPut(tk) { mutableListOf() }
                for (j in bucket) if (ChannelNormalizer.compatible(nameKeys[j], nk)) union(j, i)
                bucket += i
            }
        }

        val members = LinkedHashMap<Int, MutableList<StreamSource>>()
        for (i in 0 until n) members.getOrPut(find(i)) { mutableListOf() }.add(sources[i])

        return members.map { (root, list) ->
            val unique = list.distinctBy { it.url }                      // mesma URL repetida não é rota extra
            val ordered = if (sortByQuality) unique.sortedByDescending { it.quality } else unique
            val first = ordered.first()
            ChannelGroup(
                key = nameKeys[root].ifEmpty { first.tvgId.ifEmpty { first.name.lowercase() } },
                displayName = ChannelNormalizer.displayName(first.name),
                logo = ordered.firstOrNull { it.logo.isNotBlank() }?.logo.orEmpty(),
                category = first.group,
                candidates = ordered,
            )
        }
    }
}

package br.com.dnet.tv.data

import java.io.Serializable

/** Uma URL de transmissão (uma "rota") de um canal. */
data class StreamSource(
    val id: String,
    val name: String,
    val url: String,
    val tvgId: String = "",
    val tvgName: String = "",
    val group: String = "",
    val logo: String = "",
    /** 4 = 4K, 3 = FHD/1080, 2 = HD/720 (padrão), 1 = SD. */
    val quality: Int = 2,
    /** Modo/servidor de origem ("IPTV", "P2P"); vazio = lista única. */
    val server: String = "",
) : Serializable

/** Canal "lógico": todas as rotas equivalentes (mesmo sinal) numa fila de candidatos. */
data class ChannelGroup(
    val key: String,
    val displayName: String,
    val logo: String,
    val category: String,
    val candidates: List<StreamSource>,
)

# Dnet TV Failover (Android TV / TV Box, Kotlin + Media3)

Pacotes: `data/` (StreamSource, M3uParser, ChannelGroupBuilder, ProfilePrefs) · `util/` (ChannelNormalizer, ImageModule) ·
`player/` (FailoverController, PlayerActivity) · `ui/catalog/` (tela de demonstração).

Controle remoto no player: MENU/INFO abre o menu (próxima rota, escolher rota, diagnóstico) · AMARELO ou MEDIA_NEXT = próxima rota.
Para abrir um canal: `PlayerActivity.start(context, profileId, channelGroup)`.

Dois servidores (IPTV e P2P): em "Configurar listas", cole o link M3U de cada um. O botão "Modo" escolhe o preferido; se a rota falhar, o player passa para o outro (ou MENU > Mudar de servidor). P2P só funciona se o provedor entregar um link M3U/HLS.

Testes (JVM): `gradle testDebugUnitTest`  —  APK: `gradle assembleDebug` (ou o workflow em .github).

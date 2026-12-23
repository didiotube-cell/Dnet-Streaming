# StreamHubCanais (Base separada a partir de StreamHubTV-main)

Esta pasta foi separada para servir de base de um app focado em Canais, mantendo:
- `ChannelsActivity.kt` (grade de canais, categorias, EPG/progresso e preview)
- `ChannelBackup.kt` (normalização e busca de rota reserva/duplicada)
- `PlayerActivity.kt` e `PlayerHandoff.kt` (reprodução Media3)
- Núcleo mínimo de dados/rede/licença (`App`, `Models`, `Net`, `Store`, `Loader`, `Img`, `Ui`, `License`, `AutoUpdater`, `Presence`, `NowWatchingTracker`)
- `res/` e `assets/`

## O que conferir antes do primeiro build
1. `app/build.gradle.kts`: ajuste `applicationId` (ex.: `br.com.streamhub.canais`) se quiser instalar lado a lado com o app principal.
2. Referências cruzadas: como `MainActivity.kt` e `DetailActivity.kt` foram removidos do manifesto, rode o build no Android Studio ou Gradle e remova/adapte qualquer chamada residual a essas telas dentro de `ChannelsActivity.kt` ou `PlayerActivity.kt`.

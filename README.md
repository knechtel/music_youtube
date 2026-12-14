# Música Offline

App Android que baixa o áudio de vídeos do YouTube e toca offline.

- **Buscar**: pesquisa no YouTube e baixa com um toque (ou cole um link de vídeo/playlist).
- **Compartilhar**: no app do YouTube, toque em *Compartilhar → Música Offline*.
- **Biblioteca**: toca sem internet, em segundo plano, com controles na notificação/tela de bloqueio, aleatório e repetir.

Por baixo: [yt-dlp](https://github.com/yt-dlp/yt-dlp) via [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (atualizado automaticamente 1x/dia) e Media3/ExoPlayer. O áudio é salvo como m4a/opus sem conversão em `files/music` (armazenamento privado do app).

## Build

```bash
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Use só com conteúdo que você tem direito de baixar; os Termos do YouTube proíbem downloads fora dos recursos oficiais.
# music_youtube

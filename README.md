# 🃏 Jester

Player de música para Android: toca as músicas que estão no celular, com playlists, favoritas e controles na notificação e na tela de bloqueio.

[![Baixar APK](https://img.shields.io/badge/baixar-APK-d81467?logo=android&logoColor=white)](https://github.com/MatheusTogni/Jester/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7f52ff?logo=kotlin&logoColor=white)

## Funcionalidades

- **Biblioteca:** todas as músicas do celular, com capa, busca sem acento e ordem por data ou por nome.
- **Player:** capa grande, avanço, aleatório, repetir e fila. Continua tocando com a tela apagada e volta de onde parou.
- **Playlists e favoritas:** arraste pela alça para mudar a ordem e deslize para tirar da playlist.
- **Compartilhar do YouTube:** no YouTube ou YouTube Music, toque em *Compartilhar* e escolha o Jester. O áudio vai para `Music/Jester` com título, artista e capa.
- **Atualização dentro do app:** quando sai uma versão nova, um card no topo da tela inicial oferece a atualização.

Salve apenas conteúdo seu, livre ou que você tenha autorização para baixar, e respeite os termos do YouTube.

## Estrutura

```
app/src/main/java/com/jester/app/
├── MainActivity.kt        músicas, favoritas e playlists
├── PlayerActivity.kt      tela da música que está tocando
├── PlaylistActivity.kt    músicas de uma playlist
├── data/                  leitura do MediaStore e SQLite (playlists e favoritas)
├── player/                serviço de reprodução (Media3) e fila salva
├── share/                 Compartilhar do YouTube: link, download e etiquetas do M4A
├── ui/                    tema, componentes, listas e capas
└── update/                verificação, download e instalação de versões novas
```

## Instalação

Baixe o `Jester.apk` em **[Releases → latest](https://github.com/MatheusTogni/Jester/releases/latest)** pelo celular e instale. As próximas versões chegam pelo próprio app e instalam por cima, sem perder playlists.

## Compilando

Requer JDK 17, Android SDK 35 e Gradle 8.9.

```bash
gradle testDebugUnitTest assembleDebug
# APK em app/build/outputs/apk/debug/app-debug.apk
```

Cada push na `main` compila e publica a release `latest` ([`build.yml`](.github/workflows/build.yml)).

## Licença

[GPL-3.0](LICENSE), por usar o [youtubedl-android](https://github.com/yausername/youtubedl-android). Fonte [Nunito](https://github.com/googlefonts/nunito) sob a [SIL Open Font License](licenses/Nunito-OFL.txt).

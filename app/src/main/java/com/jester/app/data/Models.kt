package com.jester.app.data

import android.net.Uri

/** Música do celular. [path] identifica a faixa nas playlists e favoritas. */
data class Song(
    val uri: Uri,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val addedAt: Long
) {
    /** "Artista - Álbum"; sem álbum de verdade, o Android repete o nome da pasta, que não interessa. */
    val subtitle: String
        get() = if (album.isBlank() || album == path.substringBeforeLast('/').substringAfterLast('/')) artist else "$artist - $album"
}

data class Playlist(val id: Long, val name: String, val songCount: Int)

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
)

data class Playlist(val id: Long, val name: String, val songCount: Int)

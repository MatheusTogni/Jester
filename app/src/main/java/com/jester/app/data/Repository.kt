package com.jester.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri

/** Playlists, favoritas e o registro dos vídeos já salvos. */
class Repository private constructor(context: Context) {

    private val db: SQLiteDatabase = Db(context).writableDatabase

    fun playlists(): List<Playlist> = db.rawQuery("SELECT id, name FROM playlists ORDER BY name COLLATE NOCASE", null).use { c ->
        buildList {
            // Conta só o que ainda existe no celular, para bater com a tela da playlist.
            while (c.moveToNext()) add(Playlist(c.getLong(0), c.getString(1), songsOf(c.getLong(0)).size))
        }
    }

    fun playlist(id: Long): Playlist? = playlists().find { it.id == id }

    fun createPlaylist(name: String): Long =
        db.insertOrThrow("playlists", null, ContentValues().apply { put("name", name) })

    fun renamePlaylist(id: Long, name: String) {
        db.update("playlists", ContentValues().apply { put("name", name) }, "id = ?", arrayOf(id.toString()))
    }

    fun deletePlaylist(id: Long) {
        db.delete("playlists", "id = ?", arrayOf(id.toString()))
    }

    fun songsOf(playlistId: Long): List<Song> = pathsOf(playlistId).mapNotNull { Library.byPath[it] }

    private fun pathsOf(playlistId: Long): List<String> =
        paths("SELECT path FROM playlist_songs WHERE playlist_id = ? ORDER BY position", playlistId.toString())

    /** Devolve false se a música já estava na playlist. */
    fun addToPlaylist(playlistId: Long, song: Song): Boolean {
        val next = db.compileStatement("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlist_id = $playlistId")
            .use { it.simpleQueryForLong() }
        val values = ContentValues().apply {
            put("playlist_id", playlistId)
            put("path", song.path)
            put("position", next)
        }
        return db.insertWithOnConflict("playlist_songs", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun removeFromPlaylist(playlistId: Long, song: Song) {
        db.delete("playlist_songs", "playlist_id = ? AND path = ?", arrayOf(playlistId.toString(), song.path))
    }

    /** Grava a nova ordem; faixas que sumiram do celular (ex.: cartão SD fora) vão para o fim. */
    fun reorder(playlistId: Long, songs: List<Song>) {
        val visible = songs.map { it.path }
        val hidden = pathsOf(playlistId) - visible.toSet()
        db.beginTransaction()
        try {
            (visible + hidden).forEachIndexed { i, path ->
                db.execSQL(
                    "UPDATE playlist_songs SET position = ? WHERE playlist_id = ? AND path = ?",
                    arrayOf<Any>(i, playlistId, path)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun favorites(): List<Song> =
        paths("SELECT path FROM favorites ORDER BY added_at DESC").mapNotNull { Library.byPath[it] }

    fun isFavorite(path: String): Boolean = paths("SELECT path FROM favorites WHERE path = ?", path).isNotEmpty()

    /** Avisados quando uma favorita muda, para o coração ficar igual no app e na notificação. */
    val favoriteListeners = LinkedHashSet<() -> Unit>()

    /** Sempre na thread principal. */
    fun toggleFavorite(path: String) {
        if (db.delete("favorites", "path = ?", arrayOf(path)) == 0) {
            db.insert("favorites", null, ContentValues().apply {
                put("path", path)
                put("added_at", System.currentTimeMillis())
            })
        }
        favoriteListeners.toList().forEach { it() }
    }

    fun savedVideo(videoId: String): Uri? =
        paths("SELECT uri FROM shared_videos WHERE video_id = ?", videoId).firstOrNull()?.let(Uri::parse)

    fun rememberVideo(videoId: String, uri: Uri) {
        db.replace("shared_videos", null, ContentValues().apply {
            put("video_id", videoId)
            put("uri", uri.toString())
        })
    }

    private fun paths(sql: String, vararg args: String): List<String> = db.rawQuery(sql, args).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
    }

    companion object {
        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(context.applicationContext).also { instance = it }
        }
    }
}

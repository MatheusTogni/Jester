package com.jester.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Db(context: Context) : SQLiteOpenHelper(context, "jester.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE playlist_songs (" +
                "playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, " +
                "path TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY (playlist_id, path))"
        )
        db.execSQL("CREATE TABLE favorites (path TEXT PRIMARY KEY, added_at INTEGER NOT NULL)")
        // Vídeos do YouTube já salvos, para não repetir a mesma música.
        db.execSQL("CREATE TABLE shared_videos (video_id TEXT PRIMARY KEY, uri TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

package com.jester.app.share

import java.net.URI

/** Acha o id do vídeo no texto que o YouTube (ou o YouTube Music) manda ao compartilhar. */
object YouTubeLink {

    private val URL = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val ID = Regex("[A-Za-z0-9_-]{11}")
    private val HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")

    fun videoId(text: String?): String? =
        text?.let { URL.findAll(it).mapNotNull { m -> fromUrl(m.value) }.firstOrNull() }

    fun watchUrl(id: String) = "https://www.youtube.com/watch?v=$id"

    private fun fromUrl(url: String): String? {
        val uri = try {
            URI(url.trimEnd('.', ',', ')', '"', '\''))
        } catch (_: Exception) {
            return null
        }
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val id = when (uri.host?.lowercase()) {
            "youtu.be" -> parts.firstOrNull()
            in HOSTS -> when (parts.firstOrNull()) {
                "watch" -> uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                "shorts", "live", "embed" -> parts.getOrNull(1)
                else -> null
            }
            else -> null
        }
        return id?.takeIf { ID.matches(it) }
    }
}

package com.jester.app.share

/** Título e artista limpos a partir do que o YouTube informa sobre o vídeo. */
data class TrackName(val title: String, val artist: String) {

    /** Nome do arquivo, sem caracteres que o Android recusa. */
    val fileName: String
        get() = listOf(artist, title).filter { it.isNotEmpty() }.joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.')
            .take(80)
            .trim()
            .ifEmpty { "Música" }

    companion object {
        private val NOISE = Regex(
            "\\s*[\\[(][^\\])]*\\b(official|oficial|clipe|lyrics?|letra|legendad[oa]|audio|áudio|visuali[sz]er|video|vídeo|hd|hq|4k)\\b[^\\])]*[\\])]",
            RegexOption.IGNORE_CASE
        )

        /** [track] e [artist] só vêm preenchidos quando o YouTube reconhece a música. */
        fun of(videoTitle: String, channel: String, track: String = "", artist: String = ""): TrackName {
            if (track.isNotBlank() && artist.isNotBlank()) return TrackName(track.trim(), artist.trim())
            val clean = videoTitle.replace(NOISE, "").trim().ifEmpty { videoTitle.trim() }
            val split = clean.split(Regex("\\s+[-–—]\\s+"), limit = 2)
            if (split.size == 2 && split.all { it.isNotBlank() }) return TrackName(split[1].trim(), split[0].trim())
            return TrackName(clean, channel.removeSuffix(" - Topic").trim())
        }
    }
}

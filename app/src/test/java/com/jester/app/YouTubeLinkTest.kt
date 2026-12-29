package com.jester.app

import com.jester.app.share.TrackName
import com.jester.app.share.YouTubeLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {

    @Test
    fun `reconhece os formatos que o YouTube compartilha`() {
        val id = "dQw4w9WgXcQ"
        listOf(
            "https://youtu.be/$id?si=AbCdEf",
            "Olha isso: https://youtube.com/watch?v=$id&feature=shared",
            "https://www.youtube.com/watch?list=PL123&v=$id",
            "https://music.youtube.com/watch?v=$id&si=x",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/live/$id",
            "https://m.youtube.com/watch?v=$id."
        ).forEach { assertEquals(it, id, YouTubeLink.videoId(it)) }
    }

    @Test
    fun `recusa o que nao e video do YouTube`() {
        listOf(
            null, "", "só um texto", "https://example.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com.golpe.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com/playlist?list=PL123", "https://youtu.be/curto",
            "https://youtu.be/dQw4w9WgXcQ--exec"
        ).forEach { assertNull(it, YouTubeLink.videoId(it)) }
    }

    @Test
    fun `separa artista e titulo`() {
        assertEquals(TrackName("Sozinho", "Caetano Veloso"), TrackName.of("Caetano Veloso - Sozinho (Clipe Oficial)", "CaetanoVEVO"))
        assertEquals(TrackName("Numb", "Linkin Park"), TrackName.of("Numb", "Linkin Park - Topic"))
        assertEquals(TrackName("One", "U2"), TrackName.of("qualquer", "canal", "One", "U2"))
        assertEquals(TrackName("Song (Live at Wembley)", "Band"), TrackName.of("Band - Song (Live at Wembley) [HD]", "x"))
    }

    @Test
    fun `nome de arquivo sem caracteres proibidos`() {
        assertEquals("AC DC - What", TrackName("What?", "AC/DC").fileName)
        assertEquals("Música", TrackName("???", "").fileName)
    }
}

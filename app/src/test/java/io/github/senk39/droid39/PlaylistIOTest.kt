package io.github.senk39.droid39

import io.github.senk39.droid39.data.PlPath
import io.github.senk39.droid39.data.PlaylistIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistIOTest {
    @Test
    fun groupPaths() {
        assertEquals("tel:", PlPath.parent("tel:Aqours.m3u8"))
        assertEquals("tel:Love Live", PlPath.parent("tel:Love Live/Aqours.m3u8"))
        assertEquals("", PlPath.parent("Ulubione.m3u8"))
        assertEquals("tel:Nowa.m3u8", PlPath.join("tel:", "Nowa.m3u8"))
        assertEquals("tel:A/Nowa.m3u8", PlPath.join("tel:A", "Nowa.m3u8"))
        assertEquals("Nowa.m3u8", PlPath.join("", "Nowa.m3u8"))
        assertEquals("Aqours", PlPath.title("tel:Love Live/Aqours.m3u8"))
        assertEquals("tel", PlPath.group("tel:x.m3u8"))
        assertEquals("pc", PlPath.group("x.m3u8"))
        assertTrue(PlPath.isGroupRoot("tel:") && PlPath.isGroupRoot(""))
    }

    @Test
    fun parsesPhonePlaylist() {
        val text = "${Char(0xFEFF)}#EXTM3U\r\n#EXT-X-RATING:5\r\n0123-4567/Music/Love Live/Aqours/Aqours - No.10.mp3\r\n" +
            "#EXTINF:215,Tytuł - Wykonawca\r\nVocaloid/x.mp3\r\n"
        val e = PlaylistIO.parse(text)
        assertEquals(listOf("0123-4567/Music/Love Live/Aqours/Aqours - No.10.mp3", "Vocaloid/x.mp3"), e.map { it.path })
        assertEquals("Tytuł - Wykonawca", e[1].title)
    }

    @Test
    fun matchesLikeOnPc() {
        val m = PlaylistIO.Matcher(mapOf(
            1 to "Love Live/Aqours/Aqours - No.10.mp3",
            2 to "Vocaloid/DECO27/[2016.09.28] GHOST/09 - DECO＊27 feat. Hatsune Miku - Find the Light.mp3",
            3 to "Vocaloid/scop/[2012] Album/09 - scop feat. Hatsune Miku - Only the Moon Knows.mp3",
            4 to "Vocaloid/scop/[2012] Album/02 - scop feat. Hatsune Miku - Other.mp3",
            5 to "Anime/BanG Dream!/!Other/[2018] Pico/02 - Song.mp3",
        ))
        fun e(p: String) = PlaylistIO.RawEntry(p, "")
        assertEquals(PlaylistIO.How.SUFFIX, m.match(e("0123-4567/Music/Love Live/Aqours/Aqours - No.10.mp3")).how)
        assertEquals("0123-4567/Music/", m.commonPrefix())
        assertEquals(2, m.match(e("0123-4567/Music/Vocaloid/DECO27/[2016.09.28] GHOST/09 - DECO27 feat. Hatsune Miku - Find The Light.mp3")).trackId)
        // inny numer i inny tytuł – nie zgaduje
        assertNull(m.match(e("0123-4567/Music/Vocaloid/scop/[2012] Album/05 - Reo feat. IA - Emotion.mp3")).trackId)
        // folder przemianowany – ta sama nazwa pliku gdzie indziej
        val moved = m.match(e("0123-4567/Music/Anime/BanG Dream!/!Pozostałe/[2018] Pico/02 - Song.mp3"))
        assertEquals(5 to PlaylistIO.How.FUZZY_ELSEWHERE, moved.trackId to moved.how)
        assertEquals(PlaylistIO.How.MISSING, m.match(e("0123-4567/Music/Nieznane/xyz.mp3")).how)
    }

    @Test
    fun exportFormat() {
        assertEquals("0123-4567/Music/", PlaylistIO.phonePrefix("/storage/0123-4567/Music"))
        assertEquals("", PlaylistIO.phonePrefix(null))
    }
}

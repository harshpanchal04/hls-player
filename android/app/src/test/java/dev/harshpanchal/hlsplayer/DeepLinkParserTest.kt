package dev.harshpanchal.hlsplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkParserTest {
    @Test
    fun parsesVideoIdOnly() {
        assertEquals(PlayRequest("bbb", null), DeepLinkParser.parse("hlsplayer://play/bbb"))
    }

    @Test
    fun parsesAutoplaySeconds() {
        assertEquals(PlayRequest("bbb", 60), DeepLinkParser.parse("hlsplayer://play/bbb?autoplay_s=60"))
    }

    @Test
    fun ignoresNonPositiveOrInvalidAutoplay() {
        assertEquals(PlayRequest("bbb", null), DeepLinkParser.parse("hlsplayer://play/bbb?autoplay_s=0"))
        assertEquals(PlayRequest("bbb", null), DeepLinkParser.parse("hlsplayer://play/bbb?autoplay_s=abc"))
    }

    @Test
    fun rejectsOtherLinks() {
        assertNull(DeepLinkParser.parse(null))
        assertNull(DeepLinkParser.parse(""))
        assertNull(DeepLinkParser.parse("https://play/bbb"))
        assertNull(DeepLinkParser.parse("hlsplayer://other/bbb"))
        assertNull(DeepLinkParser.parse("hlsplayer://play/"))
        assertNull(DeepLinkParser.parse("hlsplayer://play/a/b"))
    }
}

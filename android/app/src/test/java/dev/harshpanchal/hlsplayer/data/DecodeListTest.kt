package dev.harshpanchal.hlsplayer.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecodeListTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun decodesCatalogWithUnknownKeysAndNullThumbnail() {
        val text = """[{"id":"a","title":"A","hls_url":"http://h/a.m3u8","duration_ms":1000,"thumbnail_url":null,"extra":1}]"""
        val list = decodeList(json, text, Video.serializer())
        assertEquals(listOf(Video("a", "A", "http://h/a.m3u8", 1000, null)), list)
    }

    @Test
    fun decodesProgressIgnoringUpdatedAt() {
        val text = """[{"video_id":"a","position_ms":5,"duration_ms":10,"updated_at":"2026-01-01T00:00:00Z"}]"""
        assertEquals(listOf(Progress("a", 5, 10)), decodeList(json, text, Progress.serializer()))
    }

    @Test
    fun nullAndBlankBecomeEmpty() {
        assertTrue(decodeList(json, "null", Progress.serializer()).isEmpty())
        assertTrue(decodeList(json, "  ", Progress.serializer()).isEmpty())
        assertTrue(decodeList(json, "[]", Progress.serializer()).isEmpty())
    }
}

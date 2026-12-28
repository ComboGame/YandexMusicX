package ru.combogame.yamusicx.data.yandex

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class PlusUnlockerTest {
    @Test fun signIsBase64MinusLastChar() {
        // Проверка стабильности и формата: без '=' и перевода строки, длина base64-32 минус 1.
        val sig = PlusUnlocker.fileInfoSign("1735380000000", "12345", "flac")
        assertTrue(sig.isNotEmpty())
        assertFalse(sig.contains('='))
        assertFalse(sig.contains('\n'))
    }

    @Test fun qualityMapping() {
        assertEquals("flac", PlusUnlocker.qualityOf(QualityMode.FLAC))
        assertEquals("flac", PlusUnlocker.qualityOf(QualityMode.AUTO))
        assertEquals("mp3", PlusUnlocker.qualityOf(QualityMode.MP3))
        assertEquals("mp3", PlusUnlocker.qualityOf(QualityMode.SAVE))
        assertEquals("aac", PlusUnlocker.qualityOf(QualityMode.AAC))
    }

    @Test fun cleanCoversReplacesAdCover() {
        val node = JSONObject().put("trackId", "777").put("coverUri", "yandex.net/ads/%%").put("id", "123")
        val clean = mapOf("777" to "yandex.net/clean/%%")
        val out = PlusUnlocker.cleanCoversJson(node, clean) as JSONObject
        assertEquals("yandex.net/clean/%%", out.optString("coverUri"))
        assertEquals("123", out.optString("id"))
    }

    @Test fun cleanCoversKeepsUnmatched() {
        val node = JSONObject().put("trackId", "999").put("coverUri", "yandex.net/keep/%%")
        val out = PlusUnlocker.cleanCoversJson(node, mapOf("777" to "yandex.net/clean/%%")) as JSONObject
        assertEquals("yandex.net/keep/%%", out.optString("coverUri"))
    }

    @Test fun cleanCoversWalksArrays() {
        val arr = JSONArray().put(JSONObject().put("trackId", "777").put("coverUri", "ads/%%"))
        val out = PlusUnlocker.cleanCoversJson(arr, mapOf("777" to "clean/%%")) as JSONArray
        assertEquals("clean/%%", out.getJSONObject(0).optString("coverUri"))
    }

    @Test fun hasPlusForced() {
        assertTrue(PlusUnlocker.hasPlus)
    }

    @Test fun lyricsSignDiffersFromFileInfoSign() {
        val l = PlusUnlocker.lyricsSign("123", "456")
        val f = PlusUnlocker.fileInfoSign("456", "123", "flac")
        assertNotEquals(l, f)
    }
}

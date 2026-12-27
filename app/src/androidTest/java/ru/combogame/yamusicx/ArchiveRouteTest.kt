package ru.combogame.yamusicx

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.data.yandex.song
import ru.combogame.yamusicx.playback.*

@androidx.annotation.OptIn(UnstableApi::class)
class ArchiveRouteTest {
    @Test fun realIdSurvivesQueueRestoreWithoutChangingTheYandexId() {
        val data = JSONObject("""{"track":{"id":"123:77","title":"Track","realId":"432:88"}}""")
        val parsed = requireNotNull(song(data))
        assertEquals("123", parsed.id)
        assertEquals("432", parsed.realId)
        val entry = remoteItem(parsed, "Моя волна", "user:onyourwave")
        assertEquals("432", entry.mediaMetadata.extras?.getString("realId"))
        val row = JSONObject(requireNotNull(queueRow(entry)).toString())
        assertEquals("432", row.getString("realId"))
        val restored = restoreRow(row, 0)
        assertEquals("ymx://track/123", restored.requestMetadata.mediaUri.toString())
        assertEquals(entry.station, restored.station)
        assertEquals(parsed, restored.asSong())

        row.remove("realId")
        val legacy = restoreRow(row, 0)
        assertEquals(parsed.copy(realId = null), legacy.asSong())
        assertFalse(requireNotNull(queueRow(legacy)).has("realId"))
    }

    @Test fun realIdAcceptsNumericOrQualifiedIdsAndIgnoresInvalidValues() {
        val data = JSONObject("""{"id":123,"title":"Track"}""")
        fun parse(value: Any) = requireNotNull(song(data.put("realId", value))).realId
        assertEquals("432", parse(432))
        assertEquals("12345678901234567890", parse("12345678901234567890:1"))
        for (invalid in listOf(JSONObject.NULL, 0, "01", "1:0", "1:bad", "1:2:3", "123456789012345678901")) {
            assertNull(parse(invalid))
        }
    }

    @Test fun archiveEligibilityKeepsQueueIdentityAndRespectsFallbacks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originals = Originals(context, "test-archive")
        val prefs = originals.prefs
        val manualKey = "manual:test-archive:12345"
        val indexKey = "index:test-archive"
        val oldEnabled = if (prefs.contains("enabled")) originals.enabled else null
        val oldManual = prefs.getString(manualKey, null)
        val oldIndex = prefs.getStringSet(indexKey, null)?.toSet()
        val song = Song("12345", "Track", "Artist", 100000)
        val entry = remoteItem(song, "Моя волна", "user:onyourwave")

        fun assertStandard(item: MediaItem) {
            assertFalse(item.localConfiguration?.customCacheKey?.startsWith("fck:") == true)
            assertEquals(entry.requestMetadata.mediaUri, item.localConfiguration?.uri)
            assertNull(item.recording)
        }

        try {
            prefs.edit().putBoolean("enabled", true).remove(manualKey).remove(indexKey).apply()
            val routed = originals.route(entry)
            val key = routed.localConfiguration?.customCacheKey
            assertTrue(key?.startsWith("fck:") == true)
            assertEquals(key, originals.route(routed).localConfiguration?.customCacheKey)
            assertEquals(entry.mediaId, routed.mediaId)
            assertEquals(entry.station, routed.station)
            assertNull(routed.recording)

            assertStandard(originals.route(remoteItem(song, "Room", inRoom = true)))
            val rejected = originals.route(routed, setOf("fck:12345"))
            assertStandard(rejected)
            assertEquals(entry.mediaId, rejected.mediaId)
            assertEquals(entry.station, rejected.station)
            prefs.edit().putBoolean("enabled", false).apply()
            assertStandard(originals.route(routed))

            val uri = "content://tests/original"
            prefs.edit().putBoolean("enabled", true).putString(manualKey, uri).apply()
            val manual = originals.route(routed)
            assertFalse(manual.localConfiguration?.customCacheKey?.startsWith("fck:") == true)
            assertEquals(Recording(uri, true), manual.recording)
            assertEquals(uri, manual.localConfiguration?.uri.toString())
        } finally {
            val restore = prefs.edit().putString(manualKey, oldManual).putStringSet(indexKey, oldIndex)
            if (oldEnabled == null) restore.remove("enabled") else restore.putBoolean("enabled", oldEnabled)
            restore.apply()
        }
    }
}

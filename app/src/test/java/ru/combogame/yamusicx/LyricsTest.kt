package ru.combogame.yamusicx

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import ru.combogame.yamusicx.data.yandex.*

class LyricsTest {
    @get:Rule val folder=TemporaryFolder()
    private val song=Song("23","Пример (версия)","Автор, Гость",100_000)

    @Test fun lookupChecksMetadataAndPrefersActualTimestamps() {
        fun candidate(id: Int) = JSONObject().put("trackName","Пример").put("artistName","Автор")
            .put("duration",100).put("syncedLyrics","[00:02.30]Строка $id")
        val results=JSONArray().put(candidate(1).put("trackName","Другой трек"))
            .put(candidate(2).put("artistName","Другой автор"))
            .put(candidate(3).put("duration",108))
            .put(candidate(4).put("instrumental",true))
        assertNull(LyricsLibrary.select(song,results))
        results.put(candidate(5).put("syncedLyrics","без меток").put("plainLyrics","Обычный текст"))
        assertEquals("Обычный текст",LyricsLibrary.select(song,results))
        results.put(candidate(6).put("duration",104)).put(candidate(7))
        assertEquals("[00:02.30]Строка 7",LyricsLibrary.select(song,results))
        val band=song.copy(credits=listOf(Section("artist","30","Автор, Гость","Исполнитель",null)))
        assertNull(LyricsLibrary.select(band,results))
        results.put(candidate(8).put("artistName","Автор, Гость"))
        assertEquals("[00:02.30]Строка 8",LyricsLibrary.select(band,results))
    }

    @Test fun autoShowsPlainThenTimedAndKeepsBestInProfileCache() = runBlocking {
        val calls=mutableListOf<LyricsSource>()
        val store=LyricsRepository(folder.root,"one") { source,_ ->
            calls+=source
            if(source==LyricsSource.LRCLIB) "Без тайминга" else "[00:01.00]Строка"
        }
        val results=store.load(song,LyricsPolicy()).toList()
        assertEquals(listOf(false,true),results.map { it.synced })
        assertEquals(LyricsSource.entries,calls)
        calls.clear()
        val cached=store.load(song,LyricsPolicy()).single()
        assertTrue(cached.cached && cached.synced)
        assertEquals(cached,store.load(song,LyricsPolicy(online=false)).single())
        val other=LyricsRepository(folder.root,"two") { _,_ -> error("Сеть выключена") }
        assertNull(other.load(song,LyricsPolicy(online=false)).singleOrNull())
        assertNull(store.load(song.copy(duration=120_000),LyricsPolicy(online=false)).singleOrNull())
        assertTrue(calls.isEmpty())
    }

    @Test fun lyricSwitchesAndFallbackKeepRequestsBounded() = runBlocking {
        val calls=mutableListOf<LyricsSource>()
        val store=LyricsRepository(folder.root,null) { source,_ ->
            calls+=source
            if(source==LyricsSource.LRCLIB) throw java.io.IOException()
            "Строка"
        }
        assertNull(store.load(song,LyricsPolicy(online=false)).singleOrNull())
        assertTrue(calls.isEmpty())
        assertEquals(LyricsSource.YANDEX,store.load(song,LyricsPolicy(lrclib=false)).single().source)
        assertEquals(listOf(LyricsSource.YANDEX),calls)
        calls.clear()
        assertFalse(store.load(song.copy(id="24"),LyricsPolicy()).single().synced)
        assertEquals(LyricsSource.entries,calls)
    }

    @Test fun cancellationDoesNotStartAnotherSource() = runBlocking {
        val calls=mutableListOf<LyricsSource>()
        val store=LyricsRepository(folder.root,null) { source,_ ->
            calls+=source
            throw CancellationException()
        }
        val result=runCatching { store.load(song,LyricsPolicy()).toList() }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(listOf(LyricsSource.LRCLIB),calls)
    }

    @Test fun localTextIsBoundedAndRejectsBinary() {
        fun read(value: String) = readLyrics(value.byteInputStream())
        assertEquals("Строка", read("\uFEFFСтрока"))
        for (invalid in listOf("  ", "данные\u0000", "a".repeat(262145), "a\n".repeat(5000))) {
            assertTrue(runCatching { read(invalid) }.isFailure)
        }
    }

    @Test fun offsetAppliesToAllTimestampsAndClampsAtZero() {
        val lines=parseLyrics("[00:00.1][00:01.005]Тест\n[offset:-250]")
        assertEquals(listOf(0L,755L),lines.map { it.time })
    }

    @Test fun repeatedAndFractionalTimestamps() {
        val lines=parseLyrics("[ar:Artist]\n[00:02.03][01:00.010]Куплет\n[00:01.5]Начало")
        assertEquals(listOf(1500L,2030L,60010L),lines.map { it.time })
        assertEquals(listOf("Начало","Куплет","Куплет"),lines.map { it.text })
    }
    @Test fun plainTextKeepsOrderAndDoesNotSeek() {
        assertEquals(listOf(Line(null,"Первый"),Line(null,"Второй")),parseLyrics("Первый\nВторой"))
    }
}

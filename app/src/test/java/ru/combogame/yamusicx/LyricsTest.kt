package ru.combogame.yamusicx

import org.junit.Test
import org.junit.Assert.*
import ru.combogame.yamusicx.data.yandex.*

class LyricsTest {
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

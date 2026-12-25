package ru.combogame.yamusicx

import org.junit.Assert.assertEquals
import org.junit.Test

class SampleTest {
    @Test fun previousWraps() = assertEquals(Sample.Dawn, Sample.Eclipse.shift(-1))
    @Test fun nextWraps() = assertEquals(Sample.Eclipse, Sample.Dawn.shift(1))
    @Test fun nextAndBack() {
        Sample.entries.forEach { assertEquals(it, it.shift(1).shift(-1)) }
    }
}

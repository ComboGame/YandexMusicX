package ru.combogame.yamusicx

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

enum class Sample(val title: String, val artist: String, val duration: String) {
    Eclipse("Затмение", "Красная орбита", "02:44"),
    Dawn("До рассвета", "Северный склон", "02:42");

    fun shift(step: Int) = entries[Math.floorMod(ordinal + step, entries.size)]
}

class DemoModel(private val saved: SavedStateHandle) : ViewModel() {
    val sample = saved.getStateFlow("sample", Sample.Eclipse)
    fun select(value: Sample) { saved["sample"] = value }
}

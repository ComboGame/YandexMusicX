package ru.combogame.yamusicx

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

enum class Sample(val title: String, val artist: String, val duration: String) {
    Eclipse("Затмение", "Красная орбита", "02:44"),
    Dawn("До рассвета", "Северный склон", "02:42");

    fun shift(step: Int) = entries[Math.floorMod(ordinal + step, entries.size)]
}

class DemoModel(private val saved: SavedStateHandle) : ViewModel() {
    val signedIn = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
    private var needsStart = !saved.contains("tab")
    val tab = saved.getStateFlow("tab",0)
    fun startAt(index: Int) { if (needsStart) switchTab(index) }
    fun switchTab(tab: Int) {
        needsStart=false
        saved["tab"] = tab
    }
    val sample = saved.getStateFlow("sample", Sample.Eclipse)
    fun select(value: Sample) { saved["sample"] = value }
}

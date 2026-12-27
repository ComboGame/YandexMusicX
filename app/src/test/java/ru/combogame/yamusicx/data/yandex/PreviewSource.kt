package ru.combogame.yamusicx.data.yandex

import ru.combogame.yamusicx.Sample

enum class Issue(val message: String) {
    SignedOut("Сначала войдите в тестовый профиль"),
    Revoked("Доступ отозван. Войдите снова"),
    Forbidden("Нет прав на эту функцию"),
    Offline("Нет подключения к сети"),
    RateLimit("Слишком много запросов. Повторите позже"),
    Unavailable("Запись недоступна"),
    Empty("Коллекция пуста")
}

sealed interface CollectionResult {
    data class Tracks(val items: List<Sample>) : CollectionResult
    data class Error(val issue: Issue) : CollectionResult
}

interface MusicSource {
    fun collection(): CollectionResult
}

// This model stores only a demo flag. Never pass real credentials here.
class PreviewSource(
    restored: Boolean = false,
    private val persist: (Boolean) -> Unit = {}
) : MusicSource {
    var signedIn = restored
        private set
    var simulated: Issue? = null
        private set

    fun completeLogin(accepted: Boolean) {
        if (accepted) changeSession(true)
    }

    fun logout() = changeSession(false)

    private fun changeSession(active: Boolean) {
        signedIn = active
        simulated = null
        persist(active)
    }

    fun simulate(issue: Issue?) {
        if (!signedIn) return
        if (issue == Issue.Revoked) logout()
        simulated = issue
    }

    override fun collection(): CollectionResult = when {
        !signedIn -> CollectionResult.Error(simulated ?: Issue.SignedOut)
        simulated == Issue.Empty -> CollectionResult.Tracks(emptyList())
        else -> simulated?.let { CollectionResult.Error(it) } ?: CollectionResult.Tracks(Sample.entries)
    }
}

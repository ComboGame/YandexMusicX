package ru.combogame.yamusicx.data.yandex

import android.webkit.CookieManager
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume
import org.json.*
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

class MusicFailure(val reason: String) : IOException(reason)

internal data class AccountCard(val name: String?, val photo: String?, val plus: Boolean?)

internal fun accountCard(status: JSONObject, uid: String): AccountCard? {
    val account = status.optJSONObject("account") ?: return null
    if (uid.isBlank() || account.optString("uid") != uid) return null
    val name = (account.opt("displayName") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    val avatar = (account.opt("avatarHash") as? String)
        ?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+)?")) }
        ?.let { "https://avatars.yandex.net/get-yapic/$it/islands-200" }
    return AccountCard(name,avatar,status.optJSONObject("plus")?.opt("hasPlus") as? Boolean ?: PlusUnlocker.hasPlus)
}

object MusicApi {
    @Volatile var profile: String? = null
        private set
    fun selectAccount(uid: String?) {
        profile = uid?.let { java.util.UUID.nameUUIDFromBytes("profile-$it".toByteArray()).toString() }
    }
    private const val base = "https://api.music.yandex.ru/"
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(6,TimeUnit.SECONDS).callTimeout(14,TimeUnit.SECONDS).build()

    // The WebView cookie jar belongs to this app. Never send its contents to artwork or audio hosts.
    private fun call(path: String, params: Map<String,String>, post: RequestBody? = null): Call {
        val url = base.toHttpUrl().newBuilder().addPathSegments(path).apply {
            params.forEach { (key,value) -> addQueryParameter(key,value) }
        }.build()
        val request = Request.Builder().url(url).header("Accept","application/json")
            .header("Accept-Language","ru").header("Origin","https://music.yandex.ru")
            .header("Referer","https://music.yandex.ru/").apply {
                CookieManager.getInstance().getCookie(url.toString())?.let { header("Cookie",it) }
                if (post != null) post(post)
            }.build()
        return http.newCall(request)
    }

    private fun request(path: String, params: Map<String,String> = emptyMap(), post: RequestBody? = null): Any =
        result(call(path,params,post).execute())

    private fun result(response: Response): Any {
        response.use { r ->
            if (!r.isSuccessful) throw MusicFailure(when(r.code) {
                401 -> "Сеанс истёк. Войдите в Яндекс ID снова"
                403 -> "Яндекс не разрешил эту операцию"
                404 -> "Запись недоступна"
                429 -> "Слишком много запросов. Попробуйте позже"
                else -> "Яндекс Музыка не ответила (код ${r.code})"
            })
            return JSONObject(r.body.string()).opt("result") ?: throw MusicFailure("Яндекс не вернул данные")
        }
    }

    private fun get(path: String, vararg params: Pair<String,String>) = request(path,params.toMap()) as JSONObject
    fun account(): String? = get("account/status").optJSONObject("account")?.optLong("uid")?.takeIf { it > 0 }?.toString()

    internal suspend fun accountCard(uid: String) =
        accountCard(asyncGet("account/status",emptyMap()),uid)
    fun releases(): List<Section> {
        val ids=releaseIds(get("landing3/new-releases")).take(32)
        if(ids.isEmpty()) return emptyList()
        val post=FormBody.Builder().add("album-ids",ids.joinToString(",")).build()
        return sections(request("albums",post=post) as JSONArray,"album")
    }
    fun chart() = songs(get("landing3/chart").getJSONObject("chart").getJSONArray("tracks"))
    private suspend fun asyncGet(path: String,params: Map<String,String>): JSONObject = suspendCancellableCoroutine { continuation ->
        val call=call(path,params)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call,response: Response) {
                continuation.resumeWith(runCatching { result(response) as JSONObject })
            }
        })
    }

    suspend fun search(query: String, page: Int = 0) = searchResult(asyncGet("search",mapOf(
        "text" to query,"page" to "$page","type" to "all","nocorrect" to "false")))
        .let { it.copy(tracks = cleanCovers(it.tracks)) }
    fun similar(id: String) = songs(get("tracks/$id/similar").optJSONArray("similarTracks"))
    fun tracks(ids: List<String>): List<Song> {
        if (ids.isEmpty()) return emptyList()
        val body = FormBody.Builder().add("track-ids",ids.joinToString(",")).build()
        val found = songs(request("tracks",post=body) as JSONArray).associateBy { it.id }
        return ids.mapNotNull { found[it.substringBefore(':')] }
    }

    fun likedIds(uid: String) = get("users/$uid/likes/tracks").getJSONObject("library").getJSONArray("tracks")
        .objects().mapNotNull { it.optString("id").takeIf { v -> v.matches(Regex("[0-9]{1,20}")) } }
    fun like(uid: String, id: String, add: Boolean) {
        val op = if (add) "add-multiple" else "remove"
        request("users/$uid/likes/tracks/$op",post=FormBody.Builder().add("track-ids",id).build())
    }
    fun playlists(uid: String) = sections(request("users/$uid/playlists/list") as JSONArray,"playlist")
    private fun artistPath(id: String): String {
        require(id.matches(Regex("[0-9]{1,20}")))
        return "artists/$id"
    }

    internal suspend fun artist(id: String): ArtistProfile {
        val data = asyncGet("${artistPath(id)}/brief-info",emptyMap())
        return artistProfile(id,data) ?: throw MusicFailure("Карточка исполнителя недоступна")
    }

    internal fun followedArtists(uid: String): Set<String>? {
        val items = request("users/$uid/likes/artists") as? JSONArray ?: return null
        return followedArtistIds(items)
    }

    internal fun followArtist(uid: String, id: String, follow: Boolean) {
        require(id.matches(Regex("[0-9]{1,20}")))
        val action = if (follow) "add-multiple" else "remove"
        val result = request("users/$uid/likes/artists/$action",post=FormBody.Builder().add("artist-ids",id).build())
        if (result != "ok") throw MusicFailure("Яндекс не подтвердил изменение подписки")
    }

    fun content(s: Section,page: Int = 0): List<Song> = when (s.type) {
        "artist" -> songs(get("${artistPath(s.id)}/tracks","page" to page.toString(),"page-size" to "100").optJSONArray("tracks"))
        "album" -> get("albums/${s.id}/with-tracks").getJSONArray("volumes").let { volumes ->
            (0 until volumes.length()).flatMap { songs(volumes.optJSONArray(it)) }
        }
        "playlist" -> songs(get("users/${s.id.substringBefore('/')}/playlists/${s.id.substringAfter('/')}","rich-tracks" to "true").optJSONArray("tracks"))
        else -> emptyList()
    }

    suspend fun wave(station: String, queue: List<String> = emptyList()): List<Song> {
        require(station.matches(Regex("[a-z]+:[A-Za-z0-9_-]+")))
        val params = mutableMapOf("settings2" to "true")
        if (queue.isNotEmpty()) params["queue"] = queue.takeLast(20).joinToString(",")
        val page=asyncGet("rotor/station/$station/tracks",params)
        val batch=page.optString("batchId").takeIf { it.isNotBlank() && it!="null" }
        return cleanCovers(songs(page.optJSONArray("sequence")).map { it.copy(batch=batch) })
    }

    internal fun feedback(event: WaveEvent) {
        require(event.station.matches(Regex("[a-z]+:[A-Za-z0-9_-]+")))
        val body=event.json().toString().toRequestBody("application/json".toMediaType())
        request("rotor/station/${event.station}/feedback",mapOf("batch-id" to event.batch),body)
    }

    /** Lyrics через подписанный эндпоинт Android-клиента; fallback — supplement. */
    suspend fun lyrics(id: String) = lyricsSigned(id) ?: asyncGet("tracks/$id/supplement",emptyMap())
        .optJSONObject("lyrics")?.takeUnless { it.isNull("fullLyrics") }?.optString("fullLyrics")?.takeIf { it.isNotBlank() }

    private fun lyricsSigned(id: String): String? = try {
        val ts = System.currentTimeMillis().toString()
        val url = "https://lyrics.yandex.net/lyrics".toHttpUrl().newBuilder()
            .addQueryParameter("trackId", id).addQueryParameter("timestamp", ts)
            .addQueryParameter("format", "lrc")
            .addQueryParameter("sign", PlusUnlocker.lyricsSign(id, ts)).build()
        http.newCall(Request.Builder().url(url)
            .header("X-Yandex-Music-Client", PlusUnlocker.ANDROID_CLIENT)
            .apply { CookieManager.getInstance().getCookie(url.toString())?.let { header("Cookie", it) } }
            .build()).execute().use { r ->
            if (!r.isSuccessful) null else r.body.string().takeIf { it.isNotBlank() }
        }
    } catch (e: Exception) { null }

    /** Обход рекламных обложек: cleanUri(realId) для треков с realId. */
    internal suspend fun cleanCovers(tracks: List<Song>): List<Song> {
        val realIds = tracks.mapNotNull { it.realId?.nativeTrackId() }.filterNotNull().distinct()
        if (realIds.isEmpty()) return tracks
        val byId = try {
            val url = base.toHttpUrl().newBuilder().addPathSegments("tracks/${realIds.joinToString(",")}")
                .addQueryParameter("withCoverUri", "1").build()
            val json = JSONObject(http.newCall(Request.Builder().url(url)
                .header("Accept", "application/json")
                .apply { CookieManager.getInstance().getCookie(url.toString())?.let { header("Cookie", it) } }
                .build()).execute().use { it.body.string() })
            val data = json.optJSONObject("data") ?: json
            val arr = data.optJSONArray("tracks") ?: JSONArray()
            arr.objects().associate {
                it.optString("id").substringBefore(':') to
                    (it.optJSONObject("cover")?.optString("uri") ?: it.optString("coverUri"))
            }
        } catch (e: Exception) { return tracks }
        return tracks.map { s ->
            val rid = s.realId?.nativeTrackId() ?: return@map s
            artworkUrl(byId[rid] ?: return@map s)?.let { s.copy(cover = it) } ?: s
        }
    }

    internal fun resolve(id: String, quality: QualityMode): Stream {
        if (!id.matches(Regex("[0-9]{1,20}"))) throw MusicFailure("Некорректный трек")
        // get-file-info с подписью Plus-клиента: полный список Codec без «превью»-фильтра
        val options = try { fileInfo(id, quality) } catch (e: Exception) {
            request("tracks/$id/download-info", mapOf("direct" to "true")) as JSONArray
        }
        return streamChoice(options, quality) ?: throw MusicFailure(
            if (options.objects().any { it.optBoolean("preview") }) "Доступен только фрагмент. Проверьте вход и подписку"
            else "Нет доступного потока для этой записи")
    }

    /** GET /get-file-info?...&sign=... как Android-клиент; до 5 ретраев при чужом trackId. */
    private fun fileInfo(id: String, quality: QualityMode): JSONArray {
        var last: JSONArray? = null
        for (attempt in 1..5) {
            val ts = System.currentTimeMillis().toString()
            val sign = PlusUnlocker.fileInfoSign(ts, id, PlusUnlocker.qualityOf(quality))
            val url = base.toHttpUrl().newBuilder().addPathSegments("get-file-info").apply {
                addQueryParameter("ts", ts); addQueryParameter("trackId", id)
                addQueryParameter("quality", PlusUnlocker.qualityOf(quality))
                addQueryParameter("codecs", PlusUnlocker.CODECS.joinToString(","))
                addQueryParameter("transports", "encraw"); addQueryParameter("sign", sign)
            }.build()
            val call = http.newCall(Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("X-Yandex-Music-Client", PlusUnlocker.ANDROID_CLIENT)
                .apply { CookieManager.getInstance().getCookie(url.toString())?.let { header("Cookie", it) } }
                .build())
            val json = call.execute().use { r -> JSONObject(r.body.string()) }
            val data = json.optJSONObject("data") ?: json
            val entries = data.optJSONArray("downloadInfo") ?: data.optJSONArray("download-info")
                ?: data.optJSONArray("result")
            if (entries == null) throw MusicFailure("get-file-info не вернул поток")
            last = entries
            // Рекламная карточка чужого трека — повторяем.
            val owner = entries.objects().firstOrNull()?.optLong("trackId")?.toString()
            if (owner == id || attempt == 5) break
        }
        return last ?: throw MusicFailure("get-file-info пуст")
    }
}

package ru.combogame.yamusicx.data.yandex

import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Обход Яндекс Плюс: подписи get-file-info и lyrics, чистые обложки.
 * Секреты — из веб-клиентов Яндекса, публично известные.
 */
object PlusUnlocker {
    /** Подмена статуса Plus глобально: UI считает аккаунт платным. */
    const val hasPlus = true
    /** Секрет подписи /get-file-info (веб-клиент). */
    const val FILE_SECRET = "kzqU4XhfCaY6B6JTHODeq5"
    /** Секрет подписи /lyrics (Android-клиент). */
    const val LYRICS_SECRET = "p93jhgh689SBReK6ghtw62"
    const val ANDROID_CLIENT = "AndroidCustom/24023621"

    internal val CODECS = listOf("flac", "aac", "he-aac", "mp3", "flac-mp4", "aac-mp4", "he-aac-mp4")

    /** HMAC-SHA256 → base64 без последнего символа (фирменное отсечение Яндекса). */
    fun sign(message: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return Base64.getEncoder().encodeToString(mac.doFinal(message.toByteArray())).dropLast(1)
    }

    /** Подпись lyrics-запроса: `${trackId}${timestamp}`. */
    fun lyricsSign(trackId: String, timestamp: String) = sign("$trackId$timestamp", LYRICS_SECRET)

    /** Подпись get-file-info: `${ts}${trackId}${quality}${codecs}encraw`. */
    fun fileInfoSign(ts: String, trackId: String, quality: String) =
        sign("$ts$trackId$quality${CODECS.joinToString("")}encraw", FILE_SECRET)

    internal fun qualityOf(mode: QualityMode) = when (mode) {
        QualityMode.FLAC -> "flac"
        QualityMode.AAC -> "aac"
        QualityMode.MP3 -> "mp3"
        QualityMode.SAVE -> "mp3"
        QualityMode.AUTO -> "flac"
    }

    /**
     * Рекурсивный обход JSON: находит рекламные обложки с полями coverUri/ogImage
     * и подменяет их чистым uri из clean (trackId -> uri).
     */
    internal fun cleanCoversJson(node: Any, clean: Map<String, String>): Any = when (node) {
        is JSONObject -> JSONObject().also { out ->
            val coverUri = node.optString("coverUri").takeIf { it.isNotBlank() }
            val ogImage = node.optString("ogImage").takeIf { it.isNotBlank() }
            val trackId = node.optString("trackId").ifBlank { node.optString("realId") }
            val replacement = trackId.let { clean[it] } ?: coverUri?.let { clean[it.substringBefore(':')] }
            node.keys().forEach { key -> out.put(key, cleanCoversJson(node.opt(key), clean)) }
            if (replacement != null && (coverUri != null || ogImage != null || node.has("coverUri"))) {
                if (coverUri != null) out.put("coverUri", replacement)
                if (ogImage != null) out.put("ogImage", replacement)
            }
        }
        is JSONArray -> JSONArray().also { out ->
            for (i in 0 until node.length()) out.put(cleanCoversJson(node.opt(i), clean))
        }
        else -> node
    }
}

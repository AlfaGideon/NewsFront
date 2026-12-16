package com.newsfront.app.reader

import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Перевод статей на выбранный язык читателя.
 *
 * Направление: источник (определяется автоматически: ru / uk / en)
 * → язык читателя из настроек. Провайдеры перебираются по очереди
 * с проверкой ответа (ошибки вида «Please select two distinct languages»
 * отбрасываются):
 *  1. Google Translate (публичный endpoint, используется open-source
 *     проектами, например реализацией на github.com);
 *  2. LibreTranslate — полностью open-source переводчик
 *     (github.com/LibreTranslate/LibreTranslate), публичные инстансы;
 *  3. MyMemory — бесплатный API с корректной парой языков.
 */
object TranslationService {

    private enum class Kind { GOOGLE, LIBRE, MYMEMORY }

    private data class Provider(val kind: Kind, val endpoint: String)

    /** Порядок провайдеров; нерабочие инстансы отсеиваются CI-проверкой. */
    private val PROVIDERS = listOf(
        Provider(Kind.GOOGLE, "https://translate.googleapis.com/translate_a/single"),
        Provider(Kind.GOOGLE, "https://translate.google.com/translate_a/single"),
        Provider(Kind.LIBRE, "https://translate.terraprint.co"),
        Provider(Kind.LIBRE, "https://lt.vern.cc"),
        Provider(Kind.MYMEMORY, "https://api.mymemory.translated.net")
    )

    private val ERROR_MARKERS = listOf(
        "please select two distinct",
        "mymemory warning",
        "you used all available",
        "quota exceeded",
        "invalid language pair",
        "api key",
        "rate limit",
        "unauthorized"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /**
     * «Карантин» провайдеров: если провайдер ответил ошибкой или
     * недоступен, он пропускается 10 минут — не тратим время
     * на каждый абзац.
     */
    private val cooldowns = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val COOLDOWN_MS = 10L * 60 * 1000

    // --- Языки ---

    /** Определяет язык текста: uk / ru / en. */
    fun detectLang(text: String): String {
        val sample = text.take(800)
        var cyrillic = 0
        var latin = 0
        var ukSigns = 0
        for (ch in sample) {
            when {
                // Буквы украинского, НЕ входящие в диапазон А..я (і,ї,є,ґ)
                ch in "іїєґІЇЄҐ" -> {
                    cyrillic++
                    ukSigns++
                }
                ch in 'А'..'я' || ch == 'ё' || ch == 'Ё' -> cyrillic++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        val letters = cyrillic + latin
        if (letters == 0) return "en"
        return when {
            cyrillic * 100 / letters >= 30 && ukSigns >= 2 -> "uk"
            cyrillic * 100 / letters >= 30 -> "ru"
            else -> "en"
        }
    }

    /** Человекочитаемая подпись кнопки перевода для языка читателя. */
    fun readerLangLabel(lang: String): String = when (lang) {
        "ru" -> "На рус."
        "uk" -> "На укр."
        else -> "На англ."
    }

    // --- Перевод ---

    /**
     * Перевод одного абзаца: [src] → [target].
     * Бросает IOException, если все провайдеры не смогли.
     */
    suspend fun translateParagraph(text: String, src: String, target: String): String =
        withContext(Dispatchers.IO) {
            if (src == target || text.isBlank()) return@withContext text
            var lastError: Exception = IOException("нет доступных провайдеров")
            val now = System.currentTimeMillis()
            for (provider in PROVIDERS) {
                val key = provider.endpoint
                val until = cooldowns[key]
                if (until != null && until > now) continue
                try {
                    val out = when (provider.kind) {
                        Kind.GOOGLE -> viaGoogle(provider.endpoint, text, src, target)
                        Kind.LIBRE -> viaLibre(provider.endpoint, text, src, target)
                        Kind.MYMEMORY -> viaMyMemory(provider.endpoint, text, src, target)
                    }
                    if (isPlausible(out)) {
                        cooldowns.remove(key)
                        return@withContext out
                    }
                    lastError = IOException("негодный ответ провайдера")
                    cooldowns[key] = System.currentTimeMillis() + COOLDOWN_MS
                } catch (e: Exception) {
                    lastError = e
                    cooldowns[key] = System.currentTimeMillis() + COOLDOWN_MS
                }
            }
            throw lastError
        }

    /** Последовательный перевод абзацев с прогрессом. */
    suspend fun translateAll(
        paragraphs: List<String>,
        src: String,
        target: String,
        onProgress: suspend (index: Int, translated: String) -> Unit
    ) {
        paragraphs.forEachIndexed { i, p ->
            if (p.isBlank()) {
                onProgress(i, p)
                return@forEachIndexed
            }
            onProgress(i, translateParagraph(p, src, target))
            delay(100)
        }
    }

    // --- Провайдеры ---

    private fun viaGoogle(endpoint: String, q: String, sl: String, tl: String): String {
        val url = endpoint +
            "?client=gtx&sl=$sl&tl=$tl&dt=t&q=" + URLEncoder.encode(q, "UTF-8")
        val body = executeGet(url)
        val arr = JSONArray(body)
        val outer = arr.getJSONArray(0)
        val sb = StringBuilder()
        for (i in 0 until outer.length()) {
            val piece = outer.getJSONArray(i).optString(0, "")
            if (piece.isNotEmpty()) sb.append(piece)
        }
        return sb.toString().trim()
    }

    private fun viaLibre(base: String, q: String, sl: String, tl: String): String {
        val json = JSONObject()
            .put("q", q)
            .put("source", sl)
            .put("target", tl)
            .put("format", "text")
            .toString()
        val request = Request.Builder()
            .url(base.trimEnd('/') + "/translate")
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body?.string() ?: throw IOException("пустой ответ")
            val obj = JSONObject(body)
            if (obj.has("error")) throw IOException(obj.optString("error").take(60))
            return obj.optString("translatedText", "").trim()
        }
    }

    private fun viaMyMemory(base: String, q: String, sl: String, tl: String): String {
        val url = base + "/get?q=" + URLEncoder.encode(q, "UTF-8") +
            "&langpair=$sl|$tl"
        val body = executeGet(url)
        val json = JSONObject(body)
        return json.optJSONObject("responseData")
            ?.optString("translatedText", "")?.trim() ?: ""
    }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("пустой ответ")
        }
    }

    /** Ответ не похож на текст перевода (ошибка API и т.п.). */
    private fun isPlausible(out: String): Boolean {
        if (out.isBlank()) return false
        val low = out.lowercase()
        return !ERROR_MARKERS.any { low.contains(it) }
    }

    /** Короткое описание ошибки для UI. */
    fun describeError(e: Exception): String = when (e) {
        is SocketTimeoutException -> "таймаут"
        is UnknownHostException -> "нет доступа к сети"
        is SSLException -> "ошибка SSL"
        is IOException -> e.message?.take(40) ?: "ошибка сети"
        else -> "ошибка перевода"
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 12) NewsFront/1.0 (+rss-reader)"
}

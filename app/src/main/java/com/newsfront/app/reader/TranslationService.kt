package com.newsfront.app.reader

import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Перевод абзацев статьи.
 *
 * Основной канал — публичный endpoint translate.googleapis.com (без ключа),
 * запасной — MyMemory. Текст отправляется по абзацам, чтобы не
 * превышать лимиты длины запроса.
 */
object TranslationService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Целевой язык: для кириллического текста — английский, иначе — русский. */
    fun targetFor(text: String): String =
        if (isMostlyCyrillic(text)) "en" else "ru"

    fun targetLabel(target: String): String =
        if (target == "ru") "На рус." else "На англ."

    fun isMostlyCyrillic(text: String): Boolean {
        val sample = text.take(600)
        var letters = 0
        var cyrillic = 0
        for (ch in sample) {
            if (ch.isLetter()) {
                letters++
                if (ch in 'А'..'я' || ch == 'ё' || ch == 'Ё') cyrillic++
            }
        }
        return letters > 0 && cyrillic * 100 / letters >= 30
    }

    /** Перевод одного абзаца. Бросает IOException при полном отказе каналов. */
    suspend fun translateParagraph(text: String, target: String): String =
        withContext(Dispatchers.IO) {
            try {
                viaGoogle(text, target)
            } catch (e: Exception) {
                try {
                    viaMyMemory(text, target)
                } catch (e2: Exception) {
                    val cause = e2 as? IOException ?: e as? IOException
                    throw cause ?: IOException("перевод недоступен")
                }
            }
        }

    /** Последовательный перевод списка абзацев с паузой между запросами. */
    suspend fun translateAll(
        paragraphs: List<String>,
        target: String,
        onProgress: suspend (index: Int, translated: String) -> Unit
    ) {
        paragraphs.forEachIndexed { i, p ->
            if (p.isBlank()) {
                onProgress(i, p)
                return@forEachIndexed
            }
            onProgress(i, translateParagraph(p, target))
            delay(120)
        }
    }

    private fun viaGoogle(q: String, tl: String): String {
        val url = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=$tl&dt=t&q=" +
            URLEncoder.encode(q, "UTF-8")
        val body = execute(url)
        val arr = JSONArray(body)
        val outer = arr.getJSONArray(0)
        val sb = StringBuilder()
        for (i in 0 until outer.length()) {
            val piece = outer.getJSONArray(i).optString(0, "")
            if (piece.isNotEmpty()) sb.append(piece)
        }
        val out = sb.toString().trim()
        if (out.isEmpty()) throw IOException("пустой ответ перевода")
        return out
    }

    private fun viaMyMemory(q: String, tl: String): String {
        val sl = if (tl == "ru") "ru" else "en"
        val url = "https://api.mymemory.translated.net/get?q=" +
            URLEncoder.encode(q, "UTF-8") + "&langpair=$sl|$tl"
        val body = execute(url)
        val json = org.json.JSONObject(body)
        val out = json.optJSONObject("responseData")?.optString("translatedText", "")
            ?: ""
        if (out.isEmpty()) throw IOException("пустой ответ перевода")
        return out
    }

    private fun execute(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 12) NewsFront/1.0")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("empty body")
        }
    }

    /** Короткое описание ошибки сети для UI. */
    fun describeError(e: Exception): String = when (e) {
        is SocketTimeoutException -> "таймаут"
        is UnknownHostException -> "нет доступа к сети"
        is SSLException -> "ошибка SSL"
        is IOException -> e.message?.take(40) ?: "ошибка сети"
        else -> "ошибка перевода"
    }
}

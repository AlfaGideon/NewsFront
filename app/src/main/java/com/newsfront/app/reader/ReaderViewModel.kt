package com.newsfront.app.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.newsfront.app.data.SettingsStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Состояние внутреннего читалки статьи. */
data class ReaderState(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    val sourceName: String = "",
    val publishedAt: Long = 0,
    val originLabel: String = "",
    val tensionPercent: Int = 0,
    /** Абзацы, которые сейчас показаны (оригинал или перевод). */
    val shown: List<String> = emptyList(),
    val note: String? = null,
    /** Есть ли готовый перевод. */
    val translated: Boolean = false,
    val translating: Boolean = false,
    val translateProgress: Int = 0,
    val translateTotal: Int = 0,
    val showTranslation: Boolean = false,
    /** Язык читателя (куда переводим) и язык статьи. */
    val readerLang: String = "ru",
    val sourceLang: String = "en",
    /** Можно ли переводить (язык статьи ≠ языку читателя). */
    val canTranslate: Boolean = false,
    val errorToast: String? = null
)

/**
 * Логика читалки: загрузка полного текста, автоперевод на язык
 * читателя (если включён в настройках) и ручное переключение.
 */
class ReaderViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = SettingsStore(app)

    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private var originals: List<String> = emptyList()
    private var translated: List<String> = emptyList()
    private var translateJob: Job? = null

    fun load(
        title: String,
        link: String,
        snippet: String,
        sourceName: String,
        publishedAt: Long,
        originLabel: String,
        tensionPercent: Int
    ) {
        if (_state.value.title.isNotEmpty()) return // уже загружено (поворот экрана)

        val readerLang = settings.readerLang
        _state.value = _state.value.copy(
            title = title, sourceName = sourceName, publishedAt = publishedAt,
            originLabel = originLabel, tensionPercent = tensionPercent,
            loading = true, error = null, readerLang = readerLang
        )

        viewModelScope.launch {
            try {
                val loaded = ArticleLoader.load(link, snippet)
                originals = loaded.paragraphs
                onOriginalsReady(loaded.note)
            } catch (e: Exception) {
                val fallback = splitFallback(snippet)
                originals = fallback
                _state.value = _state.value.copy(
                    note = if (fallback.isNotEmpty()) {
                        "Страница недоступна — показано описание из ленты."
                    } else null,
                    // Это ошибка ЗАГРУЗКИ текста, а не перевода —
                    // подпись должна быть честной.
                    error = if (fallback.isEmpty()) {
                        "текст статьи недоступен" + shortCause(e)
                    } else null
                )
                onOriginalsReady(null)
            }
        }
    }

    private fun onOriginalsReady(note: String?) {
        val fullText = (_state.value.title + " " + originals.joinToString(" ")).trim()
        val sourceLang = TranslationService.detectLang(fullText)
        val readerLang = settings.readerLang
        val canTranslate = sourceLang != readerLang && originals.isNotEmpty()

        _state.value = _state.value.copy(
            loading = false,
            shown = originals,
            note = note ?: _state.value.note,
            sourceLang = sourceLang,
            readerLang = readerLang,
            canTranslate = canTranslate
        )

        // Автоперевод: если включён в настройках и язык статьи отличается.
        if (canTranslate && settings.autoTranslate) {
            startTranslation()
        }
    }

    /** Кнопка в тулбаре: отмена перевода / переключение / запуск. */
    fun toggleTranslate() {
        val s = _state.value
        if (s.translating) {
            translateJob?.cancel()
            _state.value = s.copy(translating = false, translateProgress = 0)
            return
        }
        if (s.translated) {
            _state.value = s.copy(
                showTranslation = !s.showTranslation,
                shown = if (!s.showTranslation) translated else originals
            )
            return
        }
        startTranslation()
    }

    private fun startTranslation() {
        val s = _state.value
        if (!s.canTranslate || originals.isEmpty()) return

        translated = originals
        translateJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                translating = true, translateProgress = 0,
                translateTotal = originals.size, errorToast = null
            )
            try {
                TranslationService.translateAll(
                    originals, s.sourceLang, s.readerLang
                ) { idx, text ->
                    translated = translated.toMutableList().also { it[idx] = text }
                    _state.value = _state.value.copy(
                        translateProgress = idx + 1,
                        shown = translated
                    )
                }
                _state.value = _state.value.copy(
                    translating = false, translated = true, showTranslation = true,
                    shown = translated, translateProgress = originals.size
                )
            } catch (e: Exception) {
                val done = translated.zip(originals).count { (t, o) -> t != o }
                _state.value = _state.value.copy(
                    translating = false,
                    translated = done > 0,
                    showTranslation = done > 0,
                    shown = if (done > 0) {
                        translated.take(done) + originals.drop(done)
                    } else originals,
                    errorToast = "Перевод недоступен: " +
                        TranslationService.describeError(e)
                )
            }
        }
    }

    fun toastShown() {
        _state.value = _state.value.copy(errorToast = null)
    }

    private fun splitFallback(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+|[\\r\\n]+"))
            .map { it.trim() }
            .filter { it.length >= 30 }
            .ifEmpty { if (text.isNotBlank()) listOf(text) else emptyList() }

    /** Короткая причина сбоя загрузки для строки ошибки. */
    private fun shortCause(e: Exception): String {
        val cause = when (e) {
            is java.net.SocketTimeoutException -> "таймаут"
            is java.net.UnknownHostException -> "нет доступа к сети"
            is javax.net.ssl.SSLException -> "ошибка SSL"
            is java.io.IOException -> e.message?.take(30) ?: "ошибка сети"
            else -> e.message?.take(40) ?: ""
        }
        return if (cause.isBlank()) "" else " ($cause)"
    }
}

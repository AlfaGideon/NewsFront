package com.newsfront.app.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    /** Прогресс перевода: сколько абзацев уже переведено. */
    val translateProgress: Int = 0,
    val translateTotal: Int = 0,
    val showTranslation: Boolean = false,
    val targetLang: String = "ru",
    val errorToast: String? = null
)

class ReaderViewModel : ViewModel() {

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

        _state.value = _state.value.copy(
            title = title, sourceName = sourceName, publishedAt = publishedAt,
            originLabel = originLabel, tensionPercent = tensionPercent,
            loading = true, error = null
        )
        val target = TranslationService.targetFor("$title $snippet")
        _state.value = _state.value.copy(targetLang = target)

        viewModelScope.launch {
            try {
                val loaded = ArticleLoader.load(link, snippet)
                originals = loaded.paragraphs
                _state.value = _state.value.copy(
                    loading = false,
                    shown = originals,
                    note = loaded.note
                )
            } catch (e: Exception) {
                val fallback = splitFallback(snippet)
                originals = fallback
                _state.value = _state.value.copy(
                    loading = false,
                    shown = fallback,
                    note = if (fallback.isNotEmpty()) {
                        "Страница недоступна — показано описание из ленты."
                    } else null,
                    error = if (fallback.isEmpty()) describe(e) else null
                )
            }
        }
    }

    /** Включает/выключает перевод; повторное нажатие во время перевода отменяет. */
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
        if (originals.isEmpty()) return

        translated = originals
        translateJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                translating = true, translateProgress = 0,
                translateTotal = originals.size, errorToast = null
            )
            try {
                TranslationService.translateAll(originals, s.targetLang) { idx, text ->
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
                    shown = if (done > 0) translated.take(done) + originals.drop(done)
                    else originals,
                    errorToast = "Перевод не удался: ${TranslationService.describeError(e)}"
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

    private fun describe(e: Exception): String =
        TranslationService.describeError(e)
}

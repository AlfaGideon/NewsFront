package com.newsfront.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.newsfront.app.analysis.Assessment
import com.newsfront.app.analysis.TensionAnalyzer
import com.newsfront.app.data.Article
import com.newsfront.app.data.NewsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Состояние экранов ленты и оценки. */
data class FeedUiState(
    val loading: Boolean = false,
    val articles: List<Article> = emptyList(),
    /** id источника → причина ошибки. */
    val failedSources: Map<String, String> = emptyMap(),
    val updatedAt: Long = 0,
    val error: String? = null,
    val assessed: Assessment? = null
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = NewsRepository.getInstance(app)

    private val _state = MutableStateFlow(FeedUiState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    init {
        // Показываем кэш сразу, затем обновляем в фоне.
        val cached = repo.loadCached()
        _state.value = FeedUiState(
            articles = cached,
            assessed = if (cached.isNotEmpty()) TensionAnalyzer.assess(cached) else null
        )
        refresh()
    }

    fun refresh() {
        if (_state.value.loading) return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val result = withContext(Dispatchers.IO) { repo.refresh() }
                _state.value = FeedUiState(
                    loading = false,
                    articles = result.articles,
                    failedSources = result.failedSources,
                    updatedAt = result.fetchedAt,
                    assessed = TensionAnalyzer.assess(result.articles, result.fetchedAt)
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = "Не удалось обновить: ${e.message ?: "сеть недоступна"}"
                )
            }
        }
    }
}

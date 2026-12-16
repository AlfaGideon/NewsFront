package com.newsfront.app.ui

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.ChipGroup
import com.newsfront.app.R
import com.newsfront.app.data.Origin
import com.newsfront.app.databinding.FragmentFeedBinding
import kotlinx.coroutines.launch

/** Экран «Лента»: фильтр по происхождению источника, обновление свайпом. */
class FeedFragment : Fragment(R.layout.fragment_feed) {

    private val viewModel: MainViewModel by activityViewModels()
    private var binding: FragmentFeedBinding? = null
    private val adapter = ArticleAdapter(onClick = { openInReader(it) })

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentFeedBinding.bind(view)
        binding = b

        b.recycler.layoutManager = LinearLayoutManager(requireContext())
        b.recycler.adapter = adapter

        b.swipe.setOnRefreshListener { viewModel.refresh() }

        b.chipGroup.setOnCheckedStateChangeListener { _, _ -> render() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render() }
            }
        }
    }

    private fun render() {
        val b = binding ?: return
        val state = viewModel.state.value
        val filter = when (b.chipGroup.checkedChipId) {
            R.id.chip_ru -> Origin.RU
            R.id.chip_ua -> Origin.UA
            R.id.chip_world -> Origin.WORLD
            else -> null
        }

        val list = if (filter == null) state.articles
        else state.articles.filter { it.origin == filter }

        adapter.submitList(list)

        b.swipe.isRefreshing = state.loading
        b.emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        b.emptyText.setText(
            when {
                state.error != null && state.articles.isEmpty() -> R.string.empty_error
                state.loading && state.articles.isEmpty() -> R.string.empty_loading
                else -> R.string.empty_feed
            }
        )

        val parts = mutableListOf<String>()
        if (state.updatedAt > 0) {
            val time = java.text.SimpleDateFormat(
                "dd.MM HH:mm", java.util.Locale.getDefault()
            ).format(java.util.Date(state.updatedAt))
            parts += getString(R.string.status_updated, time)
        }
        parts += getString(R.string.status_count, list.size)
        if (state.failedSources.isNotEmpty()) {
            val names = state.failedSources.keys.mapNotNull { id ->
                viewModelSourceName(id)
            }.take(3)
            val label = if (names.isNotEmpty()) names.joinToString(", ")
            else state.failedSources.size.toString()
            parts += getString(R.string.status_failed_detail, label)
        }
        if (state.error != null) parts += state.error
        b.statusText.text = parts.joinToString("  ·  ")
    }

    private fun viewModelSourceName(id: String): String? =
        com.newsfront.app.data.NewsRepository.getInstance(requireContext())
            .allSources().find { it.id == id }?.name

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

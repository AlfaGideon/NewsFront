package com.newsfront.app.reader

import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.appbar.MaterialToolbar
import com.newsfront.app.R
import com.newsfront.app.databinding.ActivityReaderBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Внутренний читалка: полный текст статьи загружается и показывается
 * прямо в приложении, без перехода на сторонний ресурс.
 * Есть перевод абзацев на русский/английский.
 */
class ReaderActivity : AppCompatActivity() {

    private val viewModel: ReaderViewModel by viewModels()
    private lateinit var binding: ActivityReaderBinding
    private var menuTranslate: android.view.MenuItem? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val toolbar: MaterialToolbar = binding.readerToolbar
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.inflateMenu(R.menu.menu_reader)
        menuTranslate = toolbar.menu.findItem(R.id.action_translate)
        menuTranslate?.setOnMenuItemClickListener {
            viewModel.toggleTranslate()
            true
        }

        val intent = intent
        viewModel.load(
            title = intent.getStringExtra(EXTRA_TITLE) ?: "",
            link = intent.getStringExtra(EXTRA_LINK) ?: "",
            snippet = intent.getStringExtra(EXTRA_SNIPPET) ?: "",
            sourceName = intent.getStringExtra(EXTRA_SOURCE) ?: "",
            publishedAt = intent.getLongExtra(EXTRA_PUBLISHED, 0L),
            originLabel = intent.getStringExtra(EXTRA_ORIGIN) ?: "",
            tensionPercent = intent.getIntExtra(EXTRA_TENSION, 0)
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: ReaderState) {
        val b = binding

        b.readerTitle.text = state.title
        val time = if (state.publishedAt > 0) {
            SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
                .format(Date(state.publishedAt))
        } else ""
        b.readerMeta.text = listOf(state.originLabel, state.sourceName, time)
            .filter { it.isNotEmpty() }
            .joinToString("  ·  ")

        b.progress.visibility =
            if (state.loading || state.translating) View.VISIBLE else View.GONE

        if (state.note != null) {
            b.readerNote.visibility = View.VISIBLE
            b.readerNote.text = state.note
        } else {
            b.readerNote.visibility = View.GONE
        }

        if (state.error != null) {
            b.readerError.visibility = View.VISIBLE
            b.readerError.text = state.error
        } else {
            b.readerError.visibility = View.GONE
        }

        renderParagraphs(state.shown)

        // Кнопка перевода в тулбаре
        menuTranslate?.let { item ->
            when {
                state.loading -> item.isVisible = false
                state.translating -> {
                    item.isVisible = true
                    item.title = getString(
                        R.string.translate_progress,
                        state.translateProgress, state.translateTotal
                    )
                }
                state.translated && state.showTranslation -> {
                    item.isVisible = true
                    item.title = getString(R.string.translate_original)
                }
                state.translated -> {
                    item.isVisible = true
                    item.title = getString(R.string.translate_toggle)
                }
                else -> {
                    item.isVisible = true
                    item.title = TranslationService.targetLabel(state.targetLang)
                }
            }
        }

        state.errorToast?.let {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
            viewModel.toastShown()
        }
    }

    private fun renderParagraphs(paragraphs: List<String>) {
        val container: LinearLayout = binding.content
        val headerCount = 4 // title, meta, note, error
        val existing = container.childCount - headerCount

        // Если размер совпадает — обновляем тексты на месте (сохраняем скролл).
        if (existing == paragraphs.size && existing > 0) {
            for (i in paragraphs.indices) {
                val tv = container.getChildAt(headerCount + i) as TextView
                if (tv.text?.toString() != paragraphs[i]) {
                    tv.text = paragraphs[i]
                }
            }
            return
        }

        while (container.childCount > headerCount) {
            container.removeViewAt(container.childCount - 1)
        }
        for (p in paragraphs) {
            val tv = TextView(this)
            tv.text = p
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            tv.lineSpacingExtra = 6f * resources.displayMetrics.density
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (12 * resources.displayMetrics.density).toInt()
            tv.layoutParams = lp
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                tv.justificationMode = TextView.JUSTIFICATION_MODE_INTER_WORD
            }
            container.addView(tv)
        }
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_LINK = "link"
        const val EXTRA_SNIPPET = "snippet"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_PUBLISHED = "published"
        const val EXTRA_ORIGIN = "origin"
        const val EXTRA_TENSION = "tension"
    }
}

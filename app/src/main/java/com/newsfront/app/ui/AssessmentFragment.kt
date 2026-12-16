package com.newsfront.app.ui

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.newsfront.app.R
import com.newsfront.app.data.Origin
import com.newsfront.app.databinding.FragmentAssessmentBinding
import kotlinx.coroutines.launch

/**
 * Экран «Оценка»: индекс напряжённости за 24 часа, динамика,
 * баланс источников и самые напряжённые материалы.
 */
class AssessmentFragment : Fragment(R.layout.fragment_assessment) {

    private val viewModel: MainViewModel by activityViewModels()
    private var binding: FragmentAssessmentBinding? = null
    private val topAdapter = ArticleAdapter(
        compact = true,
        onClick = { openInReader(it) }
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentAssessmentBinding.bind(view)
        binding = b

        b.topList.layoutManager = LinearLayoutManager(requireContext())
        b.topList.adapter = topAdapter
        b.topList.isNestedScrollingEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render() }
            }
        }
    }

    private fun render() {
        val b = binding ?: return
        val assessment = viewModel.state.value.assessed

        if (assessment == null) {
            b.indexValue.text = "—"
            b.levelLabel.text = getString(R.string.assessment_waiting)
            b.totalLabel.text = ""
            b.trendView.setValues(emptyList())
            topAdapter.submitList(emptyList())
            return
        }

        b.indexValue.text = assessment.index.toString()
        b.levelLabel.text = assessment.level.label
        val levelColor = when (assessment.index) {
            in 0..34 -> 0xFF2E7D32.toInt()
            in 35..59 -> 0xFFEF6C00.toInt()
            else -> 0xFFC62828.toInt()
        }
        b.indexValue.setTextColor(levelColor)
        b.levelLabel.setTextColor(levelColor)

        b.totalLabel.text = getString(R.string.assessment_total, assessment.total24h)
        b.trendView.setValues(assessment.trend)

        // Баланс источников
        val total = assessment.originCounts.values.sum().coerceAtLeast(1)
        bindBalance(b.rowRu, Origin.RU, assessment.originCounts[Origin.RU] ?: 0, total)
        bindBalance(b.rowUa, Origin.UA, assessment.originCounts[Origin.UA] ?: 0, total)
        bindBalance(
            b.rowWorld, Origin.WORLD,
            assessment.originCounts[Origin.WORLD] ?: 0, total
        )

        topAdapter.submitList(assessment.topArticles)
    }

    private fun bindBalance(
        row: com.newsfront.app.databinding.RowBalanceBinding,
        origin: Origin,
        count: Int,
        total: Int
    ) {
        val pct = count * 100 / total
        row.label.text = origin.label
        row.percent.text = getString(R.string.balance_percent, count, pct)
        row.progress.progress = pct
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

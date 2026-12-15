package com.newsfront.app.ui

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.newsfront.app.R
import com.newsfront.app.data.Origin
import com.newsfront.app.data.SettingsStore
import com.newsfront.app.data.SourceDef
import com.newsfront.app.databinding.FragmentSourcesBinding
import com.newsfront.app.work.WorkScheduler
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Экран «Источники»: включение/выключение лент, добавление своих RSS,
 * ключевые слова, интервал обновления и уведомления.
 */
class SourcesFragment : Fragment(R.layout.fragment_sources) {

    private val viewModel: MainViewModel by activityViewModels()
    private var binding: FragmentSourcesBinding? = null
    private lateinit var settings: SettingsStore

    private lateinit var defaultAdapter: SourceAdapter
    private lateinit var customAdapter: SourceAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentSourcesBinding.bind(view)
        binding = b
        settings = SettingsStore(requireContext())

        defaultAdapter = SourceAdapter(onToggle = ::toggleSource)
        customAdapter = SourceAdapter(onToggle = ::toggleSource, onLongClick = ::confirmRemove)

        b.recyclerDefaults.layoutManager = LinearLayoutManager(requireContext())
        b.recyclerDefaults.adapter = defaultAdapter
        b.recyclerDefaults.isNestedScrollingEnabled = false

        b.recyclerCustom.layoutManager = LinearLayoutManager(requireContext())
        b.recyclerCustom.adapter = customAdapter
        b.recyclerCustom.isNestedScrollingEnabled = false

        b.addSourceButton.setOnClickListener { showAddDialog() }
        b.keywordsRow.setOnClickListener { showKeywordsDialog() }
        b.intervalRow.setOnClickListener { showIntervalDialog() }
        b.refreshNowButton.setOnClickListener {
            viewModel.refresh()
            Toast.makeText(requireContext(), R.string.refresh_started, Toast.LENGTH_SHORT).show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun allSources(): List<SourceDef> =
        com.newsfront.app.data.NewsRepository.getInstance(requireContext()).allSources()

    private fun render() {
        val b = binding ?: return
        val all = allSources()
        val enabled = settings.enabledSourceIds(all)
        val failed = viewModel.state.value.failedSourceIds

        val defaults = all.filter { !it.custom }
        val customs = all.filter { it.custom }

        defaultAdapter.submitList(
            defaults.map { SourceAdapter.Item(it, it.id in enabled, it.id in failed) }
        )
        customAdapter.submitList(
            customs.map { SourceAdapter.Item(it, it.id in enabled, it.id in failed) }
        )

        b.customHint.visibility = if (customs.isEmpty()) View.VISIBLE else View.GONE

        b.keywordsValue.text = settings.keywordsCsv
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }
            .let { if (it.size <= 4) it.joinToString(", ") else it.take(4).joinToString(", ") + " …" }

        b.intervalValue.text = when (settings.refreshIntervalMinutes) {
            15 -> getString(R.string.interval_15)
            30 -> getString(R.string.interval_30)
            60 -> getString(R.string.interval_60)
            else -> getString(R.string.interval_180)
        }

        b.notificationsSwitch.setOnCheckedChangeListener(null)
        b.notificationsSwitch.isChecked = settings.notificationsEnabled
        b.notificationsSwitch.setOnCheckedChangeListener { _, checked ->
            settings.notificationsEnabled = checked
        }
    }

    private fun toggleSource(source: SourceDef, enabled: Boolean) {
        val all = allSources()
        val current = settings.enabledSourceIds(all).toMutableSet()
        if (enabled) current.add(source.id) else current.remove(source.id)
        settings.setEnabledSourceIds(current)
        render()
    }

    private fun confirmRemove(source: SourceDef) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remove_source_title)
            .setMessage(getString(R.string.remove_source_message, source.name))
            .setPositiveButton(R.string.remove) { _, _ ->
                settings.removeCustomSource(source.id)
                render()
                viewModel.refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddDialog() {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, 0, pad, 0)
        }
        val nameInput = EditText(requireContext()).apply { hint = getString(R.string.hint_source_name) }
        val urlInput = EditText(requireContext()).apply {
            hint = getString(R.string.hint_source_url)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val originGroup = RadioGroup(requireContext()).apply {
            orientation = RadioGroup.HORIZONTAL
            addRadio(R.string.filter_ru, Origin.RU, checked = true)
            addRadio(R.string.filter_ua, Origin.UA, checked = false)
            addRadio(R.string.filter_world, Origin.WORLD, checked = false)
        }
        container.addView(nameInput)
        container.addView(urlInput)
        container.addView(originGroup)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_source_title)
            .setView(container)
            .setPositiveButton(R.string.add) { _, _ ->
                val name = nameInput.text.toString().trim()
                val url = urlInput.text.toString().trim()
                val origin = when (originGroup.checkedRadioButtonId) {
                    R.id.radio_origin_ua -> Origin.UA
                    R.id.radio_origin_world -> Origin.WORLD
                    else -> Origin.RU
                }
                if (name.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
                    Toast.makeText(requireContext(), R.string.add_source_invalid, Toast.LENGTH_SHORT)
                        .show()
                    return@setPositiveButton
                }
                settings.addCustomSource(
                    SourceDef(
                        id = "custom_${UUID.randomUUID()}",
                        name = name,
                        origin = origin,
                        url = url,
                        custom = true
                    )
                )
                render()
                viewModel.refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun RadioGroup.addRadio(
        labelRes: Int,
        origin: Origin,
        checked: Boolean
    ) {
        val button = android.widget.RadioButton(requireContext()).apply {
            id = when (origin) {
                Origin.RU -> R.id.radio_origin_ru
                Origin.UA -> R.id.radio_origin_ua
                Origin.WORLD -> R.id.radio_origin_world
            }
            setText(labelRes)
            isChecked = checked
        }
        addView(button)
    }

    private fun showKeywordsDialog() {
        val input = EditText(requireContext()).apply {
            setText(settings.keywordsCsv)
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.keywords_title)
            .setMessage(R.string.keywords_message)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                settings.keywordsCsv = input.text.toString()
                render()
                viewModel.refresh()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showIntervalDialog() {
        val labels = arrayOf(
            getString(R.string.interval_15),
            getString(R.string.interval_30),
            getString(R.string.interval_60),
            getString(R.string.interval_180)
        )
        val values = intArrayOf(15, 30, 60, 180)
        val current = values.indexOf(settings.refreshIntervalMinutes).coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.interval_title)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                settings.refreshIntervalMinutes = values[which]
                WorkScheduler.schedule(requireContext(), values[which])
                render()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}

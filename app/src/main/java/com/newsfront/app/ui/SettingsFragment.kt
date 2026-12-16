package com.newsfront.app.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.newsfront.app.R
import com.newsfront.app.data.SettingsStore
import com.newsfront.app.databinding.FragmentSettingsBinding
import com.newsfront.app.work.WorkScheduler

/**
 * Раздел «Настройки»: язык читателя, автоперевод статей,
 * ключевые слова, интервал обновления и уведомления.
 */
class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private val viewModel: MainViewModel by activityViewModels()
    private var binding: FragmentSettingsBinding? = null
    private lateinit var settings: SettingsStore

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentSettingsBinding.bind(view)
        binding = b
        settings = SettingsStore(requireContext())

        b.readerLangRow.setOnClickListener { showLanguageDialog() }
        b.keywordsRow.setOnClickListener { showKeywordsDialog() }
        b.intervalRow.setOnClickListener { showIntervalDialog() }
        b.refreshNowButton.setOnClickListener {
            viewModel.refresh()
            Toast.makeText(requireContext(), R.string.refresh_started, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val b = binding ?: return

        b.readerLangValue.text = when (settings.readerLang) {
            "ru" -> getString(R.string.lang_ru)
            "uk" -> getString(R.string.lang_uk)
            else -> getString(R.string.lang_en)
        }

        b.autoTranslateSwitch.setOnCheckedChangeListener(null)
        b.autoTranslateSwitch.isChecked = settings.autoTranslate
        b.autoTranslateSwitch.setOnCheckedChangeListener { _, checked ->
            settings.autoTranslate = checked
        }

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

    private fun showLanguageDialog() {
        val labels = arrayOf(
            getString(R.string.lang_ru),
            getString(R.string.lang_uk),
            getString(R.string.lang_en)
        )
        val values = arrayOf("ru", "uk", "en")
        val current = values.indexOf(settings.readerLang).coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.reader_language)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                settings.readerLang = values[which]
                render()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showKeywordsDialog() {
        val input = android.widget.EditText(requireContext()).apply {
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

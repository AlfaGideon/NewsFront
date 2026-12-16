package com.newsfront.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.newsfront.app.R
import com.newsfront.app.data.Origin
import com.newsfront.app.data.SourceDef
import com.newsfront.app.databinding.ItemSourceBinding

/**
 * Список источников с переключателем вкл/выкл и статусом
 * последнего обновления (✓ доступен / ✗ ошибка).
 */
class SourceAdapter(
    private val onToggle: (SourceDef, Boolean) -> Unit,
    private val onLongClick: ((SourceDef) -> Unit)? = null
) : ListAdapter<SourceAdapter.Item, SourceAdapter.VH>(DIFF) {

    data class Item(
        val source: SourceDef,
        val enabled: Boolean,
        /** Краткая причина ошибки или null, если источник доступен. */
        val error: String? = null
    )

    class VH(val binding: ItemSourceBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemSourceBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        val ctx = b.root.context

        b.name.text = item.source.name
        b.originBadge.text = item.source.origin.short

        val (badgeBg, badgeFg) = when (item.source.origin) {
            Origin.RU -> Pair(0xFFF3E5F5.toInt(), 0xFF6A1B9A.toInt())
            Origin.UA -> Pair(0xFFE1F5FE.toInt(), 0xFF01579B.toInt())
            Origin.WORLD -> Pair(0xFFECEFF1.toInt(), 0xFF455A64.toInt())
        }
        (b.originBadge.background.mutate()).setTint(badgeBg)
        b.originBadge.setTextColor(badgeFg)

        b.status.text = when {
            item.error != null -> ctx.getString(R.string.source_error_detail, item.error)
            item.enabled -> ctx.getString(R.string.source_status_ok)
            else -> ctx.getString(R.string.source_status_off)
        }
        b.status.setTextColor(
            when {
                item.error != null -> 0xFFC62828.toInt()
                item.enabled -> 0xFF2E7D32.toInt()
                else -> 0xFF9E9E9E.toInt()
            }
        )

        b.switchView.setOnCheckedChangeListener(null)
        b.switchView.isChecked = item.enabled
        b.switchView.setOnCheckedChangeListener { _, checked -> onToggle(item.source, checked) }

        b.root.setOnLongClickListener {
            if (item.source.custom && onLongClick != null) {
                onLongClick?.invoke(item.source)
                true
            } else {
                false
            }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Item>() {
            override fun areItemsTheSame(a: Item, b: Item) = a.source.id == b.source.id
            override fun areContentsTheSame(a: Item, b: Item) = a == b
        }
    }
}

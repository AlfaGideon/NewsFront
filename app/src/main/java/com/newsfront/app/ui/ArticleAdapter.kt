package com.newsfront.app.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.newsfront.app.R
import com.newsfront.app.data.Article
import com.newsfront.app.data.Origin
import com.newsfront.app.databinding.ItemArticleBinding

/**
 * Список новостных материалов с оценкой напряжённости.
 * По умолчанию клик открывает статью во внутреннем читалке;
 * если [onClick] не задан — ссылка открывается во внешнем браузере.
 */
class ArticleAdapter(
    private val compact: Boolean = false,
    private val onClick: ((Article) -> Unit)? = null
) : ListAdapter<Article, ArticleAdapter.VH>(DIFF) {

    class VH(val binding: ItemArticleBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemArticleBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val article = getItem(position)
        val ctx = holder.binding.root.context
        val b = holder.binding

        // Бейдж происхождения источника
        b.badge.text = article.origin.short
        val (badgeBg, badgeFg) = when (article.origin) {
            Origin.RU -> Pair(0xFFF3E5F5.toInt(), 0xFF6A1B9A.toInt())
            Origin.UA -> Pair(0xFFE1F5FE.toInt(), 0xFF01579B.toInt())
            Origin.WORLD -> Pair(0xFFECEFF1.toInt(), 0xFF455A64.toInt())
        }
        (b.badge.background.mutate()).setTint(badgeBg)
        b.badge.setTextColor(badgeFg)

        b.meta.text = ctx.getString(
            R.string.meta_line,
            article.sourceName,
            android.text.format.DateUtils.getRelativeTimeSpanString(
                article.publishedAt,
                System.currentTimeMillis(),
                android.text.format.DateUtils.MINUTE_IN_MILLIS
            )
        )

        b.title.text = article.title
        if (article.snippet.isBlank()) {
            b.snippet.visibility = android.view.View.GONE
        } else {
            b.snippet.visibility = android.view.View.VISIBLE
            b.snippet.text = article.snippet
        }

        // Пилюля напряжённости
        val pct = (article.tension * 100).toInt()
        b.tensionPill.text = ctx.getString(R.string.tension_percent, pct)
        val (pillBg, pillFg) = when {
            article.tension < 0.35 -> Pair(0xFFE8F5E9.toInt(), 0xFF2E7D32.toInt())
            article.tension < 0.55 -> Pair(0xFFFFF3E0.toInt(), 0xFFEF6C00.toInt())
            else -> Pair(0xFFFFEBEE.toInt(), 0xFFC62828.toInt())
        }
        (b.tensionPill.background.mutate()).setTint(pillBg)
        b.tensionPill.setTextColor(pillFg)

        holder.itemView.setOnClickListener {
            val handler = onClick
            if (handler != null) {
                handler(article)
            } else {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(article.link))
                    it.context.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(it.context, R.string.open_link_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Article>() {
            override fun areItemsTheSame(a: Article, b: Article) = a.id == b.id
            override fun areContentsTheSame(a: Article, b: Article) = a == b
        }
    }
}

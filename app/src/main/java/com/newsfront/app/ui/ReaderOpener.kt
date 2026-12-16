package com.newsfront.app.ui

import android.content.Intent
import androidx.fragment.app.Fragment
import com.newsfront.app.data.Article
import com.newsfront.app.reader.ReaderActivity

/** Открывает материал во внутреннем читалке приложения. */
fun Fragment.openInReader(article: Article) {
    val intent = Intent(requireContext(), ReaderActivity::class.java).apply {
        putExtra(ReaderActivity.EXTRA_TITLE, article.title)
        putExtra(ReaderActivity.EXTRA_LINK, article.link)
        putExtra(ReaderActivity.EXTRA_SNIPPET, article.snippet)
        putExtra(ReaderActivity.EXTRA_SOURCE, article.sourceName)
        putExtra(ReaderActivity.EXTRA_PUBLISHED, article.publishedAt)
        putExtra(ReaderActivity.EXTRA_ORIGIN, article.origin.label)
        putExtra(ReaderActivity.EXTRA_TENSION, (article.tension * 100).toInt())
    }
    startActivity(intent)
}

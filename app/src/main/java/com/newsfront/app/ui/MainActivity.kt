package com.newsfront.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.newsfront.app.R
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var toolbar: MaterialToolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        toolbar = findViewById(R.id.toolbar)
        toolbar.title = getString(R.string.app_name)

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_nav)
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_feed, R.id.nav_assessment,
                R.id.nav_sources, R.id.nav_settings -> {
                    selectFragment(item.itemId)
                    true
                }
                else -> false
            }
        }
        bottomNav.setOnItemReselectedListener { /* без действия */ }

        if (savedInstanceState == null) {
            bottomNav.selectedItemId = R.id.nav_feed
        } else {
            selectFragment(bottomNav.selectedItemId)
        }

        requestNotificationPermissionIfNeeded()
        observeState()
    }

    private fun selectFragment(id: Int) {
        val tag = "nav_$id"
        val tx = supportFragmentManager.beginTransaction()
        supportFragmentManager.fragments.forEach { tx.hide(it) }
        val existing = supportFragmentManager.findFragmentByTag(tag)
        if (existing != null) {
            tx.show(existing)
        } else {
            tx.add(R.id.container, createFragment(id), tag)
        }
        tx.commit()
    }

    private fun createFragment(id: Int): Fragment = when (id) {
        R.id.nav_assessment -> AssessmentFragment()
        R.id.nav_sources -> SourcesFragment()
        R.id.nav_settings -> SettingsFragment()
        else -> FeedFragment()
    }

    private fun observeState() {
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { s ->
                    toolbar.subtitle = when {
                        s.updatedAt > 0 ->
                            "Индекс: ${s.assessed?.index ?: 0} · обновлено " +
                                timeFormat.format(Date(s.updatedAt))
                        s.loading -> "Обновление…"
                        else -> "Ожидание обновления…"
                    }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS
            )
        }
    }

    companion object {
        private const val REQUEST_NOTIFICATIONS = 1001
    }
}

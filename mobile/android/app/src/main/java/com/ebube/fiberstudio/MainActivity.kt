package com.ebube.fiberstudio

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val padding = resources.getDimensionPixelSize(R.dimen.screen_padding)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padding, padding, padding, padding)
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(
                padding + safeInsets.left,
                padding + safeInsets.top,
                padding + safeInsets.right,
                padding + safeInsets.bottom,
            )
            insets
        }

        val titleView = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
        }

        val versionView = TextView(this).apply {
            text = "fiber_version(): ${FiberNative.version()}"
            textSize = 16f
            setPadding(0, padding / 2, 0, 0)
        }

        root.addView(titleView)
        root.addView(versionView)
        setContentView(root)
    }
}

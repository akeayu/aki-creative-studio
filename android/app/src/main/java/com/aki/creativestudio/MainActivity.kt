package com.aki.creativestudio

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Minimal application entry point for the DQ2 Android integration baseline.
 * Creative editing features are intentionally outside this qualification workstream.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(Color.rgb(10, 14, 24))
        }

        val title = TextView(this).apply {
            text = "AKI CREATIVE STUDIO"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "AKI CREATIVE STUDIO"
        }

        val subtitle = TextView(this).apply {
            text = "Android qualification foundation"
            textSize = 14f
            setTextColor(Color.rgb(170, 184, 205))
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }

        val status = TextView(this).apply {
            text = "DQ2 scaffold · local-only · no provider connection"
            textSize = 12f
            setTextColor(Color.rgb(117, 210, 190))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(status)
        setContentView(root)
    }
}

package com.vishal.englishcoach

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var testResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(56), dp(20), dp(40))
        }
        setContentView(ScrollView(this).apply { addView(col) })

        col.addView(tv("English Coach", 28f, true))
        status = tv("", 15f, false)
        col.addView(status, lp(8))
        col.addView(tv("100% free - no account or key needed.", 13f, false), lp(4))

        col.addView(tv("1. Turn on the service", 18f, true), lp(28))
        col.addView(
            tv(
                "Tap the first button, open Installed apps > English Coach and switch it ON. " +
                    "If Android says \"Restricted setting\", tap the second button, then the three dots " +
                    "(top right) > Allow restricted settings, and try again.",
                14f, false
            ), lp(4)
        )
        col.addView(Button(this).apply {
            text = "Open Accessibility settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, lp(8))
        col.addView(Button(this).apply {
            text = "Open App info (allow restricted settings)"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }, lp(0))

        col.addView(tv("2. Test the connection", 18f, true), lp(28))
        col.addView(Button(this).apply {
            text = "Test"
            setOnClickListener { runTest() }
        }, lp(8))
        testResult = tv("", 14f, false)
        col.addView(testResult, lp(4))

        col.addView(Switch(this).apply {
            text = "Coach is active"
            textSize = 16f
            isChecked = Prefs.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setEnabled(this@MainActivity, on) }
        }, lp(28))
    }

    override fun onResume() {
        super.onResume()
        val on = serviceOn()
        status.text = if (on) "● Service is ON - start typing in any app"
        else "○ Service is OFF - follow step 1"
        status.setTextColor(if (on) Color.parseColor("#15803D") else Color.parseColor("#DC2626"))
    }

    private fun runTest() {
        testResult.text = "Testing..."
        Thread {
            val msg = try {
                val r = Checker.check("i has went to office yesterday and meet the client")
                if (r.fixes.isEmpty()) "Connected, but no fixes found."
                else "Working ✓ Found ${r.fixes.size} fixes, e.g. \"${r.fixes[0].original}\" -> \"${r.fixes[0].fixed}\""
            } catch (e: Exception) {
                "Failed: ${e.message}"
            }
            runOnUiThread { testResult.text = msg }
        }.start()
    }

    private fun serviceOn(): Boolean {
        val v = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return v.contains("$packageName/") && v.contains("CoachService")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(t: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(Color.parseColor("#111827"))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }
}

package com.vishal.englishcoach

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var keyBox: EditText
    private lateinit var modelBox: EditText
    private lateinit var toneBox: Spinner
    private lateinit var testResult: TextView
    private val tones = listOf("Natural", "Professional", "Friendly", "Concise")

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

        // 1. AI engine
        col.addView(tv("1. Free AI engine (recommended)", 18f, true), lp(24))
        col.addView(
            tv(
                "For the best corrections and rephrasing, add a free Groq key (no card needed): " +
                    "open the page below, sign in, tap API Keys > Create API Key, copy it and paste it here. " +
                    "Leave it empty to use the basic checker.",
                14f, false
            ), lp(4)
        )
        col.addView(Button(this).apply {
            text = "Open Groq key page"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))
            }
        }, lp(8))
        keyBox = EditText(this).apply {
            hint = "gsk_..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(Prefs.apiKey(this@MainActivity))
        }
        col.addView(keyBox, lp(4))
        col.addView(tv("AI model (leave as is unless it fails)", 13f, false), lp(12))
        modelBox = EditText(this).apply { setText(Prefs.model(this@MainActivity)) }
        col.addView(modelBox, lp(0))
        col.addView(tv("Rephrase style", 13f, false), lp(12))
        toneBox = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                tones
            )
            setSelection(tones.indexOf(Prefs.tone(this@MainActivity)).coerceAtLeast(0))
        }
        col.addView(toneBox, lp(0))
        col.addView(Button(this).apply {
            text = "Save"
            setOnClickListener {
                saveNow()
                Toast.makeText(this@MainActivity, "Saved", Toast.LENGTH_SHORT).show()
            }
        }, lp(8))

        // 2. accessibility
        col.addView(tv("2. Turn on the service", 18f, true), lp(28))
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

        // 3. test
        col.addView(tv("3. Test the connection", 18f, true), lp(28))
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
        else "○ Service is OFF - follow step 2"
        status.setTextColor(if (on) Color.parseColor("#15803D") else Color.parseColor("#DC2626"))
    }

    private fun saveNow() {
        Prefs.save(this, keyBox.text.toString(), modelBox.text.toString(), toneBox.selectedItem.toString())
    }

    private fun runTest() {
        saveNow()
        testResult.text = "Testing..."
        val ctx = this
        Thread {
            val msg = try {
                val t0 = System.currentTimeMillis()
                val r = Checker.check(
                    ctx,
                    "i has went to office yesterday and meet the client, he say he are interested"
                )
                val ms = System.currentTimeMillis() - t0
                buildString {
                    append("Engine: ${r.engine} (${ms} ms)\n")
                    r.note?.let { append("Note: $it\n") }
                    append("Fixes found: ${r.fixes.size}")
                    r.fixes.take(4).forEach { append("\n• ${it.original} -> ${it.fixed}") }
                    if (r.rephrased.isNotBlank()) append("\nRephrase: ${r.rephrased}")
                }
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

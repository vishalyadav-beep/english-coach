package com.vishal.englishcoach

import android.content.Context

object Prefs {
    const val DEFAULT_MODEL = "llama-3.3-70b-versatile"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences("coach", Context.MODE_PRIVATE)

    fun apiKey(c: Context): String = sp(c).getString("groq_key", "").orEmpty()
    fun model(c: Context): String =
        sp(c).getString("groq_model", DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }
    fun tone(c: Context): String = sp(c).getString("tone", "Natural").orEmpty()
    fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", true)

    fun save(c: Context, key: String, model: String, tone: String) {
        sp(c).edit()
            .putString("groq_key", key.trim())
            .putString("groq_model", model.trim())
            .putString("tone", tone)
            .apply()
    }

    fun setEnabled(c: Context, on: Boolean) {
        sp(c).edit().putBoolean("enabled", on).apply()
    }
}

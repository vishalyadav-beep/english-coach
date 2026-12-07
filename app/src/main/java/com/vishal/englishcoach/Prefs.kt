package com.vishal.englishcoach

import android.content.Context

object Prefs {
    const val DEFAULT_MODEL = "claude-haiku-5-5"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences("coach", Context.MODE_PRIVATE)

    fun apiKey(c: Context): String = sp(c).getString("key", "").orEmpty()
    fun model(c: Context): String =
        sp(c).getString("model", DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }
    fun tone(c: Context): String = sp(c).getString("tone", "Professional").orEmpty()
    fun enabled(c: Context): Boolean = sp(c).getBoolean("enabled", true)

    fun save(c: Context, key: String, model: String, tone: String) {
        sp(c).edit()
            .putString("key", key.trim())
            .putString("model", model.trim())
            .putString("tone", tone)
            .apply()
    }

    fun setEnabled(c: Context, on: Boolean) {
        sp(c).edit().putBoolean("enabled", on).apply()
    }
}

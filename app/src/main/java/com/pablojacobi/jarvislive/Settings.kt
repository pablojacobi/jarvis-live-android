package com.pablojacobi.jarvislive

import android.content.Context
import android.content.SharedPreferences

object Settings {
    const val PREFS = "jarvis_live"
    const val KEY_THRESHOLD = "threshold"
    const val KEY_COUNT = "detection_count"
    const val KEY_WINDOW = "sliding_window"
    const val DEFAULT_THRESHOLD = 0.97f
    const val DEFAULT_WINDOW = 5

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun threshold(context: Context): Float =
        prefs(context).getFloat(KEY_THRESHOLD, DEFAULT_THRESHOLD)

    fun setThreshold(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_THRESHOLD, value.coerceIn(0.05f, 0.999f)).apply()
    }

    fun windowSize(context: Context): Int =
        prefs(context).getInt(KEY_WINDOW, DEFAULT_WINDOW)

    fun count(context: Context): Int = prefs(context).getInt(KEY_COUNT, 0)

    @Synchronized
    fun incrementCount(context: Context): Int {
        val next = count(context) + 1
        prefs(context).edit().putInt(KEY_COUNT, next).apply()
        return next
    }

    @Synchronized
    fun resetCount(context: Context) {
        prefs(context).edit().putInt(KEY_COUNT, 0).apply()
    }
}

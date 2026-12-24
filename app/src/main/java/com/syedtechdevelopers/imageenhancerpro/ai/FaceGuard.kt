package com.syedtechdevelopers.imageenhancerpro.ai

import android.app.ActivityManager
import android.content.Context

/**
 * The face model needs about 1 GB of memory for a few seconds. On small phones Android may close the app
 * while it runs. This class skips it when memory is too low, and also when the app was closed during the
 * last try, so the next try always finishes (the whole photo is still enhanced, faces included).
 */
object FaceGuard {
    private fun prefs(c: Context) = c.getSharedPreferences("face_guard", Context.MODE_PRIVATE)

    fun allowed(c: Context): Boolean {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val m = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val closedLastTime = prefs(c).getBoolean("running", false)
        // One skipped run, then it may try again (the app could also have been closed by the user).
        if (closedLastTime) prefs(c).edit().putBoolean("running", false).commit()
        return decide(m.totalMem, m.availMem, m.lowMemory, closedLastTime)
    }

    fun decide(total: Long, available: Long, low: Boolean, closedLastTime: Boolean): Boolean = when {
        closedLastTime || low -> false
        total >= 3_400_000_000L -> available > 700_000_000L // 4 GB phones and up
        else -> available > 1_300_000_000L
    }

    fun begin(c: Context) { prefs(c).edit().putBoolean("running", true).commit() }
    fun end(c: Context) { prefs(c).edit().putBoolean("running", false).commit() }
}

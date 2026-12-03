package com.syedtechdevelopers.imageenhancerpro.data

import android.content.Context

/**
 * No daily limit: enhancing is unlimited. One rewarded ad is shown for every [EVERY] enhances
 * (on the 5th, 10th, 15th … enhance); all others start straight away.
 */
class AdSchedule(context: Context) {
    private val prefs = context.getSharedPreferences("ad_schedule", Context.MODE_PRIVATE)

    /** Enhances started so far. */
    var count: Int = prefs.getInt("count", 0); private set

    /** True when the next enhance needs an ad first. */
    val adDue: Boolean get() = isAdDue(count)

    fun counted() {
        count++
        prefs.edit().putInt("count", count).apply()
    }

    companion object {
        const val EVERY = 5
        fun isAdDue(done: Int): Boolean = (done + 1) % EVERY == 0
    }
}

package com.syedtechdevelopers.imageenhancerpro

import com.syedtechdevelopers.imageenhancerpro.data.AdSchedule
import org.junit.Assert.assertEquals
import org.junit.Test

class AdScheduleTest {
    @Test
    fun oneAdEveryFiveEnhances() {
        // done = enhances already made; the ad comes before the 5th, 10th, 15th …
        val due = (0 until 15).filter { AdSchedule.isAdDue(it) }
        assertEquals(listOf(4, 9, 14), due)
    }
}

package com.hospital.patientcaller.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AmbientNoiseRecorderTest {

    private fun timeMs(dayOfWeek: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 14) // Monday
            set(Calendar.DAY_OF_WEEK, dayOfWeek)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @Test
    fun `isWithinCaptureWindow accepts Mon-Fri in morning 0830-1130 and afternoon 1400-1600`() {
        assertTrue(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.MONDAY, 8, 30)))
        assertTrue(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.WEDNESDAY, 11, 29)))
        assertTrue(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.FRIDAY, 14, 0)))
        assertTrue(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.THURSDAY, 15, 59)))
    }

    @Test
    fun `isWithinCaptureWindow rejects outside hours and weekends`() {
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.MONDAY, 8, 29)))
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.MONDAY, 11, 30)))
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.TUESDAY, 13, 59)))
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.WEDNESDAY, 16, 0)))
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.SATURDAY, 9, 30)))
        assertFalse(AmbientNoiseRecorder.isWithinCaptureWindow(timeMs(Calendar.SUNDAY, 14, 30)))
    }
}

package com.example.bymevpn.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WinterCalendarPolicyTest {
    private val zone = TimeZone.getTimeZone("Europe/Madrid")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }.timeInMillis

    @Test
    fun startsAtLocalMidnight() {
        assertTrue(WinterCalendarPolicy.isNewYearCelebrationWindow(at(2027, 1, 1, 0, 0, 0), zone))
    }

    @Test
    fun includesLastSecondBeforeSix() {
        assertTrue(WinterCalendarPolicy.isNewYearCelebrationWindow(at(2027, 1, 1, 5, 59, 59), zone))
    }

    @Test
    fun stopsAtSixLocalTime() {
        val six = at(2027, 1, 1, 6, 0, 0)
        assertFalse(WinterCalendarPolicy.isNewYearCelebrationWindow(six, zone))
        assertTrue(WinterCalendarPolicy.isNewYearDay(six, zone))
    }

    @Test
    fun decemberThirtyFirstIsNotNewYearDay() {
        val beforeNewYear = at(2026, 12, 31, 23, 59, 59)
        assertFalse(WinterCalendarPolicy.isNewYearDay(beforeNewYear, zone))
        assertFalse(WinterCalendarPolicy.isNewYearCelebrationWindow(beforeNewYear, zone))
    }
}

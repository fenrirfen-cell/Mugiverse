package com.nuvio.app.voyage

import com.nuvio.app.readmode.MugiHeaderScroll
import kotlin.test.Test
import kotlin.test.assertEquals

class Round12CinemaTest {
    // 2026-12-16 = epoch day 20803 (a Wednesday)
    private val today = 20803L

    @Test
    fun civilDates() {
        assertEquals(Triple(1970, 1, 1), civilOf(0))
        assertEquals(Triple(2026, 12, 16), civilOf(today))
        assertEquals(Triple(2024, 2, 29), civilOf(19782))
    }

    @Test
    fun weekChartRunsMondayToSunday() {
        val monday = today - weekdayOf(today)
        val bars = periodChart(mapOf(monday to 30L, today to 15L, today - 10 to 99L), VoyageRange.WEEK, today)
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), bars.map { it.first })
        assertEquals(30L, bars[0].second)
        assertEquals(15L, bars[weekdayOf(today)].second)
        assertEquals(45L, bars.sumOf { it.second })
    }

    @Test
    fun monthChartByWeekOfThisMonthOnly() {
        val bars = periodChart(mapOf(today to 20L, today - 15 to 10L, today - 20 to 5L), VoyageRange.MONTH, today)
        assertEquals(listOf("1–7", "8–14", "15–21", "22–28", "29–31"), bars.map { it.first })
        assertEquals(20L, bars[2].second) // Dec 16
        assertEquals(10L, bars[0].second) // Dec 1
        assertEquals(30L, bars.sumOf { it.second }) // Nov 26 left out
    }

    @Test
    fun yearAndAllTime() {
        val y = periodChart(mapOf(today to 20L, today - 365 to 7L), VoyageRange.YEAR, today)
        assertEquals(12, y.size); assertEquals(20L, y[11].second); assertEquals(20L, y.sumOf { it.second })
        val a = periodChart(mapOf(today to 20L, today - 365 to 7L), VoyageRange.ALL, today)
        assertEquals(listOf("'25" to 7L, "'26" to 20L), a)
    }

    @Test
    fun snapDirectionIsTheWholeGesture() {
        // slow return to the top that ends with 2 px of finger-lift jitter: still toward the top
        assertEquals(true, MugiHeaderScroll.netDirection(MugiHeaderScroll.listPosition(0, 300), MugiHeaderScroll.listPosition(0, 120)))
        assertEquals(false, MugiHeaderScroll.netDirection(MugiHeaderScroll.listPosition(0, 40), MugiHeaderScroll.listPosition(0, 200)))
        assertEquals(null, MugiHeaderScroll.netDirection(MugiHeaderScroll.listPosition(0, 100), MugiHeaderScroll.listPosition(0, 104)))
        assertEquals(true, MugiHeaderScroll.netDirection(MugiHeaderScroll.listPosition(3, 10), MugiHeaderScroll.listPosition(0, 80)))
    }
}

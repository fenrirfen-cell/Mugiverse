package com.nuvio.app.features.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dec 26 (add-on rows slow): one stuck add-on must not hold up the others, and rows keep their order. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeRowQueueTest {
    /** Loads rows taking [times] ms each; returns each row's index and when it was handed over. */
    private suspend fun TestScope.shown(times: List<Long>, maxActive: Int = 12): List<Pair<Int, Long>> {
        val out = mutableListOf<Pair<Int, Long>>()
        loadRowsRolling(times.indices.toList(), window = 4, maxActive = maxActive, slowMs = 3_000, load = { i ->
            delay(times[i])
            if (times[i] == 777L) error("add-on failed")
            i
        }) { ready -> ready.forEach { out += it.first to currentTime } }
        return out
    }

    @Test fun oneStuckRowDoesNotHoldTheRestBack() = runTest {
        val rows = shown(listOf(500L, 60_000L) + List(18) { 500L })
        assertEquals((0..19).toSet(), rows.map { it.first }.toSet())
        assertEquals(20, rows.size)
        assertTrue(rows.filter { it.first != 1 }.all { it.second < 5_000 })
        assertEquals(1, rows.last().first)
    }

    @Test fun rowsAppearInOrderWhenNoneIsSlow() = runTest {
        val rows = shown(List(17) { (it * 370L) % 1_100 + 50 })
        assertEquals((0..16).toList(), rows.map { it.first })
    }

    @Test fun manyStuckRowsStillLetOthersIn() = runTest {
        val rows = shown(List(6) { 60_000L } + List(10) { 300L })
        assertTrue(rows.filter { it.first >= 6 }.all { it.second < 10_000 })
    }

    @Test fun neverMoreThanTheLimitAndAllFinish() = runTest {
        var running = 0
        var most = 0
        var got = 0
        loadRowsRolling(List(30) { it }, window = 4, maxActive = 6, slowMs = 3_000, load = {
            running++; most = maxOf(most, running); delay(8_000); running--
        }) { got += it.size }
        assertEquals(6, most)
        assertEquals(30, got)
    }

    @Test fun aFailedRowIsHandedOverAndNothingMeansNothing() = runTest {
        assertEquals(listOf(0, 1, 2), shown(listOf(100L, 777L, 100L)).map { it.first })
        assertEquals(emptyList(), shown(emptyList()))
    }
}

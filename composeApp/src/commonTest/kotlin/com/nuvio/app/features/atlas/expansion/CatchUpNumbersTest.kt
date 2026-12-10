package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner's recording: details said "Next Up S1 E31" while the planner said "episodes 1–2 of 22 left". */
class CatchUpNumbersTest {

    private val settings = AtlasXStore.PlanSettings(minutesPerDay = 45)

    @Test fun remainingEpisodesKeepGaps() {
        // watched 1–29 except 5, and 30: E5 is still left (nothing before the furthest episode is assumed)
        val watched = ((1..30).toSet() - 5)
        assertEquals(listOf(5) + (31..51).toList(), AtlasEntry.remaining(51, watched))
    }

    @Test fun tasksUseTheRealEpisodeNumbers() {
        val left = AtlasEntry.remaining(51, (1..30).toSet())
        val item = PlanItem("tmdb:tv:1:s1", "Beyblade: Metal Fusion", left.size, 21, movie = false, episodeNumbers = left, season = 1)
        val first = buildPlan(listOf(item), settings, "2026-12-10").days.first().slots.first()
        assertEquals("Beyblade: Metal Fusion · S1 E31–E32", first.text)
    }

    @Test fun aGapSplitsTheTask() {
        val left = AtlasEntry.remaining(8, ((1..8).toSet() - setOf(5, 7, 8)))
        val item = PlanItem("k", "Season 2", left.size, 10, movie = false, episodeNumbers = left, season = 2)
        val slots = buildPlan(listOf(item), settings.copy(minutesPerDay = 60), "2026-12-10").days.first().slots.map { it.text }
        assertEquals(listOf("Season 2 · S2 E5", "Season 2 · S2 E7–E8"), slots)
    }

    @Test fun unknownLengthsAreListedNotCounted() {
        val known = PlanItem("a", "Season 1", 2, 20, movie = false, episodeNumbers = listOf(1, 2), season = 1)
        val unknown = PlanItem("b", "Season 2", 10, null, movie = false)
        val plan = buildPlan(listOf(known, unknown), settings, "2026-12-10")
        assertEquals(listOf("Season 2"), plan.unknown)
        assertEquals(40, plan.totalKnownMinutes)
        assertTrue(plan.days.flatMap { it.slots }.any { it.minutes == null })
    }
}

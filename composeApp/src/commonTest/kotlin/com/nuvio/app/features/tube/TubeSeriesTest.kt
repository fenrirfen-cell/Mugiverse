package com.nuvio.app.features.tube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TubeSeriesTest {
    private fun v(id: String, title: String, channel: String = "Rails") = TubeVideo(id, title, channel, "https://www.youtube.com/channel/UC$channel")
    private fun ids(v: TubeVideo, vararg others: TubeVideo) = TubeSeries.parts(v, others.toList()).map { it.video.id }

    @Test
    fun partsComeInTheirOrder() {
        val two = v("2", "The long walk - Part 2")
        val all = arrayOf(v("10", "The Long Walk (Part 10)"), v("3", "The long walk pt. 3 - the end?"), v("1", "The long walk | Part One"), two)
        assertEquals(listOf("1", "2", "3", "10"), ids(two, *all))
        assertEquals("Part 2", TubeSeries.parts(two, all.toList())[1].label)
        assertEquals("3", TubeSeries.next(two, TubeSeries.parts(two, all.toList()))?.id)
        assertNull(TubeSeries.next(all[0], TubeSeries.parts(all[0], all.toList())))
    }

    @Test
    fun otherChannelsAndOtherSeriesStayOut() {
        val two = v("2", "The long walk part 2")
        assertTrue(ids(two, v("a", "The long walk part 3", "Copycat"), v("b", "The short walk part 3"), v("c", "New trains this week")).isEmpty())
    }

    @Test
    fun theFirstOneMayHaveNoNumber() {
        val first = v("1", "The long walk")
        val two = v("2", "The long walk part 2")
        assertEquals(listOf("1", "2"), ids(two, first))
        assertEquals(listOf("1", "2"), ids(first, two))
        assertTrue(ids(first, v("x", "Something else")).isEmpty())
    }

    @Test
    fun episodesWithNamesOfTheirOwn() {
        val four = v("4", "Lost in Rome | Travels Ep 4")
        assertEquals(listOf("4", "5"), ids(four, v("5", "Rain in Oslo | Travels Ep. 5"), v("6", "Rain in Oslo | Cooking Ep. 6")))
        val front = v("e1", "Episode 1: Lost in Rome | Travels")
        assertEquals(listOf("e1", "e2"), ids(front, v("e2", "Episode 2: Rain in Oslo | Travels")))
        assertEquals(listOf("s1", "s2"), ids(v("s2", "Travels S2E1"), v("s1", "Travels S1 E9")))
        assertEquals(listOf("h1", "h2"), ids(v("h2", "Minecraft #2"), v("h1", "Minecraft #1")))
        assertEquals(listOf("o1", "o2"), ids(v("o2", "My story (2/3)"), v("o1", "My story (1/3)")))
    }

    @Test
    fun ordinaryTitlesAreNoSeries() {
        listOf("Top 10 trains of 2026", "Party 5 people came", "I'm part of the team", "iPhone 17 review", "#shorts", "").forEach { assertNull(TubeSeries.search(v("x", it)), it) }
        assertEquals("the long walk Rails", TubeSeries.search(v("x", "The long walk part 2")))
    }

    @Test
    fun aNumberComesOnce() {
        val two = v("2", "The long walk part 2")
        assertEquals(listOf("1", "2"), ids(two, v("again", "The long walk part 2"), v("1", "The long walk part 1"), v("0", "The long walk")))
    }
}

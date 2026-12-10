package com.nuvio.app.features.atlas.expansion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The franchise index exactly as Knowledge Base v18 ships it (dist/v1/franchises.json, Wikidata CC0) — entries copied
 * from the real file (Fate trimmed), so a format change on either side fails here instead of silently showing nothing.
 */
class KnowledgeBaseFranchiseTest {
    private val shipped = Json.parseToJsonElement(
        """{"Q100741844":{"label":"Disgaea","members":[{"al":30693,"date":"2003","type":"manga"},{"al":860,"date":"2006","type":"anime"}]},""" +
            """"Q101107879":{"label":"Granblue Fantasy","members":[{"al":107346,"date":"2019","series":"Q33101542","seriesLabel":"Granblue Fantasy The Animation","type":"anime"},{"al":21361,"series":"Q33101542","seriesLabel":"Granblue Fantasy The Animation","type":"anime"}]},""" +
            """"Q124467225":{"label":"Fate/Zero","members":[{"al":55191,"date":"2010","type":"manga"},{"al":10087,"date":"2011","type":"anime"}]},""" +
            """"Q56323794":{"label":"Fate","members":[{"al":356,"date":"2006","type":"anime"},{"al":10087,"date":"2011","type":"anime"},{"al":20467,"date":"2014","series":"Q182652","seriesLabel":"Fate/kaleid liner Prisma Illya","type":"anime"}]}}""",
    ).jsonObject

    private val index = KnowledgeBase.franchiseIndexOf(shipped)

    @Test fun readsMembersTypesDatesAndSeries() {
        val g = assertNotNull(KnowledgeBase.franchiseFrom(shipped, index, 21361))
        assertEquals("Q101107879", g.id)
        assertEquals("Granblue Fantasy", g.label)
        assertEquals(listOf(107346, 21361), g.members.map { it.aniListId })
        assertTrue(g.members.all { it.anime && it.series == "Q33101542" && it.seriesLabel == "Granblue Fantasy The Animation" })
        assertEquals("2019", g.members[0].year)
        assertNull(g.members[1].year)

        val d = assertNotNull(KnowledgeBase.franchiseFrom(shipped, index, 30693))
        assertEquals(listOf(false, true), d.members.map { it.anime })
    }

    @Test fun aWorkInTwoFranchisesAlwaysResolvesTheSameWay() {
        // Fate/Zero (10087) is in "Fate/Zero" and "Fate": the first sorted key wins, whatever order the map came in
        assertEquals("Q124467225", index[10087])
        val reordered = Json.parseToJsonElement(Json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), kotlinx.serialization.json.JsonObject(shipped.entries.reversed().associate { it.key to it.value }))).jsonObject
        assertEquals("Q124467225", KnowledgeBase.franchiseIndexOf(reordered)[10087])
    }

    @Test fun unknownOrInvalidIdsGiveNothing() {
        assertNull(KnowledgeBase.franchiseFrom(shipped, index, 999_999))
        assertNull(KnowledgeBase.franchiseFrom(shipped, index, 0))
        assertNull(KnowledgeBase.franchiseFrom(shipped, index, -5))
    }

    @Test fun feedsCompleteFranchiseGenerations() {
        val info = KnowledgeBase.franchiseFrom(shipped, index, 356)
        val f = assertNotNull(CompleteFranchise.build(info, storyIds = setOf(356), personalIds = emptyList(), label = "Fate"))
        assertEquals("Fate", f.label)
        assertEquals(listOf("Fate/kaleid liner Prisma Illya", "Other works"), f.generations.map { it.label })
        assertTrue(f.generations.last().entries.first { it.aniListId == 356 }.inThisStory)
    }
}

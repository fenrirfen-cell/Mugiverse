package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasConfidence
import com.nuvio.app.features.atlas.AtlasEntry
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasRelation
import com.nuvio.app.features.atlas.AtlasRole
import com.nuvio.app.features.atlas.AtlasSource
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.atlas.AtlasTrack
import com.nuvio.app.features.atlas.AtlasView
import com.nuvio.app.features.atlas.path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Permanent regression: the owner-approved Beyblade order (22 works) and the general reference-order engine. */
class ReferenceOrderTest {

    private val beyblade get() = ReferenceOrders.bundled.single { it.id == "beyblade-complete-zypheris" }

    private val expectedImdb = listOf(
        "tt0328733", "tt0459080", "tt15332686", "tt0389777", "tt15332778", "tt1674928", "tt27586195", "tt27586192",
        "tt27586204", "tt27586203", "tt6419640", "tt3021606", "tt6348126", "tt27586224", "tt27586228", "tt11916718",
        "tt18554728", "tt16344002", "tt27452735", "tt27865962", "tt32376768", "tt36997839",
    )

    private fun e(key: String, al: Int? = null, date: String? = null) = AtlasEntry(
        key = key, title = key, poster = null, date = date, relation = AtlasRelation.SEQUEL, role = AtlasRole.MAIN,
        status = AtlasStatus.NOT_STARTED, source = AtlasSource.ANILIST, openId = key, openType = "series", aniListId = al,
    )

    private fun franchise(vararg entries: AtlasEntry, tracks: List<AtlasTrack> = emptyList()) = AtlasFranchise(
        key = "anilist:5962", title = "Beyblade", kind = "Anime", poster = null, entries = entries.toList(),
        gaps = emptyList(), fromCache = false, tracks = tracks,
    )

    @Test fun bundledBeybladeOrderHasAll22WorksInTheSuppliedOrder() {
        val o = beyblade
        assertEquals(22, o.works.size)
        assertEquals(expectedImdb, o.works.map { it.imdb })
        assertEquals((1..22).toList(), o.works.map { it.n })
        assertEquals("community", o.kind)
        assertEquals(listOf("Original Series", "Metal Saga", "Burst Series", "Beyblade X"), o.groups)
        assertEquals("Original Series", o.works[4].generation)
        assertEquals("Metal Saga", o.works[5].generation)
        assertEquals("Metal Saga", o.works[11].generation)
        assertEquals("Burst Series", o.works[12].generation)
        assertEquals("Beyblade X", o.works[19].generation)
        assertEquals("Beyblade X", o.works[21].generation)
    }

    @Test fun communityOrderIsLabelledAndKeptApartFromStoryAndRelease() {
        val f = franchise(e("anilist:21236", 21236, "2016-04-04"), e("anilist:5962", 5962, "2009-04-05"), e("anilist:165159", 165159, "2023-10-06"))
        val t = assertNotNull(ReferenceOrders.trackFor(f, beyblade, emptyMap()))
        assertTrue(t.reference)
        assertEquals(AtlasConfidence.COMMUNITY, t.confidence)
        assertTrue(t.sources.single().contains("community"))
        assertEquals(22, t.outline.size)
        assertEquals(listOf("anilist:5962", "anilist:21236", "anilist:165159"), t.keys)
        assertEquals("anilist:5962", t.outlineKeys[5])
        assertTrue(t.outline[0].endsWith("not found in this franchise"))
        assertFalse(t.outline[5].contains("not found"))
        // the story order is never taken from a reference track
        val withRef = f.copy(tracks = listOf(t))
        val main = withRef.path(AtlasView.MAIN, recaps = false).placed.map { it.key }
        assertEquals(listOf("anilist:5962", "anilist:21236", "anilist:165159"), main) // by date, not by the list
        val release = withRef.path(AtlasView.RELEASE, recaps = false).placed.map { it.key }
        assertEquals(listOf("anilist:5962", "anilist:21236", "anilist:165159"), release)
    }

    @Test fun resolvedIdsMatchWorksStatedOnlyByImdb() {
        val f = franchise(e("tmdb:tv:999:s1"), e("anilist:5962", 5962))
        val t = assertNotNull(ReferenceOrders.trackFor(f, beyblade, mapOf(1 to setOf("tmdbTv:999"))))
        assertEquals("tmdb:tv:999:s1", t.outlineKeys[0])
        assertEquals(listOf("tmdb:tv:999:s1", "anilist:5962"), t.keys)
    }

    @Test fun oneEntryIsNeverMatchedToTwoWorks() {
        val f = franchise(e("tmdb:tv:999:s1"))
        val t = assertNotNull(ReferenceOrders.trackFor(f, beyblade, mapOf(1 to setOf("tmdbTv:999"), 3 to setOf("tmdbTv:999"))))
        assertEquals(1, t.outlineKeys.count { it != null })
    }

    @Test fun unrelatedFranchiseGetsNoTrackAndTitlesAreNeverUsed() {
        val f = franchise(AtlasEntry(
            key = "anilist:1", title = "Beyblade", poster = null, date = null, relation = AtlasRelation.SEQUEL, role = AtlasRole.MAIN,
            status = AtlasStatus.NOT_STARTED, source = AtlasSource.ANILIST, openId = "1", openType = "series", aniListId = 1,
        ))
        assertNull(ReferenceOrders.trackFor(f, beyblade, emptyMap()))
    }

    @Test fun knowledgeBaseReplacesSameIdOnlyWhenNotOlderAndInvalidOrdersAreDropped() {
        val newer = beyblade.copy(revision = 2, name = "Corrected")
        val older = beyblade.copy(revision = 0, name = "Old")
        assertEquals("Corrected", ReferenceOrders.merge(ReferenceOrders.bundled, listOf(newer)).single().name)
        assertEquals(beyblade.name, ReferenceOrders.merge(ReferenceOrders.bundled, listOf(older)).single().name)
        assertFalse(ReferenceOrders.valid(beyblade.copy(works = beyblade.works.drop(1))))         // numbering broken
        assertFalse(ReferenceOrders.valid(beyblade.copy(kind = "official-ish")))
        assertFalse(ReferenceOrders.valid(beyblade.copy(works = beyblade.works.mapIndexed { i, w -> if (i == 3) w.copy(imdb = "tt0328733") else w })))
        assertEquals(emptyList(), ReferenceOrders.parse("{not json"))
        val verified = beyblade.copy(id = "other", kind = "verified")
        val t = assertNotNull(ReferenceOrders.trackFor(franchise(e("anilist:5962", 5962)), verified, emptyMap()))
        assertEquals(AtlasConfidence.VERIFIED, t.confidence)
    }

    @Test fun tmdbFindKeepsOnlyUnambiguousAnswers() {
        assertEquals(setOf("tmdbTv:37807"), ReferenceOrders.findIds("""{"tv_results":[{"id":37807}],"movie_results":[]}"""))
        assertEquals(setOf("tmdbMovie:1"), ReferenceOrders.findIds("""{"movie_results":[{"id":1}],"tv_results":[{"id":2},{"id":3}]}"""))
        assertEquals(setOf("tmdbTv:5"), ReferenceOrders.findIds("""{"tv_episode_results":[{"show_id":5},{"show_id":5}]}"""))
        assertEquals(emptySet(), ReferenceOrders.findIds("oops"))
    }
}

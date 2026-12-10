package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasConfidence
import com.nuvio.app.features.atlas.expansion.StoryCharacters.Established
import com.nuvio.app.features.atlas.expansion.StoryCharacters.SpoilerMode
import com.nuvio.app.features.atlas.expansion.StoryCharacters.StoryCharacter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoryCharactersTest {

    @Test
    fun creditsLoseVoiceSuffixAndUnnamedRoles() {
        assertEquals("Daichi Sawamura", StoryCharacters.cleanCredit("Daichi Sawamura (voice)"))
        assertEquals(listOf("Satori Tendo"), StoryCharacters.creditNames("Satori Tendo (voice)"))
        assertTrue(StoryCharacters.creditNames("Karasuno Student A (voice)").isEmpty())
        assertTrue(StoryCharacters.creditNames("Female Announcer (voice)").isEmpty())
        assertTrue(StoryCharacters.creditNames("Shiratorizawa Cheering Section (voice)").isEmpty())
        assertEquals(listOf("Ms. Ono"), StoryCharacters.creditNames("Ms. Ono (voice)"))
    }

    @Test
    fun namesMatchAcrossOrderAndLongVowels() {
        assertTrue(StoryCharacters.sameName("Ryuunosuke Tanaka", "Tanaka Ryūnosuke"))
        assertTrue(StoryCharacters.sameName("Shouyou Hinata", "Shoyo Hinata"))
        assertFalse(StoryCharacters.sameName("Kei Tsukishima", "Akiteru Tsukishima"))
    }

    @Test
    fun markedSpoilersAreRemovedFromBiographies() {
        assertEquals("Setter of Karasuno.", StoryCharacters.withoutMarkedSpoilers("Setter of Karasuno.~!He later joins a pro team.!~"))
    }

    @Test
    fun appearanceDecidesWhatSpoilerSafeModeShows() {
        val hinata = StoryCharacter(1, "Shouyou Hinata", role = "MAIN", image = "h.png")
        val later = StoryCharacter(2, "Later Rival", role = "MAIN", image = "l.png")
        val old = StoryCharacter(3, "Toru Oikawa", role = "SUPPORTING", image = "o.png")
        val merged = StoryCharacters.merge(
            listOf(hinata, later, old),
            credited = mapOf("Shoyo Hinata" to "Season 3 · Episode 1", "Makoto Shimada" to "Season 3 · Episode 1"),
            finished = mapOf(3 to "HAIKYU!! 2nd Season"),
        )
        val byName = merged.associateBy { it.name }
        assertEquals(Established.EPISODE, byName["Shouyou Hinata"]!!.established)
        assertEquals(Established.FINISHED_ENTRY, byName["Toru Oikawa"]!!.established)
        // AniList lists them as main, but they haven't appeared in what you watched: hidden in spoiler-safe mode
        assertEquals(Established.UNKNOWN, byName["Later Rival"]!!.established)
        assertFalse(byName["Later Rival"]!!.visibleIn(SpoilerMode.SPOILER_SAFE))
        assertTrue(byName["Later Rival"]!!.visibleIn(SpoilerMode.FULL_STORY))
        // a credited name AniList doesn't list is kept, once
        assertEquals(1, merged.count { it.name == "Makoto Shimada" })
        assertEquals(1, merged.count { StoryCharacters.sameName(it.name, "Shoyo Hinata") })
    }

    private fun node(key: String, kind: MediaKind, format: String?) = UNode(
        key = key, provider = "AniList", providerId = key, kind = kind, format = format, title = key, cover = null, date = null, dateText = null,
        precision = DatePrecision.NONE, releaseStatus = null, progress = NodeProgress.NOT_STARTED,
    )
    private fun link(a: String, b: String, t: LinkType) = ULink(a, b, t, "AniList relations", AtlasConfidence.COMMUNITY, 0)

    @Test
    fun bridgeSeparatesMainStoryFromRecapsAndExtras() {
        val nodes = listOf(
            node("manga", MediaKind.MANGA, "MANGA"), node("s1", MediaKind.ANIME, "TV"), node("s2", MediaKind.ANIME, "TV"),
            node("recap", MediaKind.ANIME, "MOVIE"), node("ova", MediaKind.ANIME, "OVA"), node("film", MediaKind.ANIME, "MOVIE"),
        ).associateBy { it.key }
        val links = listOf(
            link("s1", "manga", LinkType.SOURCE), link("s2", "s1", LinkType.PREQUEL), link("film", "s2", LinkType.PREQUEL),
            link("recap", "s1", LinkType.RECAP), link("s1", "ova", LinkType.SIDE_STORY), link("manga", "recap", LinkType.ADAPTATION),
        )
        val u = Universe("s2", "X", nodes, links, emptyList(), false)
        val g = bridgeGroups(u, bridgeFor(u, "s2")!!)
        assertEquals(listOf("manga"), g.original.map { it.key })
        assertEquals(setOf("s1", "s2"), g.mainStory.map { it.key }.toSet())
        assertEquals(listOf("film"), g.continuationFilms.map { it.key })
        assertEquals(listOf("recap"), g.recapFilms.map { it.key })
        assertEquals(listOf("ova"), g.ovasAndSpecials.map { it.key })
        assertTrue(g.otherAdaptations.isEmpty())
    }
}

package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals

/** Owner's recording (Modern Family, Story Memory): guests filled the first cards; the family wasn't shown. */
class CastRankTest {

    @Test
    fun mainCastComesBeforeEarlyGuests() {
        // seasons 2–4 finished (aggregate credits) + guests of the first watched episodes
        val credits = listOf(
            CastCredit("Dr. Miura", "Suzy Nakamura", 2, 3, "S2 E3", episodes = 1, billing = 103),
            CastCredit("Jenkins", "Dale E. Turner", 2, 5, "S2 E5", episodes = 1, billing = 104),
            CastCredit("Phil Dunphy", "Ty Burrell", 2, 0, "Season 2", episodes = 24, billing = 1),
            CastCredit("Claire Dunphy", "Julie Bowen", 2, 0, "Season 2", episodes = 24, billing = 2),
            CastCredit("Phil Dunphy", "Ty Burrell", 3, 0, "Season 3", episodes = 24, billing = 1),
            CastCredit("Gil Thorpe", "Rob Riggle", 3, 0, "Season 3", episodes = 3, billing = 30),
            CastCredit("Claire Dunphy", "Julie Bowen", 3, 0, "Season 3", episodes = 24, billing = 2),
        )
        val met = firstMet(credits)
        assertEquals(48, met.first { it.character == "Phil Dunphy" }.episodes) // seasons add up
        val weights = met.associateBy { StoryCharacters.nameKey(it.character) }
        val ranked = rankCast(met.map { it.character }, { StoryCharacters.nameKey(it) }, weights, movies = false)
        assertEquals(listOf("Phil Dunphy", "Claire Dunphy", "Gil Thorpe", "Dr. Miura", "Jenkins"), ranked.map { it.first })
        assertEquals(CastTier.MAIN, ranked[0].second)
        assertEquals(CastTier.RECURRING, ranked[2].second)
        assertEquals(CastTier.GUEST, ranked[3].second)
    }

    @Test
    fun tiers() {
        assertEquals(CastTier.MAIN, castTier(20, 24, 5, movies = false))
        assertEquals(CastTier.RECURRING, castTier(4, 24, 40, movies = false))
        assertEquals(CastTier.SUPPORTING, castTier(1, 24, 8, movies = false)) // a billed regular seen once
        assertEquals(CastTier.GUEST, castTier(1, 24, 120, movies = false))
        // one episode watched: billing decides
        assertEquals(CastTier.MAIN, castTier(1, 1, 2, movies = false))
        // movies: billing order
        assertEquals(CastTier.MAIN, castTier(1, 1, 0, movies = true))
        assertEquals(CastTier.SUPPORTING, castTier(1, 1, 9, movies = true))
        assertEquals(CastTier.GUEST, castTier(1, 1, 25, movies = true))
    }
}

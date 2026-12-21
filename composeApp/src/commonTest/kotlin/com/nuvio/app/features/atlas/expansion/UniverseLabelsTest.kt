package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals

/** Universe Explorer: season membership reads as membership, never as an independent sequel. */
class UniverseLabelsTest {

    private fun n(key: String, format: String) = UNode(
        key = key, provider = "TMDB", providerId = key, kind = MediaKind.TV, format = format, title = key, cover = null,
        date = null, dateText = null, precision = DatePrecision.NONE, releaseStatus = null, progress = NodeProgress.NOT_STARTED,
    )

    private val u = Universe(
        rootKey = "show", title = "Show",
        nodes = listOf(n("show", "Series"), n("s1", "Season 1"), n("s2", "Season 2"), n("movie", "Movie")).associateBy { it.key },
        links = listOf(
            ULink("show", "s1", LinkType.SEASON, "TMDB seasons", retrievedAtMs = 0),
            ULink("show", "s2", LinkType.SEASON, "TMDB seasons", retrievedAtMs = 0),
            ULink("s1", "s2", LinkType.SEQUEL, "TMDB season order", retrievedAtMs = 0),
            ULink("s2", "movie", LinkType.SEQUEL, "AniList relations", retrievedAtMs = 0),
        ),
        gaps = emptyList(), fromCache = false,
    )

    private fun label(from: String, to: String) = relationLabel(u, u.neighbours(from).first { it.second.key == to }.first)

    @Test fun seasonsAndSeriesReadAsMembership() {
        assertEquals("Season", label("show", "s1"))
        assertEquals("Part of series", label("s2", "show"))
        assertEquals("Next season", label("s1", "s2"))
        assertEquals("Previous season", label("s2", "s1"))
    }

    @Test fun statedSequelsStaySequels() {
        assertEquals("Sequel", label("s2", "movie"))
        assertEquals("Prequel", label("movie", "s2"))
    }
}

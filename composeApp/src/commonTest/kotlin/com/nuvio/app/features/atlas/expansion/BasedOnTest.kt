package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BasedOnTest {
    @Test
    fun labels() {
        assertEquals("Based on a manga", basedOnLabel("manga"))
        assertEquals("Based on a manga", basedOnLabel("oneshot"))
        assertEquals("Based on a novel", basedOnLabel("novel"))
        assertEquals("Based on a manhwa", basedOnLabel("manhwa"))
        assertEquals("Based on a manhua", basedOnLabel("manhua"))
        assertNull(basedOnLabel("game"))
        assertNull(basedOnLabel(null))
    }

    @Test
    fun idsMapToKnowledgeBaseKeys() {
        assertEquals("imdb" to "tt0388629", knowledgeBaseKey("tt0388629", "series"))
        assertEquals("imdb" to "tt0388629", knowledgeBaseKey("tt0388629:1:2", "series"))
        assertEquals("tmdbTv" to "37854", knowledgeBaseKey("tmdb:37854", "series"))
        assertEquals("tmdbMovie" to "129", knowledgeBaseKey("tmdb:129", "movie"))
        assertEquals("tmdbTv" to "1", knowledgeBaseKey("tmdb:tv:1", "movie"))
        assertEquals("anilist" to "21", knowledgeBaseKey("anilist:21", "series"))
        assertNull(knowledgeBaseKey("kitsu:12", "series"))
        assertNull(knowledgeBaseKey("tt", "series"))
    }

    @Test
    fun onlyOneClearKindGivesALabel() {
        val kinds = mapOf(1 to "manga", 2 to "oneshot", 3 to "novel", 4 to null)
        assertEquals(1 to "manga", singleSource(listOf(1, 2)) { kinds[it] })
        assertNull(singleSource(listOf(1, 3)) { kinds[it] }) // manga and novel: not sure which
        assertNull(singleSource(listOf(1, 4)) { kinds[it] }) // one unknown: say nothing
        assertNull(singleSource(emptyList()) { kinds[it] })  // unknown is never "original"
    }
}

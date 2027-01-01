package com.nuvio.app.features.anidrama

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MugiAnimeLinkTest {
    private val parts = listOf<Int?>(175, 102, 51)
    private val own = listOf(setOf("anilist:6702", "kitsu:1"), setOf("anilist:20626"), setOf("anilist:99749"))
    private val shared = setOf("tt1", "tmdb:46261")
    private val videos = (1..48).map { 1 to it } + (1..48).map { 2 to it } + (1..232).map { 3 to it }

    @Test
    fun episodesCountFromTheVeryFirst() {
        fun at(p: String, s: Int?, e: Int?) = MugiAnimeLink.place(p, s, e, parts, own, shared, videos)
        assertEquals(50, at("tt1", 2, 2))
        assertEquals(178, at("anilist:20626", 1, 3))
        assertEquals(3, at("kitsu:1", null, 3))
        assertNull(at("tt1", 0, 3))
        assertNull(at("tt1", 9, 1))
        assertNull(at("tt2", 1, 1))
    }

    @Test
    fun namesOnlyWhenTheEpisodesAreTheSame() {
        assertTrue(MugiAnimeLink.same(parts, 328))
        assertFalse(MugiAnimeLink.same(parts, 327))
        assertTrue(MugiAnimeLink.same(listOf(12, null), 15))
        assertFalse(MugiAnimeLink.same(parts, 0))
    }

    @Test
    fun readsAPublicEpisodeListWithoutSpecials() {
        val j = kotlinx.serialization.json.Json.parseToJsonElement("""[{"id":"tt1:1:2","season":1,"episode":2,"name":"Two","overview":"x"},{"id":"tt1:0:1","season":0,"episode":1}]""") as kotlinx.serialization.json.JsonArray
        assertEquals(listOf(1 to 2), j.mapNotNull(MugiAnimeLink::video).map { it.season to it.episode })
    }
}

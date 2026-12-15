package com.nuvio.app.features.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedTrackersTest {
    @Test
    fun watchingComesFirstWithAniListAndMalOnce() {
        val watching = SharedTrackers.specs.filter { it.group == SharedTrackers.Group.Watching }.map { it.name }
        assertEquals(listOf("Trakt", "AniList", "MyAnimeList", "Simkl", "MDBList"), watching)
        assertEquals(1, SharedTrackers.specs.count { it.name == "AniList" })
        assertEquals(1, SharedTrackers.specs.count { it.name == "MyAnimeList" })
    }

    @Test
    fun aConnectedMoreTrackerStaysVisible() {
        val (visible, more) = SharedTrackers.split { s ->
            if (s.key == "komga") SharedTrackers.Status.Connected("me") else SharedTrackers.Status.SignIn
        }
        assertTrue(visible.any { it.key == "komga" })
        assertTrue(more.none { it.key == "komga" })
        assertEquals(listOf("mangabaka", "novellist", "ranobedb", "shikimori", "hikka", "bangumi", "kavita", "suwayomi"), more.map { it.key })
    }

    @Test
    fun selfHostedAreTwoWayAndStatusLabelsAreReal() {
        assertEquals(setOf("komga", "kavita", "suwayomi"), SharedTrackers.specs.filter { it.twoWay }.map { it.key }.toSet())
        assertEquals("Connected · Jose", SharedTrackers.label(SharedTrackers.Status.Connected("Jose")))
        assertEquals("Connected", SharedTrackers.label(SharedTrackers.Status.Connected(null)))
        assertEquals("Sign in", SharedTrackers.label(SharedTrackers.Status.SignIn))
        assertEquals("Unavailable", SharedTrackers.label(SharedTrackers.Status.Unavailable))
    }
}

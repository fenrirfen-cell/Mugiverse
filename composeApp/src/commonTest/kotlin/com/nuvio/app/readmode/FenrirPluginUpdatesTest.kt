package com.nuvio.app.readmode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FenrirPluginUpdatesTest {
    private fun item(name: String, repo: String?) =
        FenrirPluginItem(id = name, name = name, version = "1", lang = "en", hasUpdate = true, repoUrl = repo)

    @Test fun onlyTrustedRepositoriesUpdateByThemselves() {
        val (auto, manual) = FenrirPluginUpdates.split(
            listOf(item("A", "https://a.example/repo.json"), item("B", "https://b.example/repo.json"), item("C", null)),
            setOf("https://a.example/repo.json"),
        )
        assertEquals(listOf("A"), auto.map { it.name })
        assertEquals(listOf("B", "C"), manual.map { it.name })
    }

    @Test fun nothingToSay() = assertNull(FenrirPluginUpdates.notificationText(FenrirPluginUpdates.Summary(emptyList(), emptyList(), emptyList())))

    @Test fun waitingUpdatesAreCounted() {
        val (title, text) = FenrirPluginUpdates.notificationText(FenrirPluginUpdates.Summary(listOf("X"), listOf("A", "B"), emptyList()))!!
        assertEquals("2 plugin updates", title)
        assertEquals("A, B\nUpdated by itself: X", text)
    }

    @Test fun onlyAutomaticUpdates() {
        val (title, text) = FenrirPluginUpdates.notificationText(FenrirPluginUpdates.Summary(listOf("X"), emptyList(), emptyList()))!!
        assertEquals("1 plugin updated", title)
        assertEquals("X", text)
    }

    @Test fun failedAutomaticUpdateStillWaits() {
        val (title, text) = FenrirPluginUpdates.notificationText(FenrirPluginUpdates.Summary(emptyList(), emptyList(), listOf("Z")))!!
        assertEquals("1 plugin update", title)
        assertEquals("Z\nCouldn't update by itself: Z", text)
    }

    private class Host(names: List<String>, val broken: Set<String>) : FenrirPluginHost {
        override val id = "test"
        override val title = ""
        override val subtitle = ""
        override val state = kotlinx.coroutines.flow.MutableStateFlow(
            FenrirPluginState(installed = names.map { FenrirPluginItem(id = it, name = it, version = "1", lang = "en", hasUpdate = true) }),
        )
        override val hasSources = true
        override fun refresh() = Unit
        override fun addRepo(url: String) = Unit
        override fun removeRepo(url: String) = Unit
        override fun install(id: String) = Unit
        override fun uninstall(id: String) = Unit
        override fun trust(id: String) = Unit
        override fun setShowNsfw(show: Boolean) = Unit
        override fun clearMessage() = Unit
        override suspend fun findStreams(query: FenrirStreamQuery, onFound: suspend (sourceName: String, streams: List<FenrirPluginStream>) -> Unit) = Unit
        override suspend fun search(query: String): List<FenrirPluginHit> = emptyList()
        override suspend fun episodes(hit: FenrirPluginHit): List<FenrirPluginEpisode> = emptyList()
        override suspend fun streams(episode: FenrirPluginEpisode): List<FenrirPluginStream> = emptyList()
        override suspend fun updateNow(id: String, automatic: Boolean): Boolean {
            if (id == "Throws") error("no network")
            if (id in broken) return false
            state.value = state.value.copy(installed = state.value.installed.map { if (it.id == id) it.copy(hasUpdate = false) else it })
            return true
        }
    }

    @Test fun oneTapUpdatesEveryKindAndAFailureNeverStopsTheRest() = kotlinx.coroutines.test.runTest {
        val cloud = Host(listOf("A", "Throws", "B"), emptySet())
        val ani = Host(listOf("C", "D"), setOf("C"))
        val seen = mutableListOf<FenrirPluginUpdates.Progress>()
        FenrirPluginUpdates.updateAll(listOf(cloud, ani)) { seen += it }
        assertEquals("Updating 1 of 5", seen.first().title)
        assertEquals(listOf("Throws", "C"), seen.last().failed)
        assertEquals("Couldn't update 2 plugins", seen.last().title)
        assertEquals(false, seen.last().running)
        assertEquals(listOf("Throws"), cloud.updates.map { it.name })
        assertEquals(listOf("C"), ani.updates.map { it.name })
        FenrirPluginUpdates.updateAll(listOf(Host(listOf("A", "B"), emptySet()))) { seen += it }
        assertEquals("All plugins updated", seen.last().title)
    }

    /** Alerts looks for a new MugiVerse again after a while, not at every tap. */
    @Test fun looksForTheAppAgainAfterAWhile() {
        kotlin.test.assertTrue(FenrirAppUpdates.isOld(0, 1_000_000, 180_000))
        kotlin.test.assertFalse(FenrirAppUpdates.isOld(900_000, 1_000_000, 180_000))
        kotlin.test.assertTrue(FenrirAppUpdates.isOld(800_000, 1_000_000, 180_000))
        // the phone's clock was set back
        kotlin.test.assertTrue(FenrirAppUpdates.isOld(2_000_000, 1_000_000, 180_000))
    }
}

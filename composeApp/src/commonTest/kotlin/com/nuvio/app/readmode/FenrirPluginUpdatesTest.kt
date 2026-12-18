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
}

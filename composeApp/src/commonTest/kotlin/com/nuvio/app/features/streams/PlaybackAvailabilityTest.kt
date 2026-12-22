package com.nuvio.app.features.streams

import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.AddonResource
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.plugins.PluginScraper
import com.nuvio.app.features.plugins.PluginsUiState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackAvailabilityTest {
    @Test
    fun `empty setup and catalog only addons do not enable playback`() {
        assertFalse(available())
        assertFalse(available(addons = listOf(addon(resource = "catalog"))))
        assertFalse(available(addons = listOf(addon(resource = "meta"))))
    }

    @Test
    fun `a compatible stream addon enables playback without plugins`() {
        assertTrue(available(addons = listOf(addon())))
        assertFalse(available(addons = listOf(addon().copy(enabled = false))))
        assertFalse(available(addons = listOf(addon().copy(manifest = null))))
    }

    @Test
    fun `stream addons must support the requested type and id`() {
        val addons = listOf(addon())
        assertFalse(available(addons = addons, type = "series"))
        assertFalse(available(addons = addons, videoId = "kitsu:123"))
        assertTrue(available(addons = listOf(addon(prefixes = emptyList())), videoId = "kitsu:123"))
    }

    @Test
    fun `an enabled compatible plugin enables playback without addons`() {
        val plugins = PluginsUiState(scrapers = listOf(scraper()))
        assertTrue(available(plugins = plugins))
        assertTrue(available(plugins = plugins, type = "series"))
        assertFalse(available(plugins = plugins, type = "channel"))
        assertFalse(available(plugins = plugins.copy(pluginsEnabled = false)))
        assertFalse(available(plugins = plugins.copy(scrapers = listOf(scraper().copy(enabled = false)))))
    }

    @Test
    fun `either source can enable playback independently`() {
        assertTrue(available(
            addons = listOf(addon(resource = "catalog")),
            plugins = PluginsUiState(scrapers = listOf(scraper())),
        ))
        assertTrue(available(
            addons = listOf(addon()),
            plugins = PluginsUiState(pluginsEnabled = false, scrapers = listOf(scraper())),
        ))
    }

    @Test
    fun `CloudStream or Aniyomi alone unlocks Play even while still loading`() {
        assertFalse(hasPluginHostSource(emptyList(), "movie"))
        assertFalse(hasPluginHostSource(listOf(PluginHost(ready = false, loading = false)), "movie"))
        assertTrue(hasPluginHostSource(listOf(PluginHost(ready = true, loading = false)), "movie"))
        assertTrue(hasPluginHostSource(listOf(PluginHost(ready = false, loading = true)), "series"))
        assertFalse(hasPluginHostSource(listOf(PluginHost(ready = true, loading = false)), "channel"))
    }

    private class PluginHost(ready: Boolean, loading: Boolean) : com.nuvio.app.readmode.FenrirPluginHost {
        override val id = "cloudstream"
        override val title = ""
        override val subtitle = ""
        override val state = kotlinx.coroutines.flow.MutableStateFlow(com.nuvio.app.readmode.FenrirPluginState())
        override val hasSources = ready
        override val mayHaveSources = ready || loading
        override fun refresh() = Unit
        override fun addRepo(url: String) = Unit
        override fun removeRepo(url: String) = Unit
        override fun install(id: String) = Unit
        override fun uninstall(id: String) = Unit
        override fun trust(id: String) = Unit
        override fun setShowNsfw(show: Boolean) = Unit
        override fun clearMessage() = Unit
        override suspend fun findStreams(
            query: com.nuvio.app.readmode.FenrirStreamQuery,
            onFound: suspend (sourceName: String, streams: List<com.nuvio.app.readmode.FenrirPluginStream>) -> Unit,
        ) = Unit
        override suspend fun search(query: String): List<com.nuvio.app.readmode.FenrirPluginHit> = emptyList()
        override suspend fun episodes(hit: com.nuvio.app.readmode.FenrirPluginHit): List<com.nuvio.app.readmode.FenrirPluginEpisode> = emptyList()
        override suspend fun streams(episode: com.nuvio.app.readmode.FenrirPluginEpisode): List<com.nuvio.app.readmode.FenrirPluginStream> = emptyList()
    }

    private fun available(
        addons: List<ManagedAddon> = emptyList(),
        plugins: PluginsUiState = PluginsUiState(),
        type: String = "movie",
        videoId: String = "tt123",
    ): Boolean = hasCompatiblePlaybackSource(addons, plugins, type, videoId)

    private fun addon(
        resource: String = "stream",
        prefixes: List<String> = listOf("tt"),
    ): ManagedAddon = ManagedAddon(
        manifestUrl = "https://example.com/manifest.json",
        manifest = AddonManifest(
            id = "test",
            name = "Test",
            description = "",
            version = "1.0.0",
            resources = listOf(AddonResource(resource, listOf("movie"), prefixes)),
            types = listOf("movie"),
            transportUrl = "https://example.com",
        ),
    )

    private fun scraper(): PluginScraper = PluginScraper(
        id = "test",
        repositoryUrl = "https://example.com/plugins.json",
        name = "Test",
        description = "",
        version = "1.0.0",
        filename = "test.js",
        supportedTypes = listOf("movie", "tv"),
        enabled = true,
        manifestEnabled = true,
        code = "",
    )
}

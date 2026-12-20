package com.nuvio.app.readmode

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Fenrir: result of trying a plugin out before installing it. */
data class FenrirPluginCheck(val result: Result, val seconds: Double = 0.0, val reason: String? = null, val version: String? = null) {
    enum class Result { Testing, Works, Slow, Down }
}

internal val FenrirNoChecks: StateFlow<Map<String, FenrirPluginCheck>> = MutableStateFlow(emptyMap())

/** One plugin (extension) row in the plugin manager. */
data class FenrirPluginItem(
    val id: String,
    val name: String,
    val version: String,
    val lang: String,
    val iconUrl: String? = null,
    val nsfw: Boolean = false,
    val hasUpdate: Boolean = false,
    /** Found on the phone but not trusted yet: it won't run until the user trusts it. */
    val needsTrust: Boolean = false,
    /** Couldn't be loaded (for example it needs something Fenrir doesn't have). */
    val unsupportedReason: String? = null,
    /** Where it was downloaded from (the repository), shortened for display; null if unknown. */
    val source: String? = null,
    /** The repository's own name (from its manifest), when known. */
    val repoName: String? = null,
    /** The repository link it came from, when known. */
    val repoUrl: String? = null,
) {
    /** "Repository name", else its link, else "Unknown repository" (never made up). */
    val originLabel: String
        get() = repoName?.takeIf { it.isNotBlank() } ?: source?.takeIf { it.isNotBlank() } ?: repoUrl?.takeIf { it.isNotBlank() } ?: "Unknown repository"
}

/**
 * A short, readable name for where a plugin came from: "github.com/owner/repo" for GitHub
 * (raw / jsDelivr / Pages links included), otherwise the website's address.
 */
fun fenrirSourceLabel(url: String?): String? {
    val u = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val noScheme = u.substringAfter("://")
    val host = noScheme.substringBefore('/').substringBefore('?').lowercase()
    val parts = noScheme.substringAfter('/', "").split('/').filter { it.isNotBlank() }
    return when {
        host == "raw.githubusercontent.com" && parts.size >= 2 -> "github.com/${parts[0]}/${parts[1]}"
        host == "github.com" && parts.size >= 2 -> "github.com/${parts[0]}/${parts[1]}"
        host == "cdn.jsdelivr.net" && parts.size >= 3 && parts[0] == "gh" -> "github.com/${parts[1]}/${parts[2].substringBefore('@')}"
        host.endsWith(".github.io") -> "github.com/${host.removeSuffix(".github.io")}" + (parts.firstOrNull()?.let { "/$it" } ?: "")
        else -> host.removePrefix("www.")
    }
}

data class FenrirPluginState(
    val repos: List<String> = emptyList(),
    val installed: List<FenrirPluginItem> = emptyList(),
    val available: List<FenrirPluginItem> = emptyList(),
    val showNsfw: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

/** What the show page is playing, so plugins can look it up by name. */
data class FenrirStreamQuery(
    val title: String,
    val altTitles: List<String> = emptyList(),
    val year: Int? = null,
    val isMovie: Boolean,
    val season: Int?,
    val episode: Int?,
)

/** One playable link from a plugin. */
data class FenrirPluginStream(
    val sourceName: String,
    val label: String,
    val detail: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<Pair<String, String>> = emptyList(),
)

data class FenrirPluginHit(val key: String, val sourceName: String, val title: String, val poster: String?)

data class FenrirPluginEpisode(
    val key: String,
    val name: String,
    val season: Int? = null,
    val episode: Int? = null,
)

/** A site whose own home page (its categories) can be shown on MugiVerse's home screen. */
data class FenrirHomeSource(
    val id: String,
    val name: String,
    val subtitle: String,
    val iconUrl: String? = null,
    /** What the source says it has (CloudStream TvType names: Anime, AsianDrama, Movie…); empty if unknown. */
    val kinds: Set<String> = emptySet(),
)

/** One title in a source's home row. */
data class FenrirHomeItem(
    val hit: FenrirPluginHit,
    /** "SUB", "DUB", "SUB · DUB" or null. */
    val badge: String? = null,
    val year: Int? = null,
    val isMovie: Boolean = false,
)

/** One category of a source's home page ("Latest", "Top K-Drama"…), in the source's own order. */
data class FenrirHomeRow(
    val title: String,
    val categoryName: String,
    val categoryData: String,
    val items: List<FenrirHomeItem>,
    val horizontalImages: Boolean = false,
)

/**
 * A kind of plugin that runs inside MugiVerse (Aniyomi extensions, CloudStream plugins).
 * Implemented by the Android app; plugins come only from repositories the user adds.
 */
interface FenrirPluginHost {
    /** Short id used for stream groups ("aniyomi", "cloudstream"). */
    val id: String
    /** "Aniyomi extensions", "CloudStream plugins". */
    val title: String
    /** "Anime", "Movies, shows, anime, dramas". */
    val subtitle: String
    val state: StateFlow<FenrirPluginState>
    val hasSources: Boolean

    /**
     * Fenrir: has plugins installed, even if they're still loading (right after the app starts).
     * Link searches include these hosts and wait for them with [awaitSources].
     */
    val mayHaveSources: Boolean get() = hasSources

    /** Waits until this host's plugins are loaded; false if there are none or it took too long. */
    suspend fun awaitSources(timeoutMs: Long = 20_000): Boolean {
        if (hasSources) return true
        if (!mayHaveSources) return false
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            while (!hasSources) kotlinx.coroutines.delay(250)
            true
        } ?: false
    }

    fun refresh()

    /** Fenrir: can plugins be tried out before installing ([test])? */
    val canTest: Boolean get() = false
    /** Results of [test], by plugin id. */
    val checks: StateFlow<Map<String, FenrirPluginCheck>> get() = FenrirNoChecks
    /** Tries each plugin on its own for a moment (opens its home page) without installing it. */
    fun test(ids: List<String>) = Unit

    fun addRepo(url: String)
    fun removeRepo(url: String)
    fun install(id: String)
    fun uninstall(id: String)
    fun trust(id: String)

    /** Fenrir: trusts every extension that's waiting for it, in one go. */
    fun trustAll() = state.value.installed.filter { it.needsTrust }.forEach { trust(it.id) }

    // ------------------------------------------------------------------ plugin updates (Round 16 later round)

    /** Installed plugins with a newer version in their repository (as of the last repository refresh). */
    val updates: List<FenrirPluginItem> get() = state.value.installed.filter { it.hasUpdate && !it.needsTrust }

    /** "Update all": every plugin with a newer version, one after another. */
    fun updateAll() = updates.forEach { install(it.id) }

    /** Fetches the repository lists again and waits until they are in (daily background check). */
    suspend fun refreshAndWait(timeoutMs: Long = 90_000) {
        refresh()
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            // busy turns on while the lists load; give it a moment to start, then wait for it to end
            kotlinx.coroutines.withTimeoutOrNull(3_000) { while (!state.value.busy) kotlinx.coroutines.delay(100) }
            while (state.value.busy) kotlinx.coroutines.delay(250)
        }
    }

    /**
     * Installs [id]'s newer version and waits for it; true when it was updated. [automatic] = no one asked (daily
     * check, auto-update on): Aniyomi extensions then only update when the new file has the same signer.
     */
    suspend fun updateNow(id: String, automatic: Boolean): Boolean = false

    /** Repositories whose plugins update by themselves during the daily check. */
    fun autoUpdateRepos(): Set<String> = emptySet()
    fun setAutoUpdate(repo: String, on: Boolean) = Unit

    /**
     * Fenrir: this kind's settings for a backup file (repositories, what's installed, what's
     * trusted) as a JSON object, or null when there's nothing to keep.
     */
    fun backup(): String? = null

    /** Puts a [backup] back: adds the repositories and installs and trusts what was there. Returns how many plugins came back. */
    suspend fun restore(data: String): Int = 0

    fun setShowNsfw(show: Boolean)
    fun clearMessage()

    /** Finds links for [query]; [onFound] is called once per source as results come in. */
    suspend fun findStreams(query: FenrirStreamQuery, onFound: suspend (sourceName: String, streams: List<FenrirPluginStream>) -> Unit)

    suspend fun search(query: String): List<FenrirPluginHit>

    /** Searches only [sourceId] (one site, as listed by [homeSources]), not every plugin. */
    suspend fun searchSource(sourceId: String, query: String): List<FenrirPluginHit> =
        search(query).filter { it.sourceName == sourceId }
    suspend fun episodes(hit: FenrirPluginHit): List<FenrirPluginEpisode>
    suspend fun streams(episode: FenrirPluginEpisode): List<FenrirPluginStream>

    /** The site names a plugin provides (one plugin can add several sites). */
    fun sourceNamesOf(pluginId: String): List<String> = emptyList()

    /** Sites that have their own home page (categories). */
    fun homeSources(): List<FenrirHomeSource> = emptyList()

    /** All of [sourceId]'s home categories, first page each. */
    suspend fun homeRows(sourceId: String): List<FenrirHomeRow> = emptyList()

    /** A further page of one category, for "See all". Empty when there's no more. */
    suspend fun homeRowPage(sourceId: String, categoryName: String, categoryData: String, page: Int): List<FenrirHomeItem> = emptyList()
}

object FenrirPlugins {
    var aniyomi: FenrirPluginHost? = null
    var cloudStream: FenrirPluginHost? = null

    val all: List<FenrirPluginHost> get() = listOfNotNull(aniyomi, cloudStream)

    /** Name and year of shows opened recently, by meta id, so plugin searches know what to look for. */
    private val titles = HashMap<String, Pair<String, Int?>>()

    fun rememberTitle(metaId: String, name: String, year: Int?) {
        if (name.isNotBlank()) titles[metaId] = name to year
    }

    fun titleFor(metaId: String?): Pair<String, Int?>? = metaId?.let { titles[it] }

    /** Name and year of the title whose links were looked up last (what's playing). */
    var lastTitle: Pair<String, Int?>? = null
}

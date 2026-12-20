package com.nuvio.app.readmode

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * MugiVerse: which section a CloudStream / Aniyomi source belongs to (owner, Dec 13/20): anime and Asian-drama
 * sources are offered in the Anime / Asian Drama categories, the rest in Movies / TV Shows. Decided from what the
 * source declares (Aniyomi is anime-only; CloudStream plugins list their content types), with the owner's choice
 * per source always winning.
 */
object FenrirSourceSections {
    enum class Section(val label: String) { CINEMA("Cinema"), ANIME("Anime"), DRAMA("Asian Drama") }

    private val _overrides = MutableStateFlow<Map<String, Section>>(emptyMap())
    val overrides: StateFlow<Map<String, Section>> = _overrides.asStateFlow()
    private var persist: ((Map<String, Section>) -> Unit)? = null

    /** Android app: the saved choices (source key → section name) and how to save them. */
    fun install(saved: Map<String, String>, persist: (Map<String, Section>) -> Unit) {
        _overrides.value = saved.mapNotNull { (k, v) -> runCatching { k to Section.valueOf(v) }.getOrNull() }.toMap()
        this.persist = persist
    }

    /** The owner's choice for [key] (null: automatic). */
    fun set(key: String, section: Section?) {
        val next = _overrides.value.toMutableMap()
        if (section == null) next.remove(key) else next[key] = section
        _overrides.value = next
        persist?.invoke(next)
    }

    private val animeKinds = setOf("anime", "animemovie", "ova")
    private val dramaKinds = setOf("asiandrama")
    private val generalKinds = setOf("movie", "tvseries", "cartoon", "documentary", "live", "torrent")
    private val animeNames = listOf("anime", "aniwatch", "aniwave", "hianime", "zoro", "miruro", "kaido", "gogo", "9anime", "animepahe", "allanime", "kickassanime", "crunchyroll")
    private val dramaNames = listOf("drama", "kisskh", "dramacool", "viki", "asian")

    /**
     * Automatic section from what the source declares. A mix of anime and movies/TV stays in Cinema (general
     * sites); a source that lists nothing is sorted by its name, else Cinema.
     */
    fun auto(name: String, kinds: Set<String>, aniyomi: Boolean): Section {
        if (aniyomi) return Section.ANIME
        val k = kinds.map { it.lowercase() }.toSet()
        if (k.isNotEmpty()) {
            val general = k.any { it in generalKinds }
            return when {
                general -> Section.CINEMA
                k.any { it in animeKinds } -> Section.ANIME
                k.any { it in dramaKinds } -> Section.DRAMA
                else -> Section.CINEMA
            }
        }
        val n = name.lowercase()
        return when {
            animeNames.any { it in n } -> Section.ANIME
            dramaNames.any { it in n } -> Section.DRAMA
            else -> Section.CINEMA
        }
    }

    fun of(key: String, source: FenrirHomeSource, aniyomi: Boolean): Section =
        _overrides.value[key] ?: auto(source.name, source.kinds, aniyomi)

    /** The section of the source with home id [sourceId] (null when it isn't found). */
    fun ofId(sourceId: String?): Section? {
        sourceId ?: return null
        val aniyomi = FenrirSourceHome.isAniyomiSource(sourceId)
        val host = FenrirSourceHome.hostFor(sourceId) ?: return null
        val src = host.homeSources().firstOrNull { it.id == sourceId } ?: return null
        return of(FenrirSourceFlags.key(host.id, src.name), src, aniyomi)
    }

    /** Sections a picker opened in [category] offers first: Anime / Asian Drama together, or Cinema. */
    fun matches(section: Section, pickerSection: Section?): Boolean = when (pickerSection) {
        null -> true
        Section.CINEMA -> section == Section.CINEMA
        else -> section != Section.CINEMA
    }
}

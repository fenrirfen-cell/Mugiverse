package com.nuvio.app.features.anidrama

import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.RowRepeats
import com.nuvio.app.features.home.RowTitle
import com.nuvio.app.features.home.RowToCompare
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.home.toCompare

/**
 * Decides which add-on rows on Home are anime or Asian-drama rows. Those rows move into the
 * Ani-drama tab (unless the user chose to keep them on Home too).
 */
object AniDramaRows {

    private val animeWords = listOf(
        "anime", "kitsu", "anilist", "myanimelist", "my anime list", "donghua",
        "crunchyroll", "hidive",
    )
    private val koreanWords = listOf("k-drama", "kdrama", "k drama", "korean", "korea")
    private val chineseWords = listOf("c-drama", "cdrama", "c drama", "chinese", "china", "mandarin", "wuxia", "xianxia")
    private val japaneseWords = listOf("j-drama", "jdrama", "j drama", "japanese drama", "dorama", "japan")
    private val asianWords = listOf("asian drama", "asian series", "mydramalist", "dramacool", "kisskh", "viki")

    // Fenrir: Asian streaming services, so their rows (iQIYI - Movies, WeTV - Series…) move too.
    private val koreanServices = listOf("kocowa", "tving", "wavve", "coupang", " viu ", "viu -", "ondemandkorea")
    private val chineseServices = listOf("iqiyi", "iq.com", "wetv", "youku", "tencent", "mgtv", "mango tv", "bilibili")
    private val japaneseServices = listOf("abema", "u-next", "unext", "tver", "fod ", "hulu japan")

    /** Which side of the tab a Home row belongs to, or null if it stays on Home. */
    fun regionOf(section: HomeCatalogSection): AniDramaRegion? {
        val type = section.target.contentType.lowercase()
        val text = " ${section.title} ${section.subtitle} ${section.addonName} ".lowercase()
        if (type == "anime" || animeWords.any { it in text }) return AniDramaRegion.Anime
        // owner Dec 20: an add-on that declares itself anime-only (anime ids like kitsu:/mal:, no IMDb ids, or only
        // the "anime" type) moves even when its name and row titles don't say "anime"
        val manifest = runCatching {
            com.nuvio.app.features.addons.AddonRepository.uiState.value.addons
                .firstOrNull { it.displayTitle == section.addonName }?.manifest
        }.getOrNull()
        if (manifest != null && isAnimeManifest(manifest.types, manifest.idPrefixes)) return AniDramaRegion.Anime
        if (koreanWords.any { it in text }) return AniDramaRegion.KDrama
        if (chineseWords.any { it in text }) return AniDramaRegion.CDrama
        if (japaneseWords.any { it in text }) return AniDramaRegion.JDrama
        if (koreanServices.any { it in text }) return AniDramaRegion.KDrama
        if (chineseServices.any { it in text }) return AniDramaRegion.CDrama
        if (japaneseServices.any { it in text }) return AniDramaRegion.JDrama
        if (asianWords.any { it in text }) return AniDramaRegion.KDrama
        return null
    }

    private val animePrefixes = listOf("kitsu", "mal", "anilist", "anidb")

    /** The add-on says it's anime-only: anime id prefixes and no IMDb ones, or the "anime" type and nothing else. */
    fun isAnimeManifest(types: List<String>, idPrefixes: List<String>): Boolean {
        val p = idPrefixes.map { it.lowercase() }
        if (p.isNotEmpty() && p.none { it.startsWith("tt") } && p.any { pre -> animePrefixes.any { pre.startsWith(it) } }) return true
        val t = types.map { it.lowercase() }
        return t.isNotEmpty() && t.all { it == "anime" }
    }

    /** Home rows that belong to [region]. */
    fun sectionsFor(region: AniDramaRegion, sections: List<HomeCatalogSection>): List<HomeCatalogSection> =
        sections.filter { regionOf(it) == region }

    /** Add-on rows of [region] that aren't already on the page, in [above] (MugiVerse's own rows) or in an earlier add-on row. */
    fun splitFor(
        page: RowRepeats.Page, loading: Boolean,
        region: AniDramaRegion, sections: List<HomeCatalogSection>, above: List<Pair<String, List<AniDramaItem>>>, keep: Set<String> = emptySet(),
    ): RowRepeats.Split<HomeCatalogSection> = page.split(
        sectionsFor(region, sections).map { it.toCompare(keep) },
        above.map { (title, items) -> RowToCompare(title, title, items.take(20).map { RowTitle(it.matchIds, it.title, it.year?.take(4)?.toIntOrNull(), null) }) },
        choices = listOf(region, keep, above.map { it.first }), loading = loading,
    ) { it.key }

    /**
     * Home without the moved rows. Hero banner items that only came from moved rows are dropped
     * too, so anime and dramas don't keep showing up at the top of Home.
     */
    fun filterHome(state: HomeUiState, tabAvailable: Boolean, keepRowsOnHome: Boolean): HomeUiState {
        if (!tabAvailable || keepRowsOnHome) return state
        val (moved, kept) = state.sections.partition { regionOf(it) != null }
        if (moved.isEmpty()) return state
        val keptKeys = kept.flatMapTo(HashSet()) { section -> section.items.map { it.stableKey() } }
        val movedKeys = moved.flatMapTo(HashSet()) { section -> section.items.map { it.stableKey() } }
        val hero = state.heroItems.filter { item ->
            val key = item.stableKey()
            key !in movedKeys || key in keptKeys
        }
        return state.copy(sections = kept, heroItems = hero)
    }
}

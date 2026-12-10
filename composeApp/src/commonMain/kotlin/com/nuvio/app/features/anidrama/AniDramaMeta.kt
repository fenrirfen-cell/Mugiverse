package com.nuvio.app.features.anidrama

import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.addons.supportsResource
import com.nuvio.app.features.home.MetaPreview

/**
 * Turns an Ani-drama poster into the [MetaPreview] that Nuvio's own detail page, long-press menu
 * and library use. Anime prefers a Kitsu ID when one of your add-ons can show Kitsu pages (that's
 * what most anime stream add-ons expect); otherwise it uses IMDb or TMDB like any other show.
 */
internal fun AniDramaItem.toMetaPreview(): MetaPreview {
    val (type, id) = when (val source = source) {
        is AniDramaSource.Tmdb -> "series" to "tmdb:${source.tmdbId}"
        is AniDramaSource.AniList -> source.preferredId()
    }
    return MetaPreview(
        id = id,
        type = type,
        name = title,
        poster = poster,
        banner = backdrop,
        description = description,
        releaseInfo = year,
        genres = genres,
        rawPosterUrl = poster,
    )
}

private fun AniDramaSource.AniList.preferredId(): Pair<String, String> {
    val manifests = AddonRepository.uiState.value.addons.enabledAddons().mapNotNull { it.manifest }
    val defaultType = if (isMovie) "movie" else "series"
    val typeOrder = if (isMovie) listOf("movie", "anime", "series") else listOf("anime", "series", "movie")

    fun addonType(id: String): String? =
        typeOrder.firstOrNull { type -> manifests.any { it.supportsResource("meta", type, id) } }

    kitsuId?.let { kitsu ->
        val id = "kitsu:$kitsu"
        addonType(id)?.let { return it to id }
    }
    imdbId?.let { return defaultType to it }
    tmdbId?.let { return defaultType to "tmdb:$it" }
    val aniListId = "anilist:$aniListId"
    addonType(aniListId)?.let { return it to aniListId }
    malId?.let { mal ->
        val id = "mal:$mal"
        addonType(id)?.let { return it to id }
    }
    kitsuId?.let { return "anime" to "kitsu:$it" }
    return "anime" to aniListId
}

/**
 * Atlas: open an anime AniList doesn't list, by its exact catalog ids ("kitsu", "mal", "imdb", "tmdbTv",
 * "tmdbMovie"), preferring an id an installed addon serves. Null when no id is given (never by title).
 */
fun atlasCatalogPreview(ids: Map<String, String>, isMovie: Boolean, title: String, poster: String?): com.nuvio.app.features.home.MetaPreview? {
    val manifests = AddonRepository.uiState.value.addons.enabledAddons().mapNotNull { it.manifest }
    val typeOrder = if (isMovie) listOf("movie", "anime", "series") else listOf("anime", "series", "movie")
    fun addonType(id: String): String? = typeOrder.firstOrNull { type -> manifests.any { it.supportsResource("meta", type, id) } }
    val defaultType = if (isMovie) "movie" else "series"
    val candidates = listOfNotNull(
        ids["kitsu"]?.let { "kitsu:$it" }, ids["mal"]?.let { "mal:$it" }, ids["imdb"],
        ids["tmdbTv"]?.let { "tmdb:$it" }, ids["tmdbMovie"]?.let { "tmdb:$it" },
    )
    if (candidates.isEmpty()) return null
    val (type, id) = candidates.firstNotNullOfOrNull { c -> addonType(c)?.let { it to c } }
        ?: ids["imdb"]?.let { defaultType to it }
        ?: (ids["tmdbTv"] ?: ids["tmdbMovie"])?.let { defaultType to "tmdb:$it" }
        ?: ("anime" to candidates.first())
    return com.nuvio.app.features.home.MetaPreview(id = id, type = type, name = title, poster = poster, rawPosterUrl = poster)
}

/**
 * Is a released anime actually reachable through YOUR installed add-ons? "Released" (a catalog fact) is not
 * "available": this checks whether an enabled add-on declares streams for one of the anime's exact ids (AniList,
 * Kitsu, MyAnimeList, IMDb, TMDB). It doesn't open streams, so a supporting add-on can still have none for it.
 */
enum class AtlasWatchAccess(val label: String) {
    ADDON_SUPPORTS("Your add-ons can play this"),
    NO_ADDON("None of your add-ons cover this"),
    NO_IDS("Not checked"),
}

fun atlasWatchAccess(ids: Map<String, String>, isMovie: Boolean): AtlasWatchAccess {
    val candidates = listOfNotNull(
        ids["al"]?.let { "anilist:$it" }, ids["kitsu"]?.let { "kitsu:$it" }, ids["mal"]?.let { "mal:$it" }, ids["imdb"],
        ids["tmdbTv"]?.let { "tmdb:$it" }, ids["tmdbMovie"]?.let { "tmdb:$it" },
    )
    if (candidates.isEmpty()) return AtlasWatchAccess.NO_IDS
    val manifests = AddonRepository.uiState.value.addons.enabledAddons().mapNotNull { it.manifest }
    val types = if (isMovie) listOf("movie", "anime") else listOf("anime", "series")
    val ok = candidates.any { id -> types.any { t -> manifests.any { it.supportsResource("stream", t, id) } } }
    return if (ok) AtlasWatchAccess.ADDON_SUPPORTS else AtlasWatchAccess.NO_ADDON
}

/** Atlas: open an AniList entry the same way Ani-Drama does (its own addon id matching). */
fun atlasAniListPreview(aniListId: Int, malId: Int?, isMovie: Boolean, title: String, poster: String?): com.nuvio.app.features.home.MetaPreview =
    AniDramaItem(
        key = "anilist:$aniListId",
        title = title,
        poster = poster,
        backdrop = null,
        source = AniDramaSource.AniList(aniListId = aniListId, malId = malId, isMovie = isMovie),
    ).toMetaPreview()

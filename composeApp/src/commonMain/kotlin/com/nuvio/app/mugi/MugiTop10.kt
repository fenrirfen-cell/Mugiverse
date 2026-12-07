package com.nuvio.app.mugi

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Modern Top 10: TMDB's weekly trending ranking (a real ranking, so it doesn't just repeat the
 * first add-on catalog shown right below it). Uses the app's TMDB key; cached 6 hours. Provider
 * catalogs are untouched. Empty on failure, then Home falls back to the old first-catalog Top 10.
 */
object MugiTop10 {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    suspend fun trending(kind: WatchKind): List<MetaPreview> = runCatching {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return emptyList()
        val media = if (kind == WatchKind.MOVIES) "movie" else "tv"
        val text = AniDramaDiskCache.text("top10|trending/$media/week", 6 * AniDramaDiskCache.HOUR, survivesRefresh = true) {
            httpGetText("https://api.themoviedb.org/3/trending/$media/week?api_key=$key&language=en-US")
        }
        json.decodeFromString<Page>(text).results
            .filter { r -> kind == WatchKind.MOVIES || r.genreIds.none { it == 16 } } // anime has its own section
            .mapNotNull { r ->
                val name = r.title ?: r.name ?: return@mapNotNull null
                MetaPreview(
                    id = "tmdb:${r.id}", type = if (kind == WatchKind.MOVIES) "movie" else "series", name = name,
                    poster = r.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" },
                )
            }.take(10)
    }.getOrDefault(emptyList())

    @Serializable private data class Page(val results: List<Result> = emptyList())
    @Serializable private data class Result(
        val id: Int,
        val title: String? = null,
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    )
}

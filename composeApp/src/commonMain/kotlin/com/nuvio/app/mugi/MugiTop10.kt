package com.nuvio.app.mugi

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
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

    private val genreNames = mapOf(
        28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family", 14 to "Fantasy",
        36 to "History", 27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller", 10752 to "War", 37 to "Western",
        10759 to "Action", 10762 to "Kids", 10764 to "Reality", 10765 to "Sci-Fi", 10766 to "Soap", 10767 to "Talk", 10768 to "War",
    )

    /** With the ids add-ons and My List use ("tt…"), so a saved title shows as saved. A title without one keeps TMDB's. */
    suspend fun trending(kind: WatchKind): List<MetaPreview> {
        val ranked = ranking(kind)
        if (ranked.isEmpty()) return ranked
        return withTimeoutOrNull(5_000) {
            coroutineScope {
                ranked.map { m ->
                    async {
                        val own = try { TmdbService.tmdbToImdb(m.id.substringAfter(':').toInt(), m.type) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
                        if (own != null && own.startsWith("tt")) m.copy(id = own) else m
                    }
                }.awaitAll()
            }
        } ?: ranked
    }

    private suspend fun ranking(kind: WatchKind): List<MetaPreview> = runCatching {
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
                    // for the big card, which shows the same ranking
                    banner = r.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" },
                    releaseInfo = (r.releaseDate ?: r.firstAirDate)?.take(4)?.takeIf { it.length == 4 },
                    imdbRating = r.voteAverage?.takeIf { it > 0 }?.let { ((it * 10).toInt() / 10.0).toString() },
                    genres = r.genreIds.mapNotNull { genreNames[it] }.distinct().take(2),
                )
            }.take(10)
    }.getOrDefault(emptyList())

    @Serializable private data class Page(val results: List<Result> = emptyList())
    @Serializable private data class Result(
        val id: Int,
        val title: String? = null,
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        @SerialName("first_air_date") val firstAirDate: String? = null,
        @SerialName("vote_average") val voteAverage: Double? = null,
        @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    )
}

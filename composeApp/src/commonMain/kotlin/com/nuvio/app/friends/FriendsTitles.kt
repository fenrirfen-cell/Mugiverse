package com.nuvio.app.friends

import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.mugi.MugiDiscover
import com.nuvio.app.mugi.WatchKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A public catalog title for a Watch Party. [mediaType] is "movie" or "tv". */
data class FriendsTitle(val mediaKey: String, val mediaType: String, val title: String, val poster: String?, val season: Int? = null, val episode: Int? = null)

/** Titles a Watch Party can start with. They stay on this phone until the person picks one. */
object FriendsTitles {
    /** Continue watching, newest first: only titles the public catalog knows and doesn't mark as adult. */
    suspend fun recent(): List<FriendsTitle> = coroutineScope {
        WatchProgressRepository.continueWatching().distinctBy { it.parentMetaId }.take(12).map { e ->
            async {
                val (key, adult) = runCatching { TmdbService.publicCatalogCheck(e.parentMetaId, e.parentMetaType) }.getOrNull() ?: return@async null
                if (adult == true) return@async null
                val movie = key.startsWith("tmdb:movie:")
                FriendsTitle(key, if (movie) "movie" else "tv", e.title, e.poster, if (movie) null else e.seasonNumber, if (movie) null else e.episodeNumber)
            }
        }.awaitAll().filterNotNull().distinctBy { it.mediaKey }
    }

    /** Movies and shows (anime included) mixed, each list's best match first. */
    suspend fun search(query: String): List<FriendsTitle> = coroutineScope {
        val movies = async { MugiDiscover.tmdbSearch(WatchKind.MOVIES, query) }
        val shows = async { MugiDiscover.tmdbSearch(WatchKind.TV_SHOWS, query, withAnime = true) }
        val m = movies.await().map { FriendsTitle("tmdb:movie:" + it.id.removePrefix("tmdb:"), "movie", it.name, it.poster) }
        val s = shows.await().map { FriendsTitle("tmdb:tv:" + it.id.removePrefix("tmdb:"), "tv", it.name, it.poster) }
        (0 until maxOf(m.size, s.size)).flatMap { i -> listOfNotNull(s.getOrNull(i), m.getOrNull(i)) }.take(20)
    }

    suspend fun poster(mediaKey: String): String? {
        val parts = mediaKey.split(':')
        if (parts.size != 3 || parts[0] != "tmdb") return null
        return TmdbService.posterFor(parts[1], parts[2])
    }
}

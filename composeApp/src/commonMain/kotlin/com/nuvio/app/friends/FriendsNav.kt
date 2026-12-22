package com.nuvio.app.friends

import com.nuvio.app.core.deeplink.AppDeepLinkRepository

/** Opening app screens for a Friends public id ("tmdb:movie:603", "tmdb:tv:1399", "imdb:tt…", "kitsu:…"). */
object FriendsNav {
    /** The app's own type and id for a public id: the same ones [openTitle] opens. */
    suspend fun metaFor(mediaKey: String, mediaType: String? = null): Pair<String, String>? {
        val parts = mediaKey.split(':')
        return when (parts.firstOrNull()) {
            "tmdb" -> {
                val type = if (parts.getOrNull(1) == "movie") "movie" else "series"
                val tmdbId = parts.getOrNull(2)?.toIntOrNull() ?: return null
                val imdb = runCatching { com.nuvio.app.features.tmdb.TmdbService.tmdbToImdb(tmdbId, if (type == "movie") "movie" else "tv") }.getOrNull()
                type to (imdb ?: "tmdb:$tmdbId")
            }
            "imdb" -> parts.getOrNull(1)?.let { (if (mediaType == "movie") "movie" else "series") to it }
            else -> null // anime trackers number their episodes their own way: those open the title page
        }
    }

    /** Opens the title page; the person chooses their own source there (Watch Together never shares one). */
    suspend fun openTitle(mediaKey: String, mediaType: String? = null) {
        val parts = mediaKey.split(':')
        when (parts.firstOrNull()) {
            "tmdb" -> {
                val type = if (parts.getOrNull(1) == "movie") "movie" else "series"
                val tmdbId = parts.getOrNull(2)?.toIntOrNull() ?: return
                // most catalogs know IMDb ids best; fall back to the TMDB id
                val imdb = runCatching {
                    com.nuvio.app.features.tmdb.TmdbService.tmdbToImdb(tmdbId, if (type == "movie") "movie" else "tv")
                }.getOrNull()
                AppDeepLinkRepository.openMeta(type, imdb ?: "tmdb:$tmdbId")
            }
            "imdb" -> AppDeepLinkRepository.openMeta(if (mediaType == "movie") "movie" else "series", parts.getOrNull(1) ?: return)
            else -> AppDeepLinkRepository.openMeta(if (mediaType == "movie") "movie" else "series", mediaKey)
        }
    }
}

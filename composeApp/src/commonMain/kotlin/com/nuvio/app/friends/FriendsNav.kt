package com.nuvio.app.friends

import com.nuvio.app.core.deeplink.AppDeepLinkRepository

/** Opening app screens for a Friends public id ("tmdb:movie:603", "tmdb:tv:1399", "imdb:tt…", "kitsu:…"). */
object FriendsNav {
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

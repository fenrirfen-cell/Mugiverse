package com.nuvio.app.features.tmdb

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object TmdbService {
    private val log = Logger.withTag("TmdbService")
    private val json = Json { ignoreUnknownKeys = true }
    private val imdbToTmdbCache = linkedMapOf<String, String>()
    private val tmdbToImdbCache = linkedMapOf<String, String>()
    private val cacheMutex = Mutex()

    suspend fun ensureTmdbId(videoId: String, mediaType: String, fallbackImdbId: String? = null): String? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey()

        val normalized = videoId
            .removePrefix("tmdb:")
            .removePrefix("movie:")
            .removePrefix("series:")
            .substringBefore(':')
            .substringBefore('/')
            .trim()

        if (normalized.isBlank()) return null
        if (normalized.all(Char::isDigit)) return normalized
        if (normalized.startsWith("tt", ignoreCase = true)) {
            return imdbToTmdb(imdbId = normalized, mediaType = mediaType, apiKey = apiKey)
        }

        // Fallback: use the IMDB ID supplied by the addon's meta response
        val normalizedFallback = fallbackImdbId
            ?.trim()
            ?.substringBefore(':')
            ?.takeIf { it.startsWith("tt", ignoreCase = true) }
        if (normalizedFallback != null) {
            return imdbToTmdb(imdbId = normalizedFallback, mediaType = mediaType, apiKey = apiKey)
        }

        return null
    }

    suspend fun tmdbToImdb(tmdbId: Int, mediaType: String): String? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey()

        val cacheKey = "$tmdbId:${normalizeMediaType(mediaType)}"
        cacheMutex.withLock {
            tmdbToImdbCache[cacheKey]?.let { return it }
        }

        val endpoint = when (normalizeMediaType(mediaType)) {
            "tv" -> "tv/$tmdbId/external_ids"
            else -> "movie/$tmdbId/external_ids"
        }
        val body = fetch<TmdbExternalIdsResponse>(endpoint = endpoint, apiKey = apiKey) ?: return null
        val imdbId = body.imdbId?.trim()?.takeIf(String::isNotBlank) ?: return null

        cacheMutex.withLock {
            tmdbToImdbCache[cacheKey] = imdbId
            imdbToTmdbCache["$imdbId:${normalizeMediaType(mediaType)}"] = tmdbId.toString()
        }
        return imdbId
    }

    private suspend fun imdbToTmdb(imdbId: String, mediaType: String, apiKey: String): String? {
        val normalizedType = normalizeMediaType(mediaType)
        val cacheKey = "$imdbId:$normalizedType"
        cacheMutex.withLock {
            imdbToTmdbCache[cacheKey]?.let { return it }
        }

        val body = fetch<TmdbFindResponse>(
            endpoint = "find/$imdbId",
            apiKey = apiKey,
            query = mapOf("external_source" to "imdb_id"),
        ) ?: return null

        val resultId = when (normalizedType) {
            "movie" -> body.movieResults.firstOrNull()?.id
            "tv" -> body.tvResults.firstOrNull()?.id
            else -> body.movieResults.firstOrNull()?.id ?: body.tvResults.firstOrNull()?.id
        }?.takeIf { it > 0 }?.toString()

        if (resultId != null) {
            cacheMutex.withLock {
                imdbToTmdbCache[cacheKey] = resultId
                tmdbToImdbCache["$resultId:$normalizedType"] = imdbId
            }
        } else {
            log.d { "No TMDB ID found for $imdbId ($normalizedType)" }
        }

        return resultId
    }

    private suspend inline fun <reified T> fetch(
        endpoint: String,
        apiKey: String,
        query: Map<String, String> = emptyMap(),
    ): T? {
        val url = buildTmdbUrl(endpoint = endpoint, apiKey = apiKey, query = query)
        return runCatching {
            json.decodeFromString<T>(httpGetText(url))
        }.onFailure { error ->
            log.w { "TMDB request failed for $endpoint: ${error.message}" }
        }.getOrNull()
    }

    @kotlinx.serialization.Serializable
    private data class MugiAdultOnly(val adult: Boolean? = null, val title: String? = null, val name: String? = null)

    private val catalogCheckCache = HashMap<String, Pair<String, Boolean?>?>()
    private val catalogNames = HashMap<String, String>()

    /** TMDB's own name for a title [publicCatalogCheck] already checked: what friends may see, never a file or source name. */
    fun publicCatalogName(catalogId: String): String? = catalogNames[catalogId]

    /**
     * MugiVerse Friends: the public catalog id ("tmdb:movie:603" / "tmdb:tv:1399") and TMDB's adult flag for a title,
     * or null when it has no TMDB match. The adult flag is null when TMDB couldn't be reached (Watch Together then
     * treats the title as unchecked and doesn't sync it).
     */
    suspend fun publicCatalogCheck(videoId: String, mediaType: String): Pair<String, Boolean?>? {
        // anime and Asian dramas are TV on TMDB unless they're films
        val type = if (normalizeMediaType(mediaType) == "movie") "movie" else "tv"
        val key = "$type:$videoId"
        if (catalogCheckCache.containsKey(key)) return catalogCheckCache[key]
        val tmdbId = ensureTmdbId(videoId, type) ?: return null.also { catalogCheckCache[key] = null }
        val apiKey = TmdbSettingsRepository.effectiveApiKey()
        val adult = if (apiKey.isBlank()) null else fetch<MugiAdultOnly>(endpoint = "$type/$tmdbId", apiKey = apiKey)?.let {
            (it.title ?: it.name)?.trim()?.takeIf(String::isNotEmpty)?.let { name -> catalogNames["tmdb:$type:$tmdbId"] = name }
            it.adult ?: false
        }
        val result = "tmdb:$type:$tmdbId" to adult
        if (adult != null) catalogCheckCache[key] = result
        return result
    }

    @kotlinx.serialization.Serializable
    private data class MugiPosterOnly(@kotlinx.serialization.SerialName("poster_path") val posterPath: String? = null)

    private val posterCache = HashMap<String, String>()

    /** MugiVerse Friends: the poster for a "movie" or "tv" TMDB id, for shared titles and Watch Party cards. */
    suspend fun posterFor(type: String, tmdbId: String): String? {
        val key = "$type:$tmdbId"
        posterCache[key]?.let { return it }
        val apiKey = TmdbSettingsRepository.effectiveApiKey()
        if (apiKey.isBlank() || (type != "movie" && type != "tv") || !tmdbId.all(Char::isDigit)) return null
        val url = fetch<MugiPosterOnly>(endpoint = "$type/$tmdbId", apiKey = apiKey)?.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" } ?: return null
        posterCache[key] = url
        return url
    }

    private val backdropCache = HashMap<String, String?>()

    /**
     * A landscape backdrop with no words on it (TMDB images with no language), for banners that
     * show the title separately. Null when there isn't one or it can't be fetched.
     */
    suspend fun textlessBackdrop(videoId: String, mediaType: String): String? {
        val key = "$mediaType:$videoId"
        backdropCache[key]?.let { return it }
        if (backdropCache.containsKey(key)) return null
        val type = normalizeMediaType(mediaType)
        val tmdbId = ensureTmdbId(videoId, type) ?: return null
        val apiKey = TmdbSettingsRepository.effectiveApiKey()
        if (apiKey.isBlank()) return null
        val body = fetch<MugiTmdbImagesResponse>(
            endpoint = "$type/$tmdbId/images",
            apiKey = apiKey,
            query = mapOf("include_image_language" to "null"),
        )
        val best = body?.backdrops.orEmpty()
            .filter { it.iso6391 == null && it.width >= 1000 }
            .maxByOrNull { it.voteAverage * 10 + it.voteCount.coerceAtMost(50) / 10.0 }
            ?: body?.backdrops.orEmpty().firstOrNull { it.iso6391 == null }
        val url = best?.filePath?.let { "https://image.tmdb.org/t/p/w1280$it" }
        backdropCache[key] = url
        return url
    }

    internal fun normalizeMediaType(mediaType: String): String =
        when (mediaType.trim().lowercase()) {
            "movie", "film" -> "movie"
            "tv", "series", "show", "tvshow" -> "tv"
            else -> mediaType.trim().lowercase()
        }
}

internal fun buildTmdbUrl(
    endpoint: String,
    apiKey: String,
    query: Map<String, String> = emptyMap(),
): String {
    val params = linkedMapOf("api_key" to apiKey)
    query.forEach { (key, value) ->
        if (value.isNotBlank()) {
            params[key] = value
        }
    }
    return buildString {
        append("https://api.themoviedb.org/3/")
        append(endpoint.removePrefix("/"))
        if (params.isNotEmpty()) {
            append("?")
            append(params.entries.joinToString("&") { (key, value) -> "$key=$value" })
        }
    }
}

@Serializable
private data class TmdbFindResponse(
    @SerialName("movie_results") val movieResults: List<TmdbExternalResult> = emptyList(),
    @SerialName("tv_results") val tvResults: List<TmdbExternalResult> = emptyList(),
)

@Serializable
private data class TmdbExternalResult(
    val id: Int,
)

@Serializable
private data class TmdbExternalIdsResponse(
    @SerialName("imdb_id") val imdbId: String? = null,
)


@Serializable
private data class MugiTmdbImagesResponse(val backdrops: List<MugiTmdbImage> = emptyList())

@Serializable
private data class MugiTmdbImage(
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("iso_639_1") val iso6391: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
)

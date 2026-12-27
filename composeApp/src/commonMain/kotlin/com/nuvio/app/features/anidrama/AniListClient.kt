package com.nuvio.app.features.anidrama

import co.touchlab.kermit.Logger
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Reads anime lists from AniList's free GraphQL API (no account or key needed). */
internal object AniListClient {
    private val log = Logger.withTag("AniList")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    /** AniList's genres, minus adult ones. */
    val genres = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy", "Horror", "Mahou Shoujo", "Mecha",
        "Music", "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural",
        "Thriller",
    )

    private const val MEDIA_FIELDS = """
        id idMal format status episodes averageScore seasonYear genres
        title { romaji english userPreferred }
        coverImage { extraLarge large }
        bannerImage
        description(asHtml: false)
        nextAiringEpisode { episode airingAt }
        startDate { year month day }
    """

    private const val PAGE_QUERY = """
        query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}sort: [MediaSort], ${'$'}status: MediaStatus,
               ${'$'}season: MediaSeason, ${'$'}seasonYear: Int, ${'$'}genre: String, ${'$'}country: CountryCode,
               ${'$'}startGreater: FuzzyDateInt, ${'$'}startLesser: FuzzyDateInt, ${'$'}format: MediaFormat) {
          Page(page: ${'$'}page, perPage: ${'$'}perPage) {
            pageInfo { hasNextPage }
            media(type: ANIME, isAdult: false, sort: ${'$'}sort, status: ${'$'}status, season: ${'$'}season,
                  seasonYear: ${'$'}seasonYear, genre: ${'$'}genre, countryOfOrigin: ${'$'}country,
                  startDate_greater: ${'$'}startGreater, startDate_lesser: ${'$'}startLesser, format: ${'$'}format) {
              $MEDIA_FIELDS
            }
          }
        }
    """

    private const val SCHEDULE_QUERY = """
        query (${'$'}page: Int, ${'$'}from: Int, ${'$'}to: Int, ${'$'}sort: [AiringSort]) {
          Page(page: ${'$'}page, perPage: 50) {
            pageInfo { hasNextPage }
            airingSchedules(airingAt_greater: ${'$'}from, airingAt_lesser: ${'$'}to, sort: ${'$'}sort) {
              episode airingAt
              media { isAdult countryOfOrigin $MEDIA_FIELDS }
            }
          }
        }
    """

    data class MediaQuery(
        val sort: String,
        val status: String? = null,
        val season: AnimeSeason? = null,
        val seasonYear: Int? = null,
        val genre: String? = null,
        /** Only shows starting after / before this date (yyyyMMdd). */
        val startGreater: Int? = null,
        val startLesser: Int? = null,
        /** Show #1, #2... on the posters. */
        val ranked: Boolean = false,
        /** MOVIE, TV... */
        val format: String? = null,
    )

    suspend fun page(query: MediaQuery, page: Int, perPage: Int = 30): Pair<List<AniListMedia>, Boolean>? {
        val variables = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
            put("sort", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(query.sort))))
            query.status?.let { put("status", it) }
            query.season?.let { put("season", it.aniListName) }
            query.seasonYear?.let { put("seasonYear", it) }
            query.genre?.let { put("genre", it) }
            query.startGreater?.let { put("startGreater", it) }
            query.startLesser?.let { put("startLesser", it) }
            query.format?.let { put("format", it) }
            put("country", "JP")
        }
        val response = post<PageEnvelope>(PAGE_QUERY, variables) ?: return null
        val pageData = response.data?.page ?: return null
        return pageData.media to (pageData.pageInfo?.hasNextPage == true)
    }

    /**
     * Several lists in one request (AniList allows 30 a minute for now). [filters] are AniList's own arguments. A list
     * that didn't come back is null, so it can be asked for alone.
     */
    suspend fun lists(filters: List<String>, perPage: Int = 20): List<Pair<List<AniListMedia>, Boolean>?> {
        val parts = filters.mapIndexed { i, filter ->
            "r$i: Page(page: 1, perPage: $perPage) { pageInfo { hasNextPage } media(type: ANIME, isAdult: false, countryOfOrigin: \"JP\", $filter) { $MEDIA_FIELDS } }"
        }
        val data = post<ListsEnvelope>("query { ${parts.joinToString(" ")} }", buildJsonObject {})?.data
        return filters.indices.map { data?.get("r$it")?.let { page -> page.media to (page.pageInfo?.hasNextPage == true) } }
    }

    /** What AniList's readers recommend to people who liked anime [id], best first. */
    suspend fun recommended(id: Int): List<AniListMedia>? =
        post<RecommendedEnvelope>(RECOMMENDED_QUERY, buildJsonObject { put("id", id) })?.data?.media?.recommendations?.nodes
            ?.mapNotNull { it.mediaRecommendation }
            ?.filter { it.isAdult != true && (it.countryOfOrigin ?: "JP") == "JP" }

    private const val RECOMMENDED_QUERY = """
        query (${'$'}id: Int) { Media(id: ${'$'}id, type: ANIME) {
          recommendations(sort: [RATING_DESC], perPage: 25) { nodes { mediaRecommendation { isAdult countryOfOrigin $MEDIA_FIELDS } } }
        } }
    """

    private const val REVIEWS_QUERY = """
        query (${'$'}id: Int, ${'$'}page: Int) { Media(id: ${'$'}id, type: ANIME) {
          format
          reviews(page: ${'$'}page, perPage: 25, sort: [RATING_DESC]) {
            pageInfo { hasNextPage }
            nodes { id summary body(asHtml: false) rating score createdAt private user { name } }
          }
        } }
    """

    /** Reviews of anime [id], most helpful first; null when AniList didn't answer. */
    suspend fun reviews(id: Int, page: Int): AniListReviewed? =
        post<ReviewsEnvelope>(REVIEWS_QUERY, buildJsonObject { put("id", id); put("page", page) })?.data?.media

    private const val MAL_QUERY = """
        query (${'$'}mal: Int) { Media(idMal: ${'$'}mal, type: ANIME) { id } }
    """

    suspend fun idOfMal(mal: Int): Int? = post<MalEnvelope>(MAL_QUERY, buildJsonObject { put("mal", mal) })?.data?.media?.id

    private const val SEARCH_QUERY = """
        query (${'$'}search: String, ${'$'}perPage: Int) {
          Page(page: 1, perPage: ${'$'}perPage) {
            pageInfo { hasNextPage }
            media(type: ANIME, isAdult: false, search: ${'$'}search, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
              $MEDIA_FIELDS
            }
          }
        }
    """

    /** MugiVerse Ani-Drama search: anime only (never regular movies or shows). */
    suspend fun search(text: String, perPage: Int = 30): List<AniListMedia>? {
        val variables = buildJsonObject {
            put("search", text)
            put("perPage", perPage)
        }
        val response = post<PageEnvelope>(SEARCH_QUERY, variables) ?: return null
        return response.data?.page?.media
    }

    private const val NEXT_QUERY = """
        query (${'$'}id: Int) { Media(id: ${'$'}id, type: ANIME) { nextAiringEpisode { episode airingAt } } }
    """

    /** The next episode of one show, or null if none is scheduled. */
    suspend fun nextEpisode(id: Int): AniListNextEpisode? {
        val variables = buildJsonObject { put("id", id) }
        return post<NextEnvelope>(NEXT_QUERY, variables)?.data?.media?.nextAiringEpisode
    }

    /** Null when any of them is missing. */
    private suspend fun schedulePages(pages: List<Int>, from: Long, to: Long, newestFirst: Boolean): List<SchedulePage>? {
        val sort = if (newestFirst) "TIME_DESC" else "TIME"
        val parts = pages.map { n ->
            "p$n: Page(page: $n, perPage: 50) { pageInfo { hasNextPage } airingSchedules(airingAt_greater: ${from.toInt()}, airingAt_lesser: ${to.toInt()}, sort: [$sort]) " +
                "{ episode airingAt media { isAdult countryOfOrigin $MEDIA_FIELDS } } }"
        }
        val data = post<SchedulesEnvelope>("query { ${parts.joinToString(" ")} }", buildJsonObject {})?.data ?: return null
        return pages.map { data["p$it"] ?: return null }
    }

    private suspend fun schedulePage(page: Int, from: Long, to: Long, newestFirst: Boolean): SchedulePage? {
        val variables = buildJsonObject {
            put("page", page)
            put("from", from.toInt())
            put("to", to.toInt())
            put("sort", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(if (newestFirst) "TIME_DESC" else "TIME"))))
        }
        return post<ScheduleEnvelope>(SCHEDULE_QUERY, variables)?.data?.page
    }

    /** Episodes airing between two moments (epoch seconds), Japanese TV only, oldest first. */
    suspend fun schedule(
        fromEpochSeconds: Long,
        toEpochSeconds: Long,
        maxPages: Int = 6,
        newestFirst: Boolean = false,
    ): List<AniListAiring> {
        val all = mutableListOf<AniListAiring>()
        fun keep(page: SchedulePage) {
            all += page.airingSchedules.filter { airing ->
                airing.media?.isAdult != true && (airing.media?.countryOfOrigin ?: "JP") == "JP"
            }
        }
        // several pages in one request (Dec 27): a month is about 24 of them, and AniList takes about 15 requests a minute
        var page = 1
        var together = true
        while (page <= maxPages) {
            val numbers = (page..minOf(maxPages, page + if (maxPages > 6) 3 else 1)).toList()
            val answers = if (together) schedulePages(numbers, fromEpochSeconds, toEpochSeconds, newestFirst) else null
            if (answers == null) {
                // not together, then one by one as before
                together = false
                val one = schedulePage(page, fromEpochSeconds, toEpochSeconds, newestFirst) ?: break
                keep(one)
                if (one.pageInfo?.hasNextPage != true) break
                page++
                continue
            }
            val end = answers.indexOfFirst { it.pageInfo?.hasNextPage != true }
            answers.take(if (end < 0) answers.size else end + 1).forEach(::keep)
            if (end >= 0) break
            page += numbers.size
        }
        return all
    }

    private suspend inline fun <reified T> post(query: String, variables: JsonObject): T? {
        val body = buildJsonObject {
            put("query", query.trimIndent())
            put("variables", variables)
        }.toString()
        return runCatching { json.decodeFromString<T>(AniDramaDiskCache.text("anilist|$body", 2 * AniDramaDiskCache.HOUR, busy = AniListGate::busy) { AniListGate.post(body) }) }
            .onFailure { log.w { "AniList request failed: ${it.message}" } }
            .getOrNull()
    }

    @Serializable
    private data class ListsEnvelope(val data: Map<String, MediaPage?>? = null)

    @Serializable
    private data class RecommendedEnvelope(val data: RecommendedData? = null)

    @Serializable
    private data class RecommendedData(@SerialName("Media") val media: RecommendedMedia? = null)

    @Serializable
    private data class RecommendedMedia(val recommendations: Recommendations? = null)

    @Serializable
    private data class Recommendations(val nodes: List<Recommendation> = emptyList())

    @Serializable
    private data class Recommendation(val mediaRecommendation: AniListMedia? = null)

    @Serializable
    private data class ReviewsEnvelope(val data: ReviewsData? = null)

    @Serializable
    private data class ReviewsData(@SerialName("Media") val media: AniListReviewed? = null)

    @Serializable
    private data class MalEnvelope(val data: MalData? = null)

    @Serializable
    private data class MalData(@SerialName("Media") val media: MalMedia? = null)

    @Serializable
    private data class MalMedia(val id: Int)

    @Serializable
    internal data class PageInfo(val hasNextPage: Boolean = false)

    @Serializable
    private data class PageEnvelope(val data: PageData? = null)

    @Serializable
    private data class PageData(@SerialName("Page") val page: MediaPage? = null)

    @Serializable
    private data class MediaPage(
        val pageInfo: PageInfo? = null,
        val media: List<AniListMedia> = emptyList(),
    )

    @Serializable
    private data class SchedulesEnvelope(val data: Map<String, SchedulePage?>? = null)

    @Serializable
    private data class ScheduleEnvelope(val data: SchedulePageData? = null)

    @Serializable
    private data class SchedulePageData(@SerialName("Page") val page: SchedulePage? = null)

    @Serializable
    private data class SchedulePage(
        val pageInfo: PageInfo? = null,
        val airingSchedules: List<AniListAiring> = emptyList(),
    )

    @Serializable
    private data class NextEnvelope(val data: NextData? = null)

    @Serializable
    private data class NextData(@SerialName("Media") val media: NextMedia? = null)

    @Serializable
    private data class NextMedia(val nextAiringEpisode: AniListNextEpisode? = null)
}

@Serializable
internal data class AniListMedia(
    val id: Int,
    val idMal: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val averageScore: Int? = null,
    val seasonYear: Int? = null,
    val genres: List<String> = emptyList(),
    val title: AniListTitle? = null,
    val coverImage: AniListCover? = null,
    val bannerImage: String? = null,
    val description: String? = null,
    val nextAiringEpisode: AniListNextEpisode? = null,
    val startDate: AniListDate? = null,
    val isAdult: Boolean? = null,
    val countryOfOrigin: String? = null,
) {
    val displayTitle: String
        get() = title?.english?.takeIf { it.isNotBlank() }
            ?: title?.userPreferred?.takeIf { it.isNotBlank() }
            ?: title?.romaji.orEmpty()
}

@Serializable
internal data class AniListReviewed(val format: String? = null, val reviews: AniListReviews? = null)

@Serializable
internal data class AniListReviews(val pageInfo: AniListClient.PageInfo? = null, val nodes: List<AniListReview> = emptyList())

@Serializable
internal data class AniListReview(
    val id: Long,
    val summary: String? = null,
    val body: String? = null,
    /** How many found it helpful, minus those who didn't. */
    val rating: Int? = null,
    /** Out of 100. */
    val score: Int? = null,
    val createdAt: Long? = null,
    @SerialName("private") val hidden: Boolean? = null,
    val user: AniListReviewer? = null,
)

@Serializable
internal data class AniListReviewer(val name: String? = null)

@Serializable
internal data class AniListTitle(
    val romaji: String? = null,
    val english: String? = null,
    val userPreferred: String? = null,
)

@Serializable
internal data class AniListCover(val extraLarge: String? = null, val large: String? = null)

@Serializable
internal data class AniListNextEpisode(val episode: Int, val airingAt: Long)

@Serializable
internal data class AniListDate(val year: Int? = null, val month: Int? = null, val day: Int? = null)

@Serializable
internal data class AniListAiring(
    val episode: Int,
    val airingAt: Long,
    val media: AniListMedia? = null,
)

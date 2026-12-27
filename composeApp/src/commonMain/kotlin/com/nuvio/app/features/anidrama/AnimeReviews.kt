package com.nuvio.app.features.anidrama

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.trakt.TraktAuthRepository
import com.nuvio.app.features.trakt.TraktCommentReview
import com.nuvio.app.features.trakt.TraktCommentsPage
import com.nuvio.app.features.trakt.TraktCommentsRepository
import com.nuvio.app.features.trakt.TraktConnectionMode
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reviews on an anime's page, from AniList (owner, Dec 27). No account needed. Where AniList has none, and for everything
 * that isn't an anime, it's Trakt's comments as before.
 */
internal object AnimeReviews {
    /** Which AniList entry the reviews of this page came from. */
    private val shown = HashMap<String, Int>()

    /** Could this be an anime? Cheap; the id lookup decides. Pure (unit-tested). */
    fun mayBeAnime(id: String, type: String, genres: List<String>): Boolean {
        val head = id.substringBefore(':').lowercase()
        return head in setOf("kitsu", "mal", "myanimelist", "anilist", "anidb") || type.equals("anime", true) ||
            genres.any { it.contains("anim", ignoreCase = true) }
    }

    fun mayBeAnime(meta: MetaDetails) = mayBeAnime(meta.id, meta.type, meta.genres)

    private fun traktReady() = TraktAuthRepository.uiState.value.mode == TraktConnectionMode.CONNECTED

    suspend fun page(meta: MetaDetails, page: Int = 1, forceRefresh: Boolean = false): TraktCommentsPage {
        if (mayBeAnime(meta)) {
            // AniList may ask us to wait a minute: then no reviews this time, or Trakt's
            val found = withTimeoutOrNull(15_000) { fromAniList(meta, page) }
            if (found != null && (page > 1 || found.items.isNotEmpty())) return found
        }
        if (!traktReady()) return TraktCommentsPage(emptyList(), page, 0, 0)
        return TraktCommentsRepository.getCommentsPage(meta, page, forceRefresh)
    }

    private suspend fun fromAniList(meta: MetaDetails, page: Int): TraktCommentsPage? {
        if (page > 1) return shown[meta.id]?.let { id -> AniListClient.reviews(id, page)?.reviews?.toPage(page) ?: TraktCommentsPage(emptyList(), page, page, 0) }
        shown.remove(meta.id)
        val ids = AniListIds.of(meta.id).ifEmpty { meta.imdbId?.let { AniListIds.of(it) }.orEmpty() }
        // TMDB numbers its films and its series apart, so the same number can be another title
        val sure = AniListIds.lookup(meta.id)?.first.let { it != null && it != "tmdb" }
        val movie = meta.type.equals("movie", true)
        for (id in ids.take(3)) {
            val entry = AniListClient.reviews(id, 1) ?: continue
            if (!sure && (entry.format == "MOVIE") != movie) continue
            val found = entry.reviews?.toPage(1) ?: continue
            if (found.items.isEmpty()) continue
            shown[meta.id] = id
            return found
        }
        return null
    }

    private fun AniListReviews.toPage(page: Int): TraktCommentsPage {
        val items = nodes.filter { it.hidden != true }.mapNotNull { it.toReview() }
        return TraktCommentsPage(items, page, if (pageInfo?.hasNextPage == true) page + 1 else page, items.size)
    }

    internal fun AniListReview.toReview(): TraktCommentReview? {
        val text = plain(body.orEmpty())
        val short = plain(summary.orEmpty())
        if (text.isBlank() && short.isBlank()) return null
        return TraktCommentReview(
            id = id,
            authorDisplayName = user?.name?.takeIf { it.isNotBlank() } ?: "AniList reader",
            comment = text.ifBlank { short },
            containsInlineSpoilers = body.orEmpty().contains("~!") || summary.orEmpty().contains("~!"),
            review = true,
            likes = (rating ?: 0).coerceAtLeast(0),
            rating = score?.takeIf { it > 0 }?.let { ((it + 5) / 10).coerceIn(1, 10) },
            createdAt = createdAt?.let { AniDramaTime.isoFromEpochDay(it / 86_400) },
            summary = short.takeIf { it.isNotBlank() },
            fromAniList = true,
        )
    }

    private val PICTURE = Regex("(?is)(img|webm|youtube)\\d*%?\\([^)]*\\)|!\\[[^\\]]*\\]\\([^)]*\\)")
    private val LINK = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
    private val TAG = Regex("(?s)<[^>]+>")
    private val MARKS = Regex("~~~|~!|!~|\\*\\*|__|~~|`|(?m)^\\s*(#{1,6}|>|-{3,}|\\*{3,})\\s*")

    /** AniList's own way of writing (pictures, bold, centered, links) as plain text; paragraphs stay. Pure (unit-tested). */
    internal fun plain(text: String): String = text
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(PICTURE, "").replace(LINK, "$1").replace(TAG, "").replace(MARKS, "")
        .replace("&quot;", "\"").replace("&#039;", "'").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace("\r", "").replace(Regex("[ \t]+"), " ").replace(Regex(" ?\n ?"), "\n").replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

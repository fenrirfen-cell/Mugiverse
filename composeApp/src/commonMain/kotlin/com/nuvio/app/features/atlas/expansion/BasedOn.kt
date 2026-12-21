package com.nuvio.app.features.atlas.expansion

/**
 * "Based on a manga / novel / manhwa / manhua" for anime title pages. Read only from the Knowledge Base shipped
 * in the app (works offline, nothing is sent anywhere). Shown only when every source work listed for the anime
 * is the same kind; nothing is ever guessed from titles, and no label means "unknown", never "original".
 */
data class BasedOnInfo(val label: String, val workAniList: Int, val workTitle: String?)

/** The label for a source kind, or null for kinds we don't name. */
internal fun basedOnLabel(kind: String?): String? = when (kind?.lowercase()) {
    "manga", "oneshot" -> "Based on a manga"
    "novel", "light_novel", "lightnovel" -> "Based on a novel"
    "manhwa" -> "Based on a manhwa"
    "manhua" -> "Based on a manhua"
    else -> null
}

/**
 * How a title page's id is looked up in the Knowledge Base: ("anilist", id) direct, or an external id kind the
 * KB maps one-to-one ("imdb", "tmdbTv", "tmdbMovie"). Null when the id can't be looked up.
 */
internal fun knowledgeBaseKey(metaId: String, type: String): Pair<String, String>? {
    val id = metaId.trim()
    val movie = type.equals("movie", ignoreCase = true)
    fun digits(s: String) = s.takeWhile { it.isDigit() }.takeIf { it.isNotEmpty() }
    return when {
        id.startsWith("anilist:") -> digits(id.removePrefix("anilist:"))?.let { "anilist" to it }
        id.startsWith("tt") -> digits(id.removePrefix("tt"))?.let { "imdb" to "tt$it" }
        id.startsWith("tmdb:tv:") -> digits(id.removePrefix("tmdb:tv:"))?.let { "tmdbTv" to it }
        id.startsWith("tmdb:movie:") -> digits(id.removePrefix("tmdb:movie:"))?.let { "tmdbMovie" to it }
        id.startsWith("tmdb:") -> digits(id.removePrefix("tmdb:"))?.let { (if (movie) "tmdbMovie" else "tmdbTv") to it }
        else -> null
    }
}

/** The one source work and its kind, only when all listed works share one known kind. */
internal fun singleSource(works: List<Int>, kindOf: (Int) -> String?): Pair<Int, String>? {
    if (works.isEmpty()) return null
    val kinds = works.map { kindOf(it) }
    if (kinds.any { it == null }) return null
    val labels = kinds.map { basedOnLabel(it) }.distinct()
    if (labels.size != 1 || labels.first() == null) return null
    return works.first() to kinds.first()!!
}

object BasedOn {
    private val cache = HashMap<String, BasedOnInfo?>()

    suspend fun lookup(metaId: String, type: String): BasedOnInfo? {
        val (kind, value) = knowledgeBaseKey(metaId, type) ?: return null
        val cacheKey = "$kind:$value"
        if (cache.containsKey(cacheKey)) return cache[cacheKey]
        // off the main thread: the first lookup builds the KB's id index (never slows the title page)
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching {
            val anime = if (kind == "anilist") value.toIntOrNull() else KnowledgeBase.aniListForExternal(kind, value)
            anime?.let { a ->
                val works = KnowledgeBase.basedOn(a)
                val kinds = works.associateWith { KnowledgeBase.workKind(it) }
                singleSource(works) { kinds[it] }?.let { (work, k) ->
                    BasedOnInfo(basedOnLabel(k)!!, work, KnowledgeBase.workTitle(work))
                }
            }
        }.getOrNull() }
        cache[cacheKey] = result
        return result
    }
}

package com.nuvio.app.voyage

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class DailyVoyageActivity(val day: Long, val readingMinutes: Int, val watchingMinutes: Int)

data class CaptainStats(
    val currentStreak: Int,
    val bestStreak: Int,
    val chaptersRead: Int,
    val booksCompleted: Int,
    val readingMinutes: Long,
    val watchingMinutes: Long,
    val moviesCompleted: Int,
    val episodesCompleted: Int,
    val animeEpisodesCompleted: Int,
    val favoriteGenre: String?,
    val favoriteGenreShare: Int?,
    val weeklyActivity: List<DailyVoyageActivity>,
    val activeDays: Int,
    val hasAnyData: Boolean,
)

/** Everything the stats are made from (all real, all local). */
data class VoyageInputs(
    val read: ReadSnapshot?,
    val watched: List<WatchedItem>,
    val progress: List<WatchProgressEntry>,
    val watchLog: Map<Long, Pair<Long, Long>>,
    val library: List<LibraryItem>,
    val watchDownloadsCompleted: Int,
    val fullyWatchedSeries: Int,
)

private fun WatchedItem.mode(): VoyageMode = voyageModeForWatch(id, type)
private fun WatchedItem.isMovie(): Boolean = type.equals("movie", ignoreCase = true)
private fun WatchedItem.isEpisode(): Boolean = season != null && episode != null || !videoId.isNullOrBlank() && !isMovie()

/** Days with genuine activity in [mode]. */
fun activeDays(inputs: VoyageInputs, mode: VoyageMode): Set<Long> {
    val d = HashSet<Long>()
    val day = VoyageBridge.localDay
    val today = day(nowMs())
    if (mode == VoyageMode.ALL || mode == VoyageMode.READ) {
        inputs.read?.history?.forEach { if (it.readAt > 0) d += day(it.readAt) }
    }
    if (mode != VoyageMode.READ) {
        inputs.watched.forEach { w -> if (mode == VoyageMode.ALL || w.mode() == mode) d += day(w.markedAtEpochMs) }
        inputs.progress.forEach { p ->
            if (p.lastUpdatedEpochMs > 0 && (mode == VoyageMode.ALL || voyageModeForWatch(p.parentMetaId, p.parentMetaType) == mode)) {
                d += day(p.lastUpdatedEpochMs)
            }
        }
        inputs.watchLog.forEach { (k, v) ->
            val m = when (mode) {
                VoyageMode.WATCH -> v.first
                VoyageMode.ANI_DRAMA -> v.second
                else -> v.first + v.second
            }
            if (m > 0) d += k
        }
    }
    return d.filter { it <= today }.toSet()
}

/** (current, best) streak in days. Today not done yet doesn't break the current one. */
fun streaks(days: Set<Long>): Pair<Int, Int> {
    if (days.isEmpty()) return 0 to 0
    val today = VoyageBridge.localDay(nowMs())
    var cur = 0
    var d = if (today in days) today else today - 1
    while (d in days) { cur++; d-- }
    var best = 0
    var run = 0
    var prev: Long? = null
    days.sorted().forEach { x ->
        run = if (prev != null && x == prev!! + 1) run + 1 else 1
        if (run > best) best = run
        prev = x
    }
    return cur to maxOf(best, cur)
}

fun captainStats(inputs: VoyageInputs, mode: VoyageMode, range: VoyageRange): CaptainStats {
    val day = VoyageBridge.localDay
    val start = VoyageBridge.rangeStartDay(range)
    fun inRange(ms: Long) = ms > 0 && (start == null || day(ms) >= start)
    fun dayInRange(d: Long) = start == null || d >= start
    val readOn = mode == VoyageMode.ALL || mode == VoyageMode.READ
    val watchOn = mode != VoyageMode.READ

    val history = if (readOn) inputs.read?.history.orEmpty() else emptyList()
    val rangedHistory = history.filter { inRange(it.readAt) }
    val chaptersRead = rangedHistory.count { it.chapterRead }
    val readingMinutes = rangedHistory.sumOf { it.durationMs } / 60_000
    val books = if (readOn) inputs.read?.books.orEmpty() else emptyList()
    val booksCompleted = books.count { it.totalChapters > 0 && it.readCount >= it.totalChapters && inRange(it.lastRead) }

    val watched = if (watchOn) inputs.watched.filter { mode == VoyageMode.ALL || it.mode() == mode } else emptyList()
    val rangedWatched = watched.filter { inRange(it.markedAtEpochMs) }
    val movies = rangedWatched.count { it.isMovie() }
    val episodes = rangedWatched.count { it.isEpisode() && it.mode() == VoyageMode.WATCH }
    val animeEps = rangedWatched.count { it.isEpisode() && it.mode() == VoyageMode.ANI_DRAMA }
    val watchingMinutes = if (watchOn) {
        inputs.watchLog.filterKeys { dayInRange(it) }.values.sumOf { (w, a) ->
            when (mode) {
                VoyageMode.WATCH -> w
                VoyageMode.ANI_DRAMA -> a
                else -> w + a
            }
        }
    } else {
        0L
    }

    // favourite genre: from the books read in range (weighted by chapters), plus saved shows
    val genreCount = HashMap<String, Int>()
    if (readOn) {
        val chaptersByBook = rangedHistory.groupingBy { it.mangaId }.eachCount()
        books.forEach { b -> val n = chaptersByBook[b.mangaId] ?: 0; if (n > 0) b.genres.forEach { g -> genreCount[g.trim()] = (genreCount[g.trim()] ?: 0) + n } }
    }
    if (watchOn) {
        val watchedIds = rangedWatched.map { it.id }.toSet()
        inputs.library.filter { it.id in watchedIds }.forEach { item -> item.genres.forEach { g -> genreCount[g.trim()] = (genreCount[g.trim()] ?: 0) + 1 } }
    }
    genreCount.remove("")
    val top = genreCount.maxByOrNull { it.value }
    val share = top?.let { (it.value * 100) / genreCount.values.sum().coerceAtLeast(1) }

    // last 7 local days
    val today = day(nowMs())
    val readByDay = history.groupBy { day(it.readAt) }.mapValues { (_, rows) -> (rows.sumOf { it.durationMs } / 60_000).toInt() }
    val week = (6 downTo 0).map { back ->
        val d = today - back
        val w = if (watchOn) inputs.watchLog[d]?.let { (wm, am) -> when (mode) { VoyageMode.WATCH -> wm; VoyageMode.ANI_DRAMA -> am; else -> wm + am } } ?: 0L else 0L
        DailyVoyageActivity(d, readByDay[d] ?: 0, w.toInt())
    }

    val days = activeDays(inputs, mode)
    val (cur, best) = streaks(days)
    return CaptainStats(
        currentStreak = cur,
        bestStreak = best,
        chaptersRead = chaptersRead,
        booksCompleted = booksCompleted,
        readingMinutes = readingMinutes,
        watchingMinutes = watchingMinutes,
        moviesCompleted = movies,
        episodesCompleted = episodes,
        animeEpisodesCompleted = animeEps,
        favoriteGenre = top?.key,
        favoriteGenreShare = share,
        weeklyActivity = week,
        activeDays = days.count { dayInRange(it) },
        hasAnyData = days.isNotEmpty() || chaptersRead > 0 || movies + episodes + animeEps > 0,
    )
}

/* ───────────── bounties ───────────── */

enum class BountyType {
    CHAPTERS_READ, BOOKS_COMPLETED, MOVIES_COMPLETED, EPISODES_COMPLETED, ACTIVE_DAYS,
    GENRES_EXPLORED, LANGUAGES_EXPLORED, CONTENT_COMPLETED, OFFLINE_ITEMS,
}

enum class BountyEmblem {
    BOOKS, LIBRARY, FILM, SHIP, ANIME, GLOBE, COMPASS, CALENDAR, CHEST,
    CLAPPER, SHIP_WHEEL, HEART, TV, GALLEON, MASKS, OPEN_BOOK, BOOK_STACK, RED_BOOK, CROWN, SWORDS, MEDALLION, COMPASS_STAR, POCKET_WATCH, LOG_POSE, LANTERN, PLAIN_SHIP,
}

data class BountyDefinition(
    val id: String,
    val name: String,
    val description: String,
    val type: BountyType,
    val target: Long,
    val reward: Long,
    val emblem: BountyEmblem,
    /** Only count anime episodes (for Anime Navigator). */
    val animeOnly: Boolean = false,
)

data class BountyProgress(val definition: BountyDefinition, val current: Long, val unlockedAt: Long? = null) {
    val unlocked: Boolean get() = unlockedAt != null
    val progress: Float
        get() = if (definition.target > 0) (current.toDouble() / definition.target.toDouble()).coerceIn(0.0, 1.0).toFloat() else 0f
}

/**
 * Fictional achievement points: no money, nothing to buy. Ids are stable (earned dates are kept
 * by id), so the old bounties keep their ids and only their rewards were rebalanced. Small
 * milestones pay modestly; the top ranks need long, genuine activity. All rewards together come
 * to 5.16 billion, so Pirate King (5 billion) can really be reached.
 */
val BOUNTIES = listOf(
    // Watch
    BountyDefinition("film_deckhand", "Film Deckhand", "Complete 5 movies", BountyType.MOVIES_COMPLETED, 5, 100_000, BountyEmblem.FILM),
    BountyDefinition("film_captain", "Film Captain", "Complete 25 movies", BountyType.MOVIES_COMPLETED, 25, 2_000_000, BountyEmblem.CLAPPER),
    BountyDefinition("film_admiral", "Film Admiral", "Complete 250 movies", BountyType.MOVIES_COMPLETED, 250, 50_000_000, BountyEmblem.SHIP_WHEEL),
    BountyDefinition("film_legend", "Silver Screen Legend", "Complete 1,000 movies", BountyType.MOVIES_COMPLETED, 1_000, 500_000_000, BountyEmblem.HEART),
    BountyDefinition("episode_sailor", "Episode Sailor", "Complete 100 episodes", BountyType.EPISODES_COMPLETED, 100, 1_000_000, BountyEmblem.SHIP),
    BountyDefinition("episode_voyager", "Episode Voyager", "Complete 1,000 episodes", BountyType.EPISODES_COMPLETED, 1_000, 30_000_000, BountyEmblem.TV),
    BountyDefinition("episode_legend", "Endless Voyager", "Complete 5,000 episodes", BountyType.EPISODES_COMPLETED, 5_000, 500_000_000, BountyEmblem.GALLEON),
    // Ani-Drama
    BountyDefinition("anime_navigator", "Anime Navigator", "Complete 100 anime episodes", BountyType.EPISODES_COMPLETED, 100, 5_000_000, BountyEmblem.ANIME, animeOnly = true),
    BountyDefinition("anime_master", "Anime Grandmaster", "Complete 1,000 anime episodes", BountyType.EPISODES_COMPLETED, 1_000, 100_000_000, BountyEmblem.MASKS, animeOnly = true),
    // Read
    BountyDefinition("bookworm", "Bookworm", "Read 100 chapters", BountyType.CHAPTERS_READ, 100, 500_000, BountyEmblem.BOOKS),
    BountyDefinition("chapter_sailor", "Chapter Sailor", "Read 1,000 chapters", BountyType.CHAPTERS_READ, 1_000, 5_000_000, BountyEmblem.OPEN_BOOK),
    BountyDefinition("chapter_admiral", "Chapter Admiral", "Read 10,000 chapters", BountyType.CHAPTERS_READ, 10_000, 100_000_000, BountyEmblem.BOOK_STACK),
    BountyDefinition("chapter_legend", "Living Library", "Read 50,000 chapters", BountyType.CHAPTERS_READ, 50_000, 800_000_000, BountyEmblem.RED_BOOK),
    BountyDefinition("librarian", "Librarian", "Complete 50 books", BountyType.BOOKS_COMPLETED, 50, 20_000_000, BountyEmblem.LIBRARY),
    BountyDefinition("grand_librarian", "Grand Librarian", "Complete 500 books", BountyType.BOOKS_COMPLETED, 500, 300_000_000, BountyEmblem.CROWN),
    BountyDefinition("polyglot", "Polyglot", "Read in 3 different languages", BountyType.LANGUAGES_EXPLORED, 3, 2_000_000, BountyEmblem.GLOBE),
    // Everywhere
    BountyDefinition("grand_line", "Grand Line", "Complete 100 titles across Watch and Read", BountyType.CONTENT_COMPLETED, 100, 30_000_000, BountyEmblem.SWORDS),
    BountyDefinition("new_world", "New World", "Complete 1,000 titles across Watch and Read", BountyType.CONTENT_COMPLETED, 1_000, 1_000_000_000, BountyEmblem.MEDALLION),
    BountyDefinition("genre_explorer", "Genre Explorer", "Explore 10 genres", BountyType.GENRES_EXPLORED, 10, 2_000_000, BountyEmblem.COMPASS),
    BountyDefinition("genre_cartographer", "Genre Cartographer", "Explore 30 genres", BountyType.GENRES_EXPLORED, 30, 40_000_000, BountyEmblem.COMPASS_STAR),
    BountyDefinition("voyage_veteran", "Voyage Veteran", "Be active on 30 different days", BountyType.ACTIVE_DAYS, 30, 3_000_000, BountyEmblem.CALENDAR),
    BountyDefinition("centurion", "Centurion", "Be active on 100 different days", BountyType.ACTIVE_DAYS, 100, 50_000_000, BountyEmblem.POCKET_WATCH),
    BountyDefinition("year_at_sea", "A Year at Sea", "Be active on 365 different days", BountyType.ACTIVE_DAYS, 365, 400_000_000, BountyEmblem.LOG_POSE),
    BountyDefinition("legendary_voyage", "Legendary Voyage", "Be active on 1,000 different days", BountyType.ACTIVE_DAYS, 1_000, 1_200_000_000, BountyEmblem.LANTERN),
    BountyDefinition("offline_explorer", "Offline Explorer", "Prepare 10 items for offline use", BountyType.OFFLINE_ITEMS, 10, 1_000_000, BountyEmblem.CHEST),
    BountyDefinition("offline_quartermaster", "Quartermaster", "Prepare 200 items for offline use", BountyType.OFFLINE_ITEMS, 200, 20_000_000, BountyEmblem.PLAIN_SHIP),
)

/** Pirate ranks by total bounty (fictional points). */
enum class PirateRank(val title: String, val threshold: Long) {
    NEW_SAILOR("New Sailor", 0L),
    ROOKIE("Rookie", 100_000L),
    RISING_PIRATE("Rising Pirate", 1_000_000L),
    SUPERNOVA("Supernova", 100_000_000L),
    WARLORD("Warlord", 500_000_000L),
    EMPEROR("Emperor", 1_000_000_000L),
    LEGENDARY_PIRATE("Legendary Pirate", 3_000_000_000L),
    PIRATE_KING("Pirate King", 5_000_000_000L),
    ;

    val next: PirateRank? get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun from(total: Long): PirateRank = entries.last { total.coerceAtLeast(0L) >= it.threshold }
    }
}

/** Adds the earned rewards once each (by id), never overflowing a Long. */
fun safeBountyTotal(earned: List<BountyProgress>): Long =
    earned.filter { it.unlocked }.distinctBy { it.definition.id }.fold(0L) { total, p ->
        val add = p.definition.reward.coerceAtLeast(0L)
        if (Long.MAX_VALUE - total < add) Long.MAX_VALUE else total + add
    }

@Serializable
private data class StoredUnlocks(val unlocked: Map<String, Long> = emptyMap())

/** Unlock dates, kept forever; each bounty is granted once. */
object BountyStore {
    private const val KEY = "voyage_bounties"
    private val json = Json { ignoreUnknownKeys = true }
    private var cache: MutableMap<String, Long>? = null

    private fun all(): MutableMap<String, Long> = cache ?: runCatching {
        VoyageBridge.load(KEY)?.let { json.decodeFromString(StoredUnlocks.serializer(), it).unlocked.toMutableMap() }
    }.getOrNull().orEmpty().toMutableMap().also { cache = it }

    fun unlockedAt(id: String): Long? = all()[id]

    /** Records a first unlock; returns true if it is new. */
    fun unlock(id: String, at: Long): Boolean {
        val map = all()
        if (map.containsKey(id)) return false
        map[id] = at
        runCatching { VoyageBridge.save(KEY, json.encodeToString(StoredUnlocks.serializer(), StoredUnlocks(map))) }
        return true
    }
}

fun bountyCurrent(def: BountyDefinition, inputs: VoyageInputs): Long {
    val read = inputs.read
    return when (def.type) {
        BountyType.CHAPTERS_READ -> read?.history?.count { it.chapterRead }?.toLong() ?: 0
        BountyType.BOOKS_COMPLETED -> read?.books?.count { it.totalChapters > 0 && it.readCount >= it.totalChapters }?.toLong() ?: 0
        BountyType.MOVIES_COMPLETED -> inputs.watched.count { it.isMovie() }.toLong()
        BountyType.EPISODES_COMPLETED -> inputs.watched.count { it.isEpisode() && (!def.animeOnly || it.mode() == VoyageMode.ANI_DRAMA) }.toLong()
        BountyType.ACTIVE_DAYS -> activeDays(inputs, VoyageMode.ALL).size.toLong()
        BountyType.GENRES_EXPLORED -> {
            val g = HashSet<String>()
            read?.books?.filter { it.readCount > 0 }?.forEach { b -> b.genres.forEach { g += it.trim().lowercase() } }
            val watchedIds = inputs.watched.map { it.id }.toSet()
            inputs.library.filter { it.id in watchedIds }.forEach { i -> i.genres.forEach { g += it.trim().lowercase() } }
            g.remove("")
            g.size.toLong()
        }
        BountyType.LANGUAGES_EXPLORED -> read?.books?.filter { it.readCount > 0 }
            ?.mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() && l != "all" && l != "other" } }
            ?.toSet()?.size?.toLong() ?: 0
        BountyType.CONTENT_COMPLETED -> (inputs.watched.count { it.isMovie() } + inputs.fullyWatchedSeries +
            (read?.books?.count { it.totalChapters > 0 && it.readCount >= it.totalChapters } ?: 0)).toLong()
        BountyType.OFFLINE_ITEMS -> (inputs.watchDownloadsCompleted + (read?.downloadedChapters ?: 0)).toLong()
    }
}

/** Current progress of every bounty; records first unlocks as they happen. */
fun bountyBoard(inputs: VoyageInputs): List<BountyProgress> = BOUNTIES.map { def ->
    val cur = bountyCurrent(def, inputs)
    if (cur >= def.target) BountyStore.unlock(def.id, nowMs())
    BountyProgress(def, cur, BountyStore.unlockedAt(def.id))
}

/* ───────────── surprise ───────────── */

enum class SurpriseSource { MY_LIST, DISCOVER }

data class SurpriseCandidate(
    val id: String,
    val title: String,
    val artwork: String?,
    val mode: VoyageMode,
    val genre: String?,
    val durationMinutes: Int?,
    val completed: Boolean,
    val available: Boolean,
    val meta: com.nuvio.app.features.home.MetaPreview? = null,
    val readMangaId: Long? = null,
    val caption: String? = null,
    val kind: SurpriseKind? = null,
    /** Chapters still to read (Read only; null when the book's chapter count isn't known). */
    val chaptersLeft: Long? = null,
)

/** The type filters Surprise Me offers in each mode (All is always first). */
enum class SurpriseKind(val label: String) {
    MOVIES("Movies"), TV("TV Shows"),
    ANIME("Anime"), KDRAMA("K-Drama"), CDRAMA("C-Drama"), JDRAMA("J-Drama"),
    MANGA("Manga"), NOVELS("Novels"),
    /** Modern's one "Asian Drama" choice: K-, C- and J-dramas together. */
    ASIAN_DRAMA("Asian Drama"),
    ;

    companion object {
        fun forMode(mode: VoyageMode): List<SurpriseKind> = when (mode) {
            // Modern (PDF p.11): All · Movies · TV Shows · Anime · Asian Drama on every Cinema side, All spanning all four
            VoyageMode.WATCH -> if (com.nuvio.app.mugi.MugiAppStyle.modern) listOf(MOVIES, TV, ANIME, ASIAN_DRAMA) else listOf(MOVIES, TV)
            VoyageMode.ANI_DRAMA -> if (com.nuvio.app.mugi.MugiAppStyle.modern) listOf(MOVIES, TV, ANIME, ASIAN_DRAMA) else listOf(ANIME, KDRAMA, CDRAMA, JDRAMA)
            VoyageMode.READ -> listOf(MANGA, NOVELS)
            VoyageMode.ALL -> emptyList()
        }
    }
}

/** Reading length for Read mode, from the number of chapters still to read. */
enum class ReadingLength(val label: String, val range: LongRange?) {
    ANY("Any", null), QUICK("≤ 10 ch", 1L..10L), MEDIUM("11–50 ch", 11L..50L), LONG("50+ ch", 51L..Long.MAX_VALUE),
}

/**
 * Picks at random among items of [mode] only ([kind] null = All within that mode). Watch and
 * Ani-Drama can limit by runtime; Read by chapters left (books without a known count only
 * match "Any").
 */
fun chooseSurprise(
    candidates: List<SurpriseCandidate>,
    mode: VoyageMode,
    kind: SurpriseKind?,
    maxMinutes: Int?,
    length: ReadingLength,
    excludedIds: Set<String>,
    /** Modern (PDF p.11): Cinema's Surprise spans Watch and Ani-Drama titles (All = all four kinds). */
    cinemaSpan: Boolean = false,
): SurpriseCandidate? = candidates.filter { item ->
    (item.mode == mode || (cinemaSpan && mode != VoyageMode.READ && item.mode != VoyageMode.READ && item.mode != VoyageMode.ALL)) &&
        (kind == null || item.kind == kind || (kind == SurpriseKind.ASIAN_DRAMA && item.kind in setOf(SurpriseKind.KDRAMA, SurpriseKind.CDRAMA, SurpriseKind.JDRAMA))) &&
        (mode == VoyageMode.READ || maxMinutes == null || (item.durationMinutes != null && item.durationMinutes <= maxMinutes)) &&
        (mode != VoyageMode.READ || length.range == null || (item.chaptersLeft != null && item.chaptersLeft in length.range)) &&
        item.available && !item.completed && item.id !in excludedIds
}.randomOrNull()


/** Bounties that would give away reading (hidden while reading is private). */
fun BountyDefinition.isReading(): Boolean =
    type == BountyType.CHAPTERS_READ || type == BountyType.BOOKS_COMPLETED || type == BountyType.LANGUAGES_EXPLORED

/** The photo on your own Wanted poster (a copy kept in the app; null = the plain silhouette). */
object VoyagePhoto {
    private const val KEY = "voyage_wanted_photo"
    val path = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private var loaded = false

    /** Set by the Android app: opens the system photo picker. */
    var request: (() -> Unit)? = null

    /** Set by the Android app: shares a picture of the poster. */
    var share: ((androidx.compose.ui.graphics.ImageBitmap) -> Unit)? = null

    /** The name on your poster ("CAPTAIN …"). */
    val name = kotlinx.coroutines.flow.MutableStateFlow("")

    fun setName(value: String) {
        name.value = value.take(18)
        runCatching { VoyageBridge.save("voyage_wanted_name", name.value) }
    }

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        path.value = runCatching { VoyageBridge.load(KEY) }.getOrNull()?.takeIf { it.isNotBlank() }
        name.value = runCatching { VoyageBridge.load("voyage_wanted_name") }.getOrNull().orEmpty()
    }

    fun set(newPath: String?) {
        path.value = newPath
        runCatching { VoyageBridge.save(KEY, newPath.orEmpty()) }
    }
}

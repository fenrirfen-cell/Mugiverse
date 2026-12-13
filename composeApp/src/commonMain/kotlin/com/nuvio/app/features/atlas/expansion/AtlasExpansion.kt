package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasConfidence
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Atlas expansion (Universe Explorer, Story Bridge, Catch-Up Planner, Smart Rediscovery, Story Memory,
 * Media DNA, Release Radar). Everything here builds on the existing Atlas graph, trackers, history and
 * caches; nothing reads the Library (regular or Secret) from the Cinema side.
 */

/** What a screen of the expansion was opened for: a title (details page) or an Atlas franchise. */
data class AtlasSeed(
    /** A meta id the app already understands ("anilist:1", "kitsu:2", "tmdb:3", "tt…") or an Atlas key. */
    val id: String,
    /** "movie", "series", "anime" … (Atlas keys: the franchise kind). */
    val type: String,
    val name: String,
    val poster: String? = null,
    /** Set when opened from Atlas: the franchise key, so its built entries can be reused. */
    val franchiseKey: String? = null,
)

/** Which expansion screen is open (one at a time, drawn above Atlas / details). */
sealed interface AtlasXScreen {
    data class Universe(val seed: AtlasSeed) : AtlasXScreen
    data class Bridge(val seed: AtlasSeed) : AtlasXScreen
    data class Memory(val seed: AtlasSeed) : AtlasXScreen
    /** From a details page: only the Story Memory character gallery (with its Spoiler Shield). */
    data class Characters(val seed: AtlasSeed) : AtlasXScreen
    data class Planner(val franchiseKey: String) : AtlasXScreen
    /** From a details page: the planner for whichever Atlas franchise holds this title. */
    data class PlannerFor(val seed: AtlasSeed) : AtlasXScreen
    data class Radar(val franchiseKey: String? = null) : AtlasXScreen
    /** Complete Franchise 2.0 around one work. */
    data class Franchise(val seed: AtlasSeed) : AtlasXScreen
}

/**
 * Navigation for the expansion pages: a real stack (Universe → Story Memory → Back returns to Universe, not to the
 * start). Pages stay on the stack while a details page opened from them is on top, so Back from details comes back
 * to the same page. When the Library sent you here (Watch the adaptation / Radar / Franchise), backing out of what
 * it opened returns to the Library instead of leaving you on Cinema Home ([AtlasXHooks.returnToLibrary]).
 */
object AtlasXNav {
    private val stack = AtlasXStack<AtlasXScreen>()
    private val _screen = MutableStateFlow<AtlasXScreen?>(null)
    val screen: StateFlow<AtlasXScreen?> = _screen.asStateFlow()

    /** Set by the Read side ("Watch the adaptation"): opened as a details page on the Cinema side. */
    val pendingOpen = MutableStateFlow<MetaPreview?>(null)

    /** Hidden while a details page opened from an expansion page is on top (the stack is kept). */
    private var hidden = false

    private fun publish() { _screen.value = if (hidden) null else stack.top }

    fun hideForDetails() { if (stack.top != null) { hidden = true; publish() } }

    fun showAgain() { if (hidden) { hidden = false; hiddenFor = null; publish() } }

    /** The id of the details page a title was opened from while the expansion pages are hidden. */
    internal var hiddenFor: String? = null

    /** The details page [id] is the top screen: if a title was opened from it, its expansion page comes back. */
    fun onDetailsOnTop(id: String?) {
        topDetailsId = id
        if (id != null && hidden && hiddenFor == id) showAgain()
    }

    /** The details page on top of the app's back stack (null: tabs or another screen). */
    var topDetailsId: String? = null
        private set

    /** Closes every expansion page (no return to the Library: you stay on the page underneath). */
    internal fun closeAll() { hidden = false; hiddenFor = null; while (stack.top != null) stack.pop(); publish() }

    /** The title asked for is the page you're on: same id, or the same name ignoring case and punctuation. */
    internal fun isSameTitle(id: String, name: String?, pageId: String, pageTitle: String?): Boolean {
        if (id == pageId) return true
        fun norm(s: String?) = s.orEmpty().lowercase().filter { it.isLetterOrDigit() }
        val a = norm(name); val b = norm(pageTitle)
        return a.isNotEmpty() && a == b
    }

    fun open(screen: AtlasXScreen) { hidden = false; stack.push(screen); publish() }

    /** Back on an expansion page: the page under it, or (from the Library) back to the Library. */
    fun close() {
        val returnNow = stack.pop()
        publish()
        if (returnNow) AtlasXHooks.returnToLibrary?.invoke()
    }

    /** The Library opens [screen] on the Cinema side: backing out of it returns to the Library. */
    fun openFromLibrary(screen: AtlasXScreen) { hidden = false; stack.pushFromLibrary(screen); publish() }

    /** The Library opens a details page on the Cinema side ([pendingOpen]). */
    fun openDetailsFromLibrary(preview: MetaPreview) { stack.armDetailsTicket(); pendingOpen.value = preview }

    /** The main tabs came back (a details page was closed): true when that page came from the Library. */
    fun consumeDetailsReturn(): Boolean = stack.consumeDetailsTicket()

    /** Called when the pending details page has been opened. */
    internal fun detailsShown() = stack.detailsShown()
}

/**
 * Pure stack with the Library "return ticket" (unit tested, AtlasXStackTest). The ticket belongs to the bottom of
 * the stack the Library started; a details ticket is armed when the Library asks for a details page and fires once
 * that page has been shown and closed.
 */
class AtlasXStack<T> {
    private val items = ArrayList<T>()
    private var libraryBottom = false
    private var detailsTicket = Ticket.NONE

    private enum class Ticket { NONE, REQUESTED, SHOWN }

    val top: T? get() = items.lastOrNull()
    val size: Int get() = items.size

    fun push(item: T) { items.add(item) }

    fun pushFromLibrary(item: T) {
        items.clear()
        items.add(item)
        libraryBottom = true
    }

    /** Removes the top; true when that emptied a stack the Library started (go back to the Library). */
    fun pop(): Boolean {
        if (items.isEmpty()) return false
        items.removeAt(items.size - 1)
        if (items.isEmpty() && libraryBottom) {
            libraryBottom = false
            return true
        }
        return false
    }

    fun armDetailsTicket() { detailsTicket = Ticket.REQUESTED }

    fun detailsShown() { if (detailsTicket == Ticket.REQUESTED) detailsTicket = Ticket.SHOWN }

    fun consumeDetailsTicket(): Boolean {
        if (detailsTicket != Ticket.SHOWN) return false
        detailsTicket = Ticket.NONE
        return true
    }
}

/** Hooks the Android app fills in (the Cinema side never reads the Library itself). */
object AtlasXHooks {
    /** Back to the Library (its own screen stack is kept) after backing out of something it opened here. */
    var returnToLibrary: (() -> Unit)? = null

    /** Opens the Library's own source search for a title (the Library's lock rules apply there). */
    var findInLibrary: ((title: String) -> Unit)? = null

    /**
     * Same, with the work's exact catalog ids ("al", "mal"): the Library opens your identified copy directly, or
     * falls back to the search. Only public catalog ids are passed.
     */
    var findInLibraryIds: ((title: String, ids: Map<String, String>) -> Unit)? = null

    /** Optional on-device condensing (Android, ML Kit GenAI). Text in, bullets out, or a reason it couldn't. */
    data class CondenseResult(val text: String?, val reason: String?)
    var condense: (suspend (String) -> CondenseResult)? = null
}

/**
 * Guard for on-device condensing: every name-like word (capitalised, 3+ letters) and every number in the result
 * must appear in the source text; otherwise the result is thrown away (it would be adding facts).
 */
fun condensedIsGrounded(source: String, result: String): Boolean {
    val src = source.lowercase()
    val words = Regex("\\b[A-Z][\\p{L}'’-]{2,}").findAll(result).map { it.value.trim('\'', '’', '-').lowercase() }
    val numbers = Regex("\\d+").findAll(result).map { it.value }
    val common = setOf("the", "and", "but", "this", "that", "they", "their", "then", "when", "while", "after", "before", "with", "she", "his", "her", "its", "one", "two", "however", "meanwhile", "later", "finally", "also", "there", "these", "who", "what", "where", "episode", "season")
    val srcNumbers = Regex("\\d+").findAll(source).map { it.value }.toSet()
    return words.all { it in common || it in src } && numbers.all { it in srcNumbers }
}

/* ───────────── normalized relationship model (shared by Explorer, Bridge, Radar) ───────────── */

enum class LinkType(val label: String, val story: Boolean) {
    PREQUEL("Prequel", true),
    SEQUEL("Sequel", true),
    PARENT("Main story", true),
    SIDE_STORY("Side story", false),
    SPIN_OFF("Spin-off", false),
    ALTERNATIVE("Alternate version", false),
    ADAPTATION("Adaptation", false),
    SOURCE("Source work", false),
    RECAP("Recap", false),
    COLLECTION("Next in collection", true),
    SEASON("Season", true),
    SPECIALS("Specials", false),
}

fun LinkType.inverse(): LinkType = when (this) {
    LinkType.PREQUEL -> LinkType.SEQUEL
    LinkType.SEQUEL -> LinkType.PREQUEL
    LinkType.ADAPTATION -> LinkType.SOURCE
    LinkType.SOURCE -> LinkType.ADAPTATION
    LinkType.SIDE_STORY, LinkType.SPIN_OFF, LinkType.RECAP, LinkType.SEASON, LinkType.SPECIALS -> LinkType.PARENT
    LinkType.PARENT -> LinkType.SIDE_STORY
    LinkType.ALTERNATIVE -> LinkType.ALTERNATIVE
    LinkType.COLLECTION -> LinkType.PREQUEL
}

/** How much of a date a source states. A year or a month is never turned into a day. */
enum class DatePrecision { DAY, MONTH, YEAR, NONE }

enum class MediaKind(val label: String, val reading: Boolean) {
    MOVIE("Movie", false), TV("TV show", false), ANIME("Anime", false), DRAMA("Asian drama", false),
    MANGA("Manga", true), MANHWA("Manhwa", true), MANHUA("Manhua", true), NOVEL("Light novel", true), ONE_SHOT("One-shot", true),
}

enum class NodeProgress(val label: String) {
    WATCHED("Watched"), STARTED("Started"), NOT_STARTED("Not started"), UPCOMING("Upcoming"),
    /** Reading progress is never shown on the Cinema side (Library stays separate). */
    NOT_TRACKED_HERE("—"),
}

data class UNode(
    /** "anilist:N", "tmdb:movie:N", "tmdb:tv:N:sS" (stable; never a title). */
    val key: String,
    val provider: String,
    val providerId: String,
    val kind: MediaKind,
    val format: String?,
    val title: String,
    val cover: String?,
    /** Full date when known. */
    val date: String?,
    /** As stated: "2027", "Mar 2027", "2027-03-14". */
    val dateText: String?,
    val precision: DatePrecision,
    /** Released / releasing / upcoming / cancelled (source status, unchanged). */
    val releaseStatus: String?,
    val episodes: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val unitMinutes: Int? = null,
    val progress: NodeProgress,
    /** Watched episodes of this entry (Cinema history; 0 = none known). */
    val watchedUnits: Int = 0,
    val openId: String? = null,
    val openType: String? = null,
    val aniListId: Int? = null,
    val malId: Int? = null,
    /** AniList's "source" for an anime (ORIGINAL, MANGA, LIGHT_NOVEL …), when stated. */
    val sourceMaterial: String? = null,
)

data class ULink(
    val from: String,
    val to: String,
    val type: LinkType,
    /** Who states it ("AniList relations", "TMDB collection"). */
    val source: String,
    /** One source: Community. Never stronger than the evidence. */
    val confidence: AtlasConfidence = AtlasConfidence.COMMUNITY,
    val retrievedAtMs: Long,
)

data class Universe(
    val rootKey: String,
    val title: String,
    val nodes: Map<String, UNode>,
    val links: List<ULink>,
    /** Honest notes on what's missing (shown). */
    val gaps: List<String>,
    val fromCache: Boolean,
) {
    /**
     * Everything linked to [key], seen from [key]: links it states as they are, links stated only by the
     * other side turned around (a sequel's "prequel" is this entry's "sequel"). The first statement wins.
     */
    fun neighbours(key: String): List<Pair<ULink, UNode>> {
        val out = links.filter { it.from == key }.mapNotNull { l -> nodes[l.to]?.let { l to it } }
        val back = links.filter { it.to == key }.mapNotNull { l ->
            nodes[l.from]?.let { l.copy(from = key, to = l.from, type = l.type.inverse()) to it }
        }
        return (out + back).filter { it.second.key != key }.distinctBy { it.second.key }
    }

    /** Every format in the universe, in a stable order ("Anime · Manga · Light novel"). */
    val formats: List<MediaKind> get() = nodes.values.map { it.kind }.distinct().sortedBy { it.ordinal }

    /**
     * Screen progress, every measure apart: finished entries, entries in progress, episodes watched of the known
     * total. Series containers (a show above its seasons) aren't entries of their own. Reading works aren't counted.
     */
    data class ScreenProgress(val finished: Int, val inProgress: Int, val entries: Int, val episodesWatched: Int, val episodesTotal: Int)

    val screenProgress: ScreenProgress get() {
        val containers = links.filter { it.type == LinkType.SEASON || it.type == LinkType.SPECIALS }.map { it.from }.toSet()
        val screen = nodes.values.filter { !it.kind.reading && it.key !in containers }
        val withLength = screen.filter { (it.episodes ?: 0) > 0 }
        return ScreenProgress(
            finished = screen.count { it.progress == NodeProgress.WATCHED },
            inProgress = screen.count { it.progress == NodeProgress.STARTED },
            entries = screen.size,
            episodesWatched = withLength.sumOf { it.watchedUnits.coerceAtMost(it.episodes ?: 0) },
            episodesTotal = withLength.sumOf { it.episodes ?: 0 },
        )
    }
}

/**
 * Pure (tested): progress for a universe's nodes from the Atlas graph's entries with the same key, so Universe,
 * Story Paths and the Atlas cards say the same thing about the same entry. Only ever moves a node forward
 * (not started → started → watched); reading works are never touched.
 */
fun overlayProgress(u: Universe, known: Map<String, com.nuvio.app.features.atlas.AtlasEntry>): Universe {
    if (known.isEmpty()) return u
    fun rank(p: NodeProgress) = when (p) { NodeProgress.WATCHED -> 2; NodeProgress.STARTED -> 1; else -> 0 }
    val nodes = u.nodes.mapValues { (k, n) ->
        if (n.kind.reading) return@mapValues n
        val e = known[k] ?: return@mapValues n
        val p = when (e.status) {
            com.nuvio.app.features.atlas.AtlasStatus.WATCHED -> NodeProgress.WATCHED
            com.nuvio.app.features.atlas.AtlasStatus.STARTED -> NodeProgress.STARTED
            else -> return@mapValues n
        }
        if (rank(p) < rank(n.progress) && n.watchedUnits >= (e.unitsWatched ?: 0)) n
        else n.copy(progress = if (rank(p) >= rank(n.progress)) p else n.progress, watchedUnits = maxOf(n.watchedUnits, e.unitsWatched ?: 0))
    }
    return u.copy(nodes = nodes)
}

/* ───────────── small local store (per profile, this device only, never synced) ───────────── */

object AtlasXStore {
    /**
     * A work you follow from Reading Atlas (Library side): only what the catalog states. Release Radar and the alert
     * scheduler read these too, so there is one following / reminder system for both sides.
     */
    @Serializable
    data class ReadingFollow(
        /** "al:123", "mal:…" — the work's catalog identity. */
        val ref: String,
        val title: String,
        val cover: String? = null,
        val kind: String? = null,
        /** AniList status: NOT_YET_RELEASED, RELEASING, FINISHED … */
        val status: String? = null,
        /** As stated: "2027", "Mar 2027", "2027-03-14". */
        val dateText: String? = null,
        val isAnime: Boolean = false,
        val isMovie: Boolean = false,
        val malId: Int? = null,
        val followedAt: Long = 0,
    ) {
        val aniListId: Int? get() = ref.removePrefix("al:").toIntOrNull()?.takeIf { ref.startsWith("al:") && it > 0 }
    }

    @Serializable
    data class BridgeNote(val text: String, val atMs: Long)

    @Serializable
    data class PlanSettings(
        val minutesPerDay: Int = 45,
        /** Monday = 0 … Sunday = 6 */
        val days: Set<Int> = setOf(0, 1, 2, 3, 4, 5, 6),
        /** ISO date, or null = no deadline. */
        val deadline: String? = null,
        /** 0 Main story, 1 Complete story */
        val view: Int = 0,
        val recaps: Boolean = false,
        val allowLonger: Boolean = false,
        val splitLong: Boolean = false,
        /** Days you said you can't watch (ISO). */
        val skipDates: Set<String> = emptySet(),
        /** Reminders on plan days through the existing release notifications (opt-in). */
        val reminders: Boolean = false,
    )

    @Serializable
    data class Data(
        /** "sourceKey>targetKey" -> your own note on where to continue (never marks progress). */
        val bridgeNotes: Map<String, BridgeNote> = emptyMap(),
        val plans: Map<String, PlanSettings> = emptyMap(),
        /** Your own franchise groupings: AniList id of a work -> AniList ids you grouped with it (personal, unverified). */
        val franchiseGroups: Map<Int, List<Int>> = emptyMap(),
        /** Rediscovery item key -> hidden until (epoch ms; Long.MAX_VALUE = for good). */
        val rediscoverHidden: Map<String, Long> = emptyMap(),
        val rediscoverShelfOff: Boolean = false,
        /** Release Radar entries you muted (no reminder, kept in the list as muted). */
        val radarMuted: Set<String> = emptySet(),
        /** Release Radar entries you dismissed (gone from the list; no reminder). */
        val radarHidden: Set<String> = emptySet(),
        val dnaHidden: Boolean = false,
        /** Optional on-device AI condensing of revealed recaps (off by default). */
        val aiCondense: Boolean = false,
        /** Per-title MangaUpdates lookups in Story Bridge (off by default: each request names one series). */
        val mangaUpdatesLookups: Boolean = false,
        /** Knowledge Base corrections overlay turned off by you. */
        val correctionsOff: Boolean = false,
        /** Works followed from Reading Atlas (ref → follow). */
        val readingFollows: Map<String, ReadingFollow> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private var read: ((String) -> String?)? = null
    private var write: ((String, String) -> Unit)? = null
    private var profile: Int = Int.MIN_VALUE
    private val _data = MutableStateFlow(Data())
    val data: StateFlow<Data> get() { ensure(); return _data.asStateFlow() }

    fun install(read: (String) -> String?, write: (String, String) -> Unit) {
        this.read = read
        this.write = write
        profile = Int.MIN_VALUE
    }

    private fun activeProfile(): Int = runCatching { com.nuvio.app.features.profiles.ProfileRepository.activeProfileId }.getOrDefault(0)

    /** Loads the active profile's data (cheap; follows profile switches). */
    fun ensure() {
        val p = activeProfile()
        if (p == profile) return
        profile = p
        _data.value = read?.invoke("atlasx_$p")?.let { runCatching { json.decodeFromString(Data.serializer(), it) }.getOrNull() } ?: Data()
    }

    fun update(change: (Data) -> Data) {
        ensure()
        val d = change(_data.value)
        _data.value = d
        write?.invoke("atlasx_$profile", json.encodeToString(Data.serializer(), d))
    }

    fun plan(franchiseKey: String): PlanSettings { ensure(); return _data.value.plans[franchiseKey] ?: PlanSettings() }
}

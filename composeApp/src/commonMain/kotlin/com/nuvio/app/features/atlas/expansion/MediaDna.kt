package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.voyage.ReadSnapshot
import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.VoyageInputs
import com.nuvio.app.voyage.nowMs

/* ───────────── calculation (pure, unit-tested) ───────────── */

enum class DnaRange(val label: String, val days: Int?) { ALL("All time", null), Y1("1Y", 365), M6("6M", 182), M3("3M", 91) }

data class DnaShare(val label: String, val count: Int, val percent: Int)

data class MediaDnaResult(
    /** Counted items in range: movies finished, TV / anime / drama episodes, manga / novel chapters. */
    val formats: List<DnaShare>,
    /** Recorded minutes (player log; Read's reading-time records). Never estimated. */
    val watchMinutes: Long,
    val readMinutes: Long,
    val genres: List<DnaShare>,
    /** Titles with genre data / titles counted (coverage is shown). */
    val genreCoverage: Pair<Int, Int>,
    val moviesFinished: Int,
    val seriesStarted: Int,
    val unfinishedNow: Int,
    val booksFinished: Int,
    val booksStarted: Int,
    /** Morning / Afternoon / Evening / Night shares of activity events. */
    val dayparts: List<DnaShare>,
    val weekendPercent: Int?,
    /** Activity events in this range vs the same length just before it (null for All time). */
    val trend: Pair<Int, Int>?,
    val events: Int,
)

private fun shares(counts: Map<String, Int>, top: Int): List<DnaShare> {
    val total = counts.values.sum().coerceAtLeast(1)
    val sorted = counts.entries.filter { it.value > 0 }.sortedByDescending { it.value }
    val head = sorted.take(top).map { DnaShare(it.key, it.value, it.value * 100 / total) }
    val rest = sorted.drop(top).sumOf { it.value }
    return if (rest > 0) head + DnaShare("Other", rest, rest * 100 / total) else head
}

/**
 * Media DNA: counts and recorded time from history already on the phone. [read] must already be the
 * regular Library only (the caller drops it entirely when reading is private); private books are also
 * dropped here by [isPrivateBook], so nothing private can reach a share or a total.
 */
fun mediaDna(
    watched: List<WatchedItem>,
    progress: List<WatchProgressEntry>,
    watchLog: Map<Long, Pair<Long, Long>>,
    library: List<LibraryItem>,
    read: ReadSnapshot?,
    isPrivateBook: (Long) -> Boolean,
    isAnime: (String, String?) -> Boolean,
    isDrama: (String) -> Boolean,
    range: DnaRange,
    now: Long,
    localDay: (Long) -> Long,
    hourOf: (Long) -> Int,
    /** Captain's Log (Modern): its own period start (Week / Month / Year); null = use [range]. */
    fromDayOverride: Long? = null,
    useOverride: Boolean = false,
): MediaDnaResult {
    val today = localDay(now)
    val from = if (useOverride) fromDayOverride else range.days?.let { today - it + 1 }
    fun inRange(ms: Long) = ms > 0 && (from == null || localDay(ms) >= from)
    val w = watched.filter { inRange(it.markedAtEpochMs) }
    val books = read?.books.orEmpty().filter { !isPrivateBook(it.mangaId) }
    val bookById = books.associateBy { it.mangaId }
    val rows = read?.history.orEmpty().filter { it.mangaId in bookById && it.readAt > 0 && inRange(it.readAt) }

    // formats
    val movies = w.count { it.type == "movie" && it.season == null && !isAnime(it.id, it.type) }
    val episodes = w.filter { it.episode != null || it.season != null }
    val anime = episodes.count { isAnime(it.id, it.type) }
    val drama = episodes.count { !isAnime(it.id, it.type) && isDrama(it.id) }
    val tv = episodes.size - anime - drama
    val animeMovies = w.count { it.type == "movie" && it.season == null && isAnime(it.id, it.type) }
    val chapters = rows.filter { it.chapterRead }
    val novelCh = chapters.count { bookById[it.mangaId]?.isNovel == true }
    val mangaCh = chapters.size - novelCh
    val formats = shares(
        linkedMapOf("Movies" to movies, "TV episodes" to tv, "Anime episodes" to anime + animeMovies, "Drama episodes" to drama,
            "Manga chapters" to mangaCh, "Novel chapters" to novelCh), 6,
    )

    // recorded time
    val watchMin = watchLog.filter { (day, _) -> from == null || day >= from }.values.sumOf { it.first + it.second }
    val readMin = rows.sumOf { it.durationMs } / 60_000

    // genres: titles you watched that carry genre data (My List entries) + books you read in range
    val libById = library.associateBy { it.id }
    val titleIds = (w.map { it.id } + progress.filter { inRange(it.lastUpdatedEpochMs) }.map { it.parentMetaId }).distinct()
    val genreCount = HashMap<String, Int>()
    var withGenres = 0
    titleIds.forEach { id ->
        val g = libById[id]?.genres.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        if (g.isNotEmpty()) { withGenres++; g.forEach { genreCount[it] = (genreCount[it] ?: 0) + 1 } }
    }
    val readBooks = rows.map { it.mangaId }.distinct()
    readBooks.forEach { id ->
        val g = bookById[id]?.genres.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        if (g.isNotEmpty()) { withGenres++; g.forEach { genreCount[it] = (genreCount[it] ?: 0) + 1 } }
    }

    // completion
    val seriesStarted = episodes.map { it.id }.distinct().size
    val unfinished = progress.count { !it.isCompleted && inRange(it.lastUpdatedEpochMs) }
    val booksDone = books.count { b -> b.mangaId in readBooks && b.totalChapters > 0 && b.readCount >= b.totalChapters }

    // when: events by local hour, weekend share
    val stamps = w.map { it.markedAtEpochMs } + chapters.map { it.readAt }
    val parts = linkedMapOf("Morning (5–12)" to 0, "Afternoon (12–17)" to 0, "Evening (17–22)" to 0, "Night (22–5)" to 0)
    var weekend = 0
    stamps.forEach { ms ->
        val h = hourOf(ms)
        val key = when (h) { in 5..11 -> "Morning (5–12)"; in 12..16 -> "Afternoon (12–17)"; in 17..21 -> "Evening (17–22)"; else -> "Night (22–5)" }
        parts[key] = parts.getValue(key) + 1
        val wd = (((localDay(ms) + 3) % 7) + 7) % 7 // Monday = 0
        if (wd >= 5) weekend++
    }
    val trend = range.days?.let { d ->
        val prevFrom = today - 2 * d + 1
        val prevTo = today - d
        val prev = watched.count { val day = localDay(it.markedAtEpochMs); it.markedAtEpochMs > 0 && day in prevFrom..prevTo } +
            read?.history.orEmpty().count { it.mangaId in bookById && it.chapterRead && it.readAt > 0 && localDay(it.readAt) in prevFrom..prevTo }
        stamps.size to prev
    }
    return MediaDnaResult(
        formats = formats, watchMinutes = watchMin, readMinutes = readMin,
        genres = shares(genreCount, 5), genreCoverage = withGenres to (titleIds.size + readBooks.size),
        moviesFinished = movies + animeMovies, seriesStarted = seriesStarted, unfinishedNow = unfinished,
        booksFinished = booksDone, booksStarted = readBooks.size,
        dayparts = shares(parts, 4), weekendPercent = if (stamps.isEmpty()) null else weekend * 100 / stamps.size,
        trend = trend, events = stamps.size,
    )
}

/* ───────────── Captain's Log section ───────────── */

/**
 * Media DNA in Captain's Log: a local taste profile. Counts, recorded minutes and genre shares with
 * their coverage; no personality claims, no scores. Reading appears only when Captain's Log may show
 * reading, and only the regular Library. Can be hidden.
 */
/** Media DNA's filters and open sections, kept across a title page (Back returns to the same view); reset on leaving. */
object DnaMemory {
    val range = androidx.compose.runtime.mutableStateOf(DnaRange.ALL)
    val genresOpen = androidx.compose.runtime.mutableStateOf(false)
    val seeAll = androidx.compose.runtime.mutableStateOf(false)
    fun reset() { range.value = DnaRange.ALL; genresOpen.value = false; seeAll.value = false }
}

@Composable
fun MediaDnaSection(
    inputs: VoyageInputs,
    showReading: Boolean,
    /** Modern Captain's Log (r734 handoff p.5): formats, watch time, completion and time of day live in the Log's own
     *  cards, so Media DNA shows only the genre breakdown, Picked for you and Forgotten favourites (no repeated counts). */
    statsInLog: Boolean = false,
) {
    val x by AtlasXStore.data.collectAsState()
    // r736: kept while a recommended title's page is open, so Back finds Media DNA exactly as it was left
    var range by DnaMemory.range
    var how by remember { mutableStateOf(false) }
    var genresOpen by DnaMemory.genresOpen
    if (x.dnaHidden) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Media DNA is hidden", color = X.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            GhostButton("Show") { AtlasXStore.update { it.copy(dnaHidden = false) } }
        }
        return
    }
    val dramaIds by com.nuvio.app.voyage.VoyageDramas.ids.collectAsState()
    // computed off the main thread (history can be long); Captain's Log never waits on it
    val dnaState = androidx.compose.runtime.produceState<MediaDnaResult?>(null, inputs, showReading, range, dramaIds) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val hourCache = HashMap<Long, Long>()
        mediaDna(
            watched = inputs.watched, progress = inputs.progress, watchLog = inputs.watchLog, library = inputs.library,
            read = if (showReading) inputs.read else null,
            isPrivateBook = { runCatching { VoyageBridge.isPrivateBook(it) }.getOrDefault(true) },
            isAnime = { id, type -> com.nuvio.app.voyage.voyageModeForWatch(id, type) == com.nuvio.app.voyage.VoyageMode.ANI_DRAMA && !com.nuvio.app.voyage.VoyageDramas.isDrama(id) },
            isDrama = { com.nuvio.app.voyage.VoyageDramas.isDrama(it) },
            range = range, now = nowMs(), localDay = VoyageBridge.localDay,
            hourOf = { ms ->
                val day = VoyageBridge.localDay(ms)
                val start = hourCache.getOrPut(day) {
                    com.nuvio.app.features.anidrama.AniDramaTime.localStartOfDayMs(com.nuvio.app.features.anidrama.AniDramaTime.isoFromEpochDay(day))
                }
                (((ms - start) / 3_600_000L).coerceIn(0, 23)).toInt()
            },
        )
    } }
    val dna = dnaState.value
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        SectionTitle("Media DNA") {
            Text(
                "Hide", color = X.Muted, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Hide Media DNA") {
                    AtlasXStore.update { it.copy(dnaHidden = true) }
                }.padding(12.dp),
            )
        }
        Note(
            when {
                statsInLog -> "Your taste profile from what you watch." // the Log has the one privacy note at the top
                showReading -> "Your taste profile from what you watch and read, on this device."
                else -> "Your taste profile from what you watch. Reading is private, so it isn't included."
            },
        )
        ChipRow { DnaRange.entries.forEach { r -> XChip(r.label, r == range) { range = r } } }
        if (dna == null) {
            Note("Working it out…", Modifier.padding(vertical = 8.dp))
            return@Column
        }
        if (dna.events == 0 && dna.watchMinutes == 0L && dna.readMinutes == 0L) {
            Note("Not enough activity in this range yet. Watch or read a little and your profile fills in.", Modifier.padding(vertical = 8.dp))
            return@Column
        }
        if (statsInLog) {
            // p.5: one row "Genre breakdown · Genre data for X of Y saved titles ›" that opens the bars in place
            if (dna.genres.isNotEmpty() || dna.genreCoverage.second > 0) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClickLabel = if (genresOpen) "Hide genre breakdown" else "Show genre breakdown") { genresOpen = !genresOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Genre breakdown", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Genre data for ${dna.genreCoverage.first} of ${dna.genreCoverage.second} ${if (showReading) "titles and books" else "titles"}", color = X.Muted, fontSize = 12.sp)
                    }
                    Text(if (genresOpen) "⌃" else "›", color = X.Text, fontSize = 20.sp)
                }
                if (genresOpen) {
                    dna.genres.forEach { ShareBar(it) }
                    Text("Only titles that carry genre data (My List entries) are counted.", color = X.Muted, fontSize = 11.sp)
                }
            }
            DnaPicksAndFavourites(inputs, showReading, dna, compact = true)
            return@Column
        }
        if (dna.genres.isNotEmpty()) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text("Genre breakdown", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            dna.genres.forEach { ShareBar(it) }
            Text(
                "From ${dna.genreCoverage.first} of ${dna.genreCoverage.second} titles that carry genre data (My List entries${if (showReading) " and books" else ""}).",
                color = X.Muted, fontSize = 11.sp,
            )
        }
        DnaPicksAndFavourites(inputs, showReading, dna)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glass(Modifier.weight(1f)) {
                Text("Formats", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                dna.formats.forEach { Text("${it.label}: ${it.count}", color = X.Text, fontSize = 13.sp) }
            }
            Glass(Modifier.weight(1f)) {
                Text(if (showReading) "Watch vs. read" else "Watch time", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val total = (dna.watchMinutes + dna.readMinutes).coerceAtLeast(1)
                Text("Watching: ${com.nuvio.app.voyage.formatMinutes(dna.watchMinutes)}", color = X.Text, fontSize = 13.sp)
                if (showReading) {
                    Text("Reading: ${com.nuvio.app.voyage.formatMinutes(dna.readMinutes)}", color = X.Text, fontSize = 13.sp)
                    if (dna.watchMinutes + dna.readMinutes > 0) ShareBar(DnaShare("Watching", dna.watchMinutes.toInt(), (dna.watchMinutes * 100 / total).toInt()))
                }
                Text("Recorded time only (player and reader logs)", color = X.Muted, fontSize = 11.sp)
            }
        }
        Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text("Completion", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Movies finished: ${dna.moviesFinished} · Shows with episodes watched: ${dna.seriesStarted} · Unfinished in range: ${dna.unfinishedNow}", color = X.Text, fontSize = 13.sp)
            if (showReading) Text("Books read: ${dna.booksStarted} · finished: ${dna.booksFinished}", color = X.Text, fontSize = 13.sp)
        }
        if (dna.events > 0) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text("When you watch${if (showReading) " and read" else ""}", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            dna.dayparts.forEach { ShareBar(it) }
            dna.weekendPercent?.let { Text("$it% on weekends", color = X.Muted, fontSize = 12.sp) }
            dna.trend?.let { (now, before) ->
                Text(
                    when {
                        before == 0 && now == 0 -> "No activity in either period"
                        before == 0 -> "$now this period · none in the one before"
                        else -> "$now this period vs $before the period before (${if (now >= before) "+" else ""}${(now - before) * 100 / before}%)"
                    },
                    color = X.Muted, fontSize = 12.sp,
                )
            }
        }
        Text(
            if (how) "Hide how it's calculated" else "How it's calculated", color = X.Accent, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { how = !how }.padding(8.dp),
        )
        if (how) Note(
            "Counts: titles and episodes marked watched in range, chapters marked read. Time: minutes the player recorded moving forward, and " +
                "reading time the reader recorded — never estimated. Genres: from titles that carry genre data. Times of day use this phone's " +
                "clock. Secret Library books are never counted. Nothing here is sent anywhere, and it's not a personality test.",
        )
    }
}

/**
 * "Picked for you" (things you have but haven't started, matched to your genre shares, with the reason) and
 * "Forgotten favourites" (high score / watched again / long runs / finished-in-a-burst books, untouched for 180+
 * days). Local only: no request is made. Private books never appear.
 */
@Composable
private fun DnaPicksAndFavourites(inputs: VoyageInputs, showReading: Boolean, dna: MediaDnaResult, compact: Boolean = false) {
    var seeAll by DnaMemory.seeAll
    val now = remember { nowMs() }
    val isPrivate: (Long) -> Boolean = { runCatching { VoyageBridge.isPrivateBook(it) }.getOrDefault(true) }
    val picks = remember(inputs, showReading, dna.genres) {
        val touched = (inputs.watched.map { it.id } + inputs.progress.map { it.parentMetaId }).toSet()
        dnaPicks(
            genres = dna.genres, saved = inputs.library.distinctBy { it.id }, touched = touched,
            books = if (showReading) inputs.read?.books.orEmpty() else emptyList(), isPrivateBook = isPrivate,
            excluded = { false }, now = now, savedAt = { it.savedAtEpochMs }, limit = if (compact) 40 else 6,
        )
    }
    val favourites = remember(inputs, showReading) {
        val rating: (com.nuvio.app.features.watched.WatchedItem) -> Double? = { w ->
            runCatching {
                com.nuvio.app.features.tracking.TrackingRatings.current(
                    com.nuvio.app.features.tracking.buildTrackingMediaReference(contentType = w.type, parentMetaId = w.id, title = w.name, releaseInfo = w.releaseInfo),
                ).rating
            }.getOrNull()
        }
        val watch = forgottenFavourites(inputs.watched, inputs.progress, rating, now, "movie", { true }, 2) +
            forgottenFavourites(inputs.watched, inputs.progress, rating, now, "series", { true }, 2)
        val read = if (showReading) inputs.read?.let { forgottenBooks(it.books, it.history, isPrivate, now, 2) }.orEmpty() else emptyList()
        watch.map { DnaPick("w:" + it.key, it.title, it.poster, it.detail, it.openId, it.openType) } + read
    }
    @Composable
    fun row(p: DnaPick) {
        if (compact) { CompactPickRow(p); return }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Open ${p.title}") {
                if (p.openId != null) AtlasXNav.pendingOpen.value = com.nuvio.app.features.home.MetaPreview(id = p.openId, type = p.openType ?: "movie", name = p.title, poster = p.poster)
                else AtlasXHooks.findInLibrary?.invoke(p.title)
            }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(p.title, color = X.Text, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(p.why, color = X.Muted, fontSize = 12.sp)
            }
        }
    }
    if (picks.isNotEmpty()) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Picked for you", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (compact && picks.size > 3) Text(
                if (seeAll) "Show less" else "See all (${picks.size})", color = X.Accent, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { seeAll = !seeAll }.padding(8.dp),
            )
        }
        Text(
            if (compact) "Saved, never started"
            else "From your My List${if (showReading) " and Library" else ""}, not started yet, ranked by your genre shares.",
            color = X.Muted, fontSize = 12.sp,
        )
        // owner Dec 20: the Captain's Log shows these as a poster shelf (three across), not tall rows
        if (compact) PosterShelf(if (!seeAll) picks.take(3) else picks, forgotten = false)
        else picks.forEach { row(it) }
    }
    if (favourites.isNotEmpty()) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text("Forgotten favourites", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (compact) "Loved, then left for 6+ months"
            else "Loved, then left for six months or more: your scores, rewatches and long runs. Finishing alone doesn't count.",
            color = X.Muted, fontSize = if (compact) 12.sp else 11.sp,
        )
        if (compact) PosterShelf(favourites, forgotten = true) else favourites.forEach { row(it) }
    }
}

/**
 * The Captain's Log poster shelf (owner-approved mockup, Dec 20): three posters across, title and one short line
 * under each; a forgotten favourite carries its count ("98 eps") on the poster. The whole tile opens the title.
 */
@Composable
private fun PosterShelf(items: List<DnaPick>, forgotten: Boolean) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(3).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { p -> PosterTile(p, forgotten, Modifier.weight(1f)) }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PosterTile(p: DnaPick, forgotten: Boolean, modifier: Modifier) {
    val parts = p.why.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
    // "98 episodes watched · Last seen 11 months ago" → badge "98 eps", line "Last seen 11 mo ago"
    val badge = if (forgotten) parts.firstOrNull()?.let { b ->
        Regex("""(\d+)\s+episodes?""").find(b)?.let { "${it.groupValues[1]} eps" } ?: b.takeIf { it.length <= 10 }
    } else null
    val line = (if (forgotten) parts.lastOrNull() else parts.lastOrNull { it.startsWith("Saved", true) || it.contains("ago") } ?: parts.firstOrNull())
        ?.replace(" months", " mo")?.replace(" month", " mo")?.replaceFirstChar { it.uppercase() }
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Open ${p.title}") {
            if (p.openId != null) AtlasXNav.pendingOpen.value = com.nuvio.app.features.home.MetaPreview(id = p.openId, type = p.openType ?: "movie", name = p.title, poster = p.poster)
            else AtlasXHooks.findInLibrary?.invoke(p.title)
        },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(X.Border)) {
            if (!p.poster.isNullOrBlank()) coil3.compose.AsyncImage(
                model = p.poster, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize(),
            )
            if (badge != null) Text(
                badge, color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0xBF0A0614)).padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Text(p.title, color = X.Text, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        line?.let { Text(it, color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    }
}

/** p.5: poster, title, matched genres and saved age (or viewing history); the whole row opens the title page. */
@Composable
private fun CompactPickRow(p: DnaPick) {
    val genres = p.why.removePrefix("Matches your top genres: ").takeIf { p.why.startsWith("Matches your top genres: ") }
        ?.substringBefore(" · ")?.split(",")?.map { it.trim().replaceFirstChar { c -> c.uppercase() } }?.filter { it.isNotEmpty() }
    val line1 = genres?.joinToString(" · ") ?: p.why.substringBefore(" · ")
    val line2 = (if (genres != null) p.why.substringAfter(" · ", "") else p.why.substringAfter(" · ", ""))
        .takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Open ${p.title}") {
            if (p.openId != null) AtlasXNav.pendingOpen.value = com.nuvio.app.features.home.MetaPreview(id = p.openId, type = p.openType ?: "movie", name = p.title, poster = p.poster)
            else AtlasXHooks.findInLibrary?.invoke(p.title)
        }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp).height(62.dp).clip(RoundedCornerShape(6.dp)).background(X.Border)) {
            if (!p.poster.isNullOrBlank()) coil3.compose.AsyncImage(
                model = p.poster, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(line1, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            line2?.let { Text(it, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
        }
        Text("›", color = X.Text, fontSize = 20.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun ShareBar(s: DnaShare) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) { contentDescription = "${s.label} ${s.percent} percent" }, verticalAlignment = Alignment.CenterVertically) {
        Text(s.label, color = X.Text, fontSize = 13.sp, modifier = Modifier.width(120.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(X.Border)) {
            Box(Modifier.fillMaxWidth(s.percent / 100f).fillMaxHeight().clip(RoundedCornerShape(50)).background(X.Accent))
        }
        Spacer(Modifier.width(8.dp))
        Text("${s.percent}%", color = X.Muted, fontSize = 12.sp, modifier = Modifier.width(40.dp))
    }
}

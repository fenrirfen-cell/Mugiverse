package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Story Memory characters (data only; the gallery and detail page are Claude 1's).
 *
 * Sources: AniList characters of the anime entries (names, aliases, role, portrait = the character's own image, never
 * a voice actor's photo) and TMDB per-episode voice credits (which episodes a character spoke in).
 *
 * Spoiler protection — every character says how its appearance was established:
 * - [Established.EPISODE]: credited in an episode you've watched (credits miss silent appearances and can name a
 *   character before the story reveals who they are, so only the name and portrait are treated as safe).
 * - [Established.FINISHED_ENTRY]: in the AniList cast of a season/movie you've finished.
 * - [Established.UNKNOWN]: listed by AniList for the season you're watching, but not credited in your episodes yet.
 * Biographies are never assumed safe: [StoryCharacter.description] is shown only after an individual reveal or in
 * Full story mode; aliases AniList marks as spoilers only in Full story mode.
 */
object StoryCharacters {

    enum class SpoilerMode { SPOILER_SAFE, REVEAL_INDIVIDUAL, FULL_STORY }

    enum class Established { EPISODE, FINISHED_ENTRY, UNKNOWN }

    data class StoryCharacter(
        val aniListId: Int?,
        val name: String,
        val nativeName: String? = null,
        val aliases: List<String> = emptyList(),
        /** Names AniList marks as spoilers (Full story mode only). */
        val spoilerAliases: List<String> = emptyList(),
        /** MAIN, SUPPORTING, BACKGROUND (AniList), or null when only a credit names them. */
        val role: String? = null,
        /** The character's own portrait (AniList). */
        val image: String? = null,
        /** AniList's biography with its marked spoilers removed — still may reveal later events (show only on reveal). */
        val description: String? = null,
        /** The full biography including marked spoilers (Full story mode only). */
        val fullDescription: String? = null,
        val established: Established = Established.UNKNOWN,
        /** "Season 3 · Episode 1", "HAIKYU!! 2nd Season" */
        val establishedAt: String? = null,
        val sources: List<String> = emptyList(),
        /** Who plays them (TMDB credits), shown as text only — an actor's photo is never used as the portrait. */
        val playedBy: String? = null,
    ) {
        /** Shown (name + portrait) in this mode without a reveal. */
        fun visibleIn(mode: SpoilerMode): Boolean = mode == SpoilerMode.FULL_STORY || established != Established.UNKNOWN
    }

    // ------------------------------------------------------------------ pure rules (tested)

    private val creditSuffix = Regex("""\s*\((voice|voices|uncredited|archive footage|english version|japanese version|voice:[^)]*)\)\s*""", RegexOption.IGNORE_CASE)

    /** "Daichi Sawamura (voice)" → "Daichi Sawamura"; several roles "A / B" are kept as separate names by [creditNames]. */
    fun cleanCredit(raw: String): String = raw.replace(creditSuffix, " ").replace(Regex("\\s+"), " ").trim()

    private val generic = Regex(
        """^(the\s+)?((male|female|young|old|little)\s+)?(student|announcer|commentator|narrator|referee|spectator|""" +
            """crowd|cheering section|audience|fan|staff|member|player|teammate|classmate|boy|girl|man|woman|kid|child|""" +
            """guard|soldier|villager|customer|clerk|waiter|waitress|teacher|doctor|nurse|reporter|reporters|""" +
            """voice|various|additional voices|others?|self|himself|herself|themselves|host|co-host|contestant|guest)(\s+[a-z0-9#]{1,2})?$""",
        RegexOption.IGNORE_CASE,
    )

    /** An unnamed background role ("Karasuno Student A", "Female Announcer", "Shiratorizawa Cheering Section"). */
    fun isUnnamed(name: String): Boolean {
        val n = name.trim()
        if (n.length < 2) return true
        if (generic.matches(n)) return true
        val words = n.split(' ')
        // "<Team/School> Student A", "<Team> Cheering Section", "Announcer B", "#1"
        if (words.size >= 2 && generic.matches(words.drop(1).joinToString(" "))) return true
        if (words.size >= 3 && generic.matches(words.drop(2).joinToString(" "))) return true
        return trailingExtra.matches(n)
    }

    private val trailingExtra = Regex(""".*\b(cheering section|student [a-z]|announcer( [a-z])?|#\d+)$""", RegexOption.IGNORE_CASE)
    private val nonWord = Regex("[^\\p{L}\\p{N} ]")

    /** Character names from one episode's credit text (several roles split, suffixes removed, extras dropped). */
    fun creditNames(raw: String): List<String> =
        raw.split(" / ", "/").map { cleanCredit(it) }.filter { it.isNotBlank() && !isUnnamed(it) }

    /** Normalised name (accents, long vowels, punctuation, family/given order ignored); "" for no name. */
    fun nameKey(s: String): String = key(s)

    private fun key(s: String): String = s.lowercase()
        .replace("ō", "o").replace("ū", "u").replace("ā", "a").replace("ī", "i").replace("ē", "e")
        .replace("ou", "o").replace("uu", "u").replace(nonWord, " ")
        .split(' ').filter { it.isNotBlank() }.sorted().joinToString(" ")

    /** Same person: names equal once accents/long vowels and the order of family and given name are ignored. */
    fun sameName(a: String, b: String): Boolean = key(a).isNotEmpty() && key(a) == key(b)

    /** AniList marks spoilers as ~!…!~; this removes them (the rest can still reveal later events). */
    fun withoutMarkedSpoilers(desc: String?): String? = desc
        ?.replace(Regex("~!.*?!~", RegexOption.DOT_MATCHES_ALL), "")
        ?.replace(Regex("<[^>]+>"), "")
        ?.replace(Regex("\\n{3,}"), "\n\n")?.trim()?.takeIf { it.isNotBlank() }

    /**
     * Merges AniList characters with the credits of your watched episodes into one de-duplicated list, most important
     * first. [credited]: character name → where you met them ("Season 3 · Episode 1"), from watched episodes only.
     * [finished]: AniList character ids of seasons/movies you've finished → that entry's title.
     */
    fun merge(
        aniList: List<StoryCharacter>,
        credited: Map<String, String>,
        finished: Map<Int, String>,
    ): List<StoryCharacter> {
        val out = ArrayList<StoryCharacter>()
        val usedCredits = HashSet<String>()
        aniList.distinctBy { it.aniListId ?: it.name }.forEach { c ->
            val credit = credited.entries.firstOrNull { (n, _) -> (listOf(c.name) + c.aliases).any { sameName(it, n) } }
            if (credit != null) usedCredits += credit.key
            val finishedIn = c.aniListId?.let { finished[it] }
            out += when {
                credit != null -> c.copy(established = Established.EPISODE, establishedAt = credit.value, sources = (c.sources + "TMDB episode credits").distinct())
                finishedIn != null -> c.copy(established = Established.FINISHED_ENTRY, establishedAt = finishedIn)
                else -> c.copy(established = Established.UNKNOWN, establishedAt = null)
            }
        }
        // credited names AniList doesn't list (no portrait, no biography)
        credited.filterKeys { it !in usedCredits }.forEach { (n, at) ->
            if (out.none { sameName(it.name, n) }) out += StoryCharacter(null, n, established = Established.EPISODE, establishedAt = at, sources = listOf("TMDB episode credits"))
        }
        val roleRank = mapOf("MAIN" to 0, "SUPPORTING" to 1, null to 2, "BACKGROUND" to 3)
        return out.sortedWith(compareBy({ roleRank[it.role] ?: 2 }, { if (it.image == null) 1 else 0 }))
    }

    /**
     * Pure (tested): the MAIN characters of an entry you've started — the protagonists you meet from its first
     * episode — count as met by name and portrait (biographies still need a reveal). Supporting/background characters
     * of a started entry don't (they may appear later in it).
     */
    private val groupWords = Regex(
        """\b(club|team|association|committee|council|section|squad|academy|school|high|university|family|clan|guild|""" +
            """company|corporation|army|corps|unit|crew|gang|society|federation|organization|organisation|staff|members)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val roleWords = (
        "a an the of and in at from on his her their my old young little big tall short fat thin elderly first second third " +
            "king queen prince princess lord lady emperor empress duke duchess knight squire soldier guard sentry captain commander " +
            "general officer sergeant chief elder mayor priest priestess monk nun bishop shop owner shopkeeper merchant vendor " +
            "innkeeper bartender barkeep waiter waitress maid butler servant cook chef baker farmer fisherman hunter villager " +
            "townsperson citizen passerby bystander customer patron guest visitor traveler traveller adventurer mage wizard " +
            "witch sorcerer magic bandit thief robber pirate assassin demon monster dragon beast man woman men women boy girl " +
            "child children kid kids baby mother father mom dad wife husband son daughter brother sister grandmother grandfather " +
            "grandma grandpa uncle aunt doctor nurse teacher student professor principal clerk receptionist driver pilot sailor " +
            "reporter journalist announcer narrator host anchor police policeman cop detective agent officer judge lawyer " +
            "worker employee manager boss assistant secretary attendee attendant funeral wedding party crowd member members " +
            "leader gang thug henchman minion goon bully fan fans singer dancer musician actor actress photographer operator " +
            "scientist researcher engineer technician mechanic nobleman noblewoman noble peasant slave prisoner inmate " +
            "warden executioner messenger scout spy healer cleric archer swordsman warrior fighter champion opponent rival " +
            "stranger neighbor neighbour friend classmate coworker colleague partner client patient victim survivor refugee"
        ).split(' ').toHashSet()

    /**
     * Pure (tested): a credit that only describes a role ("King", "Magic Shop Owner", "Funeral Attendee", "Old Man")
     * rather than naming someone — every word is an ordinary role / descriptor word. Used for TMDB-only credits;
     * an AniList character keeps its name even when it is one of these words (One-Punch Man's "King").
     */
    fun isRoleDescription(name: String): Boolean {
        val words = name.lowercase().replace(Regex("[^\\p{L}' ]"), " ").split(' ').filter { it.isNotBlank() }
        return words.isNotEmpty() && words.all { it in roleWords || it.removeSuffix("'s") in roleWords }
    }

    /** Pure (tested): a group or organisation listed as a "character" (e.g. "Karasuno Girls' Volleyball Club"). */
    fun isGroup(name: String): Boolean = groupWords.containsMatchIn(name)

    fun mainCastMet(cast: List<StoryCharacter>): List<Int> = cast.filter { it.role == "MAIN" }.mapNotNull { it.aniListId }

    // ------------------------------------------------------------------ AniList

    private val json = Json { ignoreUnknownKeys = true }

    /** The AniList cast of one anime entry (cached 7 days). */
    suspend fun aniListCast(mediaId: Int): List<StoryCharacter> {
        if (mediaId <= 0) return emptyList()
        val q = "query(\$id:Int){Media(id:\$id,type:ANIME){characters(sort:[ROLE,RELEVANCE,ID],perPage:50){edges{role " +
            "node{id name{full native alternative alternativeSpoiler} image{large} description}}}}}"
        val body = buildJsonObject { put("query", q); put("variables", buildJsonObject { put("id", mediaId) }) }.toString()
        val text = runCatching {
            AniDramaDiskCache.text("atlasx|chars|$mediaId", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) {
                httpPostJson("https://graphql.anilist.co", body)
            }
        }.getOrNull() ?: return emptyList()
        val edges = (((json.parseToJsonElement(text) as? JsonObject)?.get("data") as? JsonObject)?.get("Media") as? JsonObject)
            ?.let { (it["characters"] as? JsonObject)?.get("edges") as? JsonArray }.orEmpty()
        return edges.mapNotNull { e ->
            val eo = e as? JsonObject ?: return@mapNotNull null
            val n = eo["node"] as? JsonObject ?: return@mapNotNull null
            val name = n["name"] as? JsonObject
            val full = name.s("full") ?: return@mapNotNull null
            val desc = n.s("description")
            StoryCharacter(
                aniListId = n.s("id")?.toIntOrNull(), name = full, nativeName = name.s("native"),
                aliases = name.a("alternative"), spoilerAliases = name.a("alternativeSpoiler"),
                role = eo.s("role"), image = (n["image"] as? JsonObject).s("large"),
                description = withoutMarkedSpoilers(desc), fullDescription = desc?.replace(Regex("<[^>]+>"), "")?.replace("~!", "")?.replace("!~", ""),
                sources = listOf("AniList"),
            )
        }
    }

    private fun JsonObject?.s(k: String): String? = (this?.get(k) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
    private fun JsonObject?.a(k: String): List<String> = (this?.get(k) as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.takeIf { s -> s.isNotBlank() } }

}

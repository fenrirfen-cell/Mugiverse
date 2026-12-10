package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Portraits of fictional characters for TV shows and movies (non-anime), where TMDB has none.
 *
 * Source: Wikidata — the work by its exact TMDB id (TV P4983, movie P4947; never by title), its characters (P674
 * "characters" or P1441 "present in work"), and a character's own image (P18), which lives on Wikimedia Commons
 * (freely licensed; credited as such). Only items that are fictional characters (P31/P279* Q95074) and not humans.
 * An image that is also the image of any human item (an actor's photo) is rejected, so an actor is never shown as
 * the character. Characters without such an image keep the letter placeholder. Matched to credits by name only
 * within this one work. Investigation note: most live-action TV characters have no free image at all — this fills
 * what exists (often animated characters and literary figures) and nothing else.
 */
internal object CharacterPortraits {

    data class Portrait(val name: String, val url: String)

    /** Pure (tested): the Wikidata query for one work. [kind] = "tv" or "movie". */
    fun query(kind: String, tmdbId: String): String {
        val prop = if (kind == "movie") "P4947" else "P4983"
        val id = tmdbId.filter { it.isDigit() }
        return """
            SELECT ?char ?charLabel ?image WHERE {
              ?work wdt:$prop "$id" .
              { ?work wdt:P674 ?char } UNION { ?char wdt:P1441 ?work }
              ?char wdt:P18 ?image .
              ?char wdt:P31/wdt:P279* wd:Q95074 .
              FILTER NOT EXISTS { ?char wdt:P31 wd:Q5 }
              FILTER NOT EXISTS { ?person wdt:P18 ?image ; wdt:P31 wd:Q5 }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
            } LIMIT 300
        """.trimIndent()
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Pure (tested): normalised character name → portrait (first image per character; a thumbnail URL). */
    fun parse(text: String): Map<String, Portrait> = runCatching {
        val rows = ((json.parseToJsonElement(text) as? JsonObject)?.get("results") as? JsonObject)?.get("bindings") as? JsonArray ?: return emptyMap()
        val out = LinkedHashMap<String, Portrait>()
        rows.forEach { r ->
            val o = r as? JsonObject ?: return@forEach
            fun v(k: String) = ((o[k] as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull
            val name = v("charLabel") ?: return@forEach
            val image = v("image") ?: return@forEach
            // an unlabelled item comes back as its Q-id: no name to match credits with
            if (Regex("Q\\d+").matches(name)) return@forEach
            val url = image.replace("http://", "https://") + (if ('?' in image) "&" else "?") + "width=300"
            out.putIfAbsent(StoryCharacters.nameKey(name), Portrait(name, url))
        }
        out
    }.getOrDefault(emptyMap())

    /** Portraits for a TMDB work (cached 14 days; offline or unreachable = none). */
    suspend fun forWork(kind: String, tmdbId: String): Map<String, Portrait> {
        val q = query(kind, tmdbId)
        val text = runCatching {
            AniDramaDiskCache.text("atlasx|portraits|$kind|$tmdbId", 14 * AniDramaDiskCache.DAY, survivesRefresh = true) {
                httpGetText("https://query.wikidata.org/sparql?format=json&query=" + q.encodeURLParameter())
            }
        }.getOrNull() ?: return emptyMap()
        return parse(text)
    }

    /**
     * Pure (tested): the portrait for a credited character in this work — the same normalised name, or the credit's
     * full name containing the Wikidata name as whole words (credits often add a surname or title). Never across works.
     */
    fun match(portraits: Map<String, Portrait>, characterName: String): Portrait? {
        val k = StoryCharacters.nameKey(characterName)
        portraits[k]?.let { return it }
        val words = k.split(' ').toSet()
        return portraits.entries.filter { (pk, _) -> pk.split(' ').let { it.size >= 2 && words.containsAll(it) } }.singleOrNull()?.value
    }
}

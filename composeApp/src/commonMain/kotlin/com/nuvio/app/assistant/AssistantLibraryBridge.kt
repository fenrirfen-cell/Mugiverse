package com.nuvio.app.assistant

/**
 * Decides whether something said to the Cinema assistant is a reading request for the Library's Reading Assistant.
 * Nothing switches until you tap "Open in Library"; only the words you typed or said are passed along, and nothing
 * about the Library is read on this side.
 *
 * Explicit intent wins: "read …", "next chapter of …", "find a manhwa …", "what should I read" go to the Library;
 * "play / watch / episode / season …" stay in Cinema. A reading word that may just be part of a title ("Chapter 27",
 * "The Reader") is AMBIGUOUS: Cinema still looks the title up, and "Open in Library" is offered next to its answer.
 */
object AssistantLibraryBridge {
    /** Opens the Library's Reading Assistant with this request (set on Android; null elsewhere). */
    var askLibrary: ((query: String) -> Unit)? = null

    enum class Route { CINEMA, LIBRARY, AMBIGUOUS }

    private val watching = Regex(
        "\\b(watch|watching|play|stream|episodes?|ep\\.?|season|movie|film|dub|dubbed|sub|subbed|4k|1080p|trailer|anime of)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val types = "manga|manhwa|manhua|webtoons?|light novels?|web novels?|novels?|comics?|one-?shots?|ln"
    private val explicitReading = listOf(
        // a reading verb at the start: "read …", "continue reading …", "reread …"
        Regex("^\\s*(please\\s+)?(read|reread|re-read|continue reading|keep reading|resume reading|start reading)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(next|last|latest|new|unread)\\s+(chapters?|ch\\.?|volumes?|vol\\.?)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(chapters?|ch\\.?|volumes?|vol\\.?)\\s*\\d+(\\.\\d+)?\\s+of\\b", RegexOption.IGNORE_CASE),
        Regex("\\S.*\\b(chapter|ch\\.?|volume|vol\\.?)\\s*\\d+", RegexOption.IGNORE_CASE), // "Bleach chapter 1" (a title before it)
        Regex("\\b(find|search|show|recommend|suggest|any|some|a|good)\\b.*\\b($types)\\b", RegexOption.IGNORE_CASE),
        Regex("^\\s*($types)\\s*$", RegexOption.IGNORE_CASE),
        Regex("\\b(what|something)\\b.*\\bto read\\b|\\bshould i read\\b|\\bmy (library|bookshelf|books)\\b|\\breading list\\b", RegexOption.IGNORE_CASE),
    )
    private val readingWord = Regex(
        "\\b(read|reading|reader|reread|chapters?|ch\\.?|manga|manhwa|manhua|webtoons?|novels?|light novel|ln|volumes?|vol\\.?|comics?|one-?shot|library|bookshelf)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String): Route = when {
        watching.containsMatchIn(text) -> Route.CINEMA
        explicitReading.any { it.containsMatchIn(text) } -> Route.LIBRARY
        readingWord.containsMatchIn(text) -> Route.AMBIGUOUS
        else -> Route.CINEMA
    }

    /** Kept for callers that only need yes/no: true only for explicit reading requests. */
    fun isReadingRequest(text: String): Boolean = route(text) == Route.LIBRARY
}

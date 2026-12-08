package com.nuvio.app.assistant

/**
 * Hands reading requests ("next chapter of …", "find a manhwa", "what should I read") from the Cinema
 * assistant to the Library's Reading Assistant. Nothing switches until you tap "Open in Library"; only the
 * words you typed or said are passed along, and nothing about the Library is read on this side.
 */
object AssistantLibraryBridge {
    /** Opens the Library's Reading Assistant with this request (set on Android; null elsewhere). */
    var askLibrary: ((query: String) -> Unit)? = null

    private val readingWords = Regex(
        "\\b(read|reading|reread|chapters?|ch\\.?|manga|manhwa|manhua|webtoons?|novels?|light novel|ln|volumes?|vol\\.?|comics?|one-?shot|my library|bookshelf)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val watchingWords = Regex(
        "\\b(watch|watching|play|stream|episodes?|ep\\.?|season|movie|film|dub|dubbed|sub|subbed|4k|1080p|trailer)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** A reading request when it names reading and doesn't name watching (watching wins, it's the Cinema assistant). */
    fun isReadingRequest(text: String): Boolean =
        readingWords.containsMatchIn(text) && !watchingWords.containsMatchIn(text)
}

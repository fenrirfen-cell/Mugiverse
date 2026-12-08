package com.nuvio.app.assistant

import com.nuvio.app.assistant.AssistantLibraryBridge.Route
import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantLibraryBridgeTest {
    private fun r(s: String) = AssistantLibraryBridge.route(s)

    @Test
    fun readingRequestsGoToTheLibrary() {
        listOf(
            "next chapter of One Piece",
            "find a manhwa about cooking",
            "what should I read",
            "continue reading Frieren",
            "show me light novels",
            "read Berserk",
            "Bleach chapter 1",
            "chapter 27 of Vagabond",
            "manhwa",
        ).forEach { assertEquals(Route.LIBRARY, r(it), it) }
    }

    @Test
    fun watchingRequestsStayInCinema() {
        listOf(
            "play the next episode of The Rookie",
            "watch Dune in 4K",
            "next episode of Frieren dub",
            "watch the anime of Chainsaw Man manga",
            "play Spirited Away",
            "play Chapter 27",
            "watch The Reader",
            "Inception",
        ).forEach { assertEquals(Route.CINEMA, r(it), it) }
    }

    @Test
    fun titlesThatContainReadingWordsAreAmbiguous() {
        listOf("Chapter 27", "The Reader", "The Library", "Ready Player One volume").forEach { assertEquals(Route.AMBIGUOUS, r(it), it) }
    }
}

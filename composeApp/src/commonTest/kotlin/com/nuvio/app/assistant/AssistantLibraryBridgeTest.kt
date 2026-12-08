package com.nuvio.app.assistant

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantLibraryBridgeTest {
    @Test
    fun readingRequestsGoToTheLibrary() {
        listOf(
            "next chapter of One Piece",
            "find a manhwa about cooking",
            "what should I read",
            "continue reading Frieren",
            "show me light novels",
        ).forEach { assertTrue(AssistantLibraryBridge.isReadingRequest(it), it) }
    }

    @Test
    fun watchingRequestsStayInCinema() {
        listOf(
            "play the next episode of The Rookie",
            "watch Dune in 4K",
            "next episode of Frieren dub",
            "watch the anime of Chainsaw Man manga",
            "play Spirited Away",
        ).forEach { assertFalse(AssistantLibraryBridge.isReadingRequest(it), it) }
    }
}

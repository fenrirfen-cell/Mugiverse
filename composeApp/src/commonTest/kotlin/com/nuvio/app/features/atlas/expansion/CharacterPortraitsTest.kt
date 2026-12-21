package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Character portraits for TV / movies: the character's own free image, never an actor's photo, by exact TMDB id. */
class CharacterPortraitsTest {

    @Test fun queryUsesTheExactTmdbIdAndRejectsHumanImages() {
        val q = CharacterPortraits.query("tv", "387")
        assertTrue("wdt:P4983 \"387\"" in q)
        assertTrue("FILTER NOT EXISTS { ?person wdt:P18 ?image ; wdt:P31 wd:Q5 }" in q)
        assertTrue("wdt:P4947 \"603\"" in CharacterPortraits.query("movie", "603"))
        assertTrue("\"1\"" in CharacterPortraits.query("tv", "1\" } DELETE {")) // digits only
    }

    @Test fun parsedAndMatchedWithinTheWorkByName() {
        val text = """{"results":{"bindings":[
            {"charLabel":{"value":"SpongeBob SquarePants"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/S.png"}},
            {"charLabel":{"value":"Q123"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/X.png"}},
            {"charLabel":{"value":"Squidward"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Q.png"}}]}}"""
        val p = CharacterPortraits.parse(text)
        assertEquals(2, p.size)
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/S.png?width=300", CharacterPortraits.match(p, "SpongeBob SquarePants")!!.url)
        assertEquals("Squidward", CharacterPortraits.match(p, "Squidward")!!.name)
        assertNull(CharacterPortraits.match(p, "Patrick Star"))
        assertEquals(emptyMap(), CharacterPortraits.parse("not json"))
    }
}

package com.mugiverse.community

import com.mugiverse.community.party.PartySocketOpener
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession
import kotlinx.coroutines.test.TestScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartyTypingTest {
    @Test
    fun answersFitWhatTheFriendSaid() {
        assertEquals(listOf("Yes", "No"), PartyTyping.answers("Did you see his hand?").take(2))
        assertEquals(listOf("Yes", "No"), PartyTyping.answers("did u see that").take(2))
        assertEquals(listOf("Yes", "No"), PartyTyping.answers("Wait, you ready?").take(2))
        // "Yes" makes no sense for these
        for (q in listOf("Who is that?", "Wait, who is that?", "what happened", "Where’s he going?", "omg. how?")) assertEquals("No idea", PartyTyping.answers(q).first(), q)
        for (q in listOf(null, "", "That fight was so good", "what", "Haha")) assertEquals("No way!", PartyTyping.answers(q).first(), "$q")
        for (q in listOf(null, "ok?", "who?")) assertEquals(3, PartyTyping.answers(q).size)
    }

    private fun typed(keys: String) = keys.fold("") { t, c -> PartyTyping.type(t, "$c") }

    @Test
    fun typingFixesTheSmallThings() {
        assertEquals("Yes he did. Wow", typed("yes he did. wow"))
        assertEquals("I think I know ", typed("i think i know "))
        assertEquals("A b", typed("a   b"))
        assertEquals("", typed("  "))
        assertEquals("3.5", typed("3.5"))
        assertEquals(PartyTyping.MAX_LINE, typed("a".repeat(500)).length)
        assertEquals("Yes and I", PartyTyping.toSend(" Yes and i "))
        assertEquals("", PartyTyping.erase(""))
        assertEquals("Hi", PartyTyping.erase("Hi😮"))
    }

    @Test
    fun swappingAWord() {
        assertEquals("Yes, he moved it first ", PartyTyping.swapWord("Yes, he moved it frist", "first"))
        assertEquals("Don't ", PartyTyping.swapWord("Dont", "don't"))
        assertEquals("Ok ", PartyTyping.swapWord("Ok ", "first")) // no word being typed
        assertNull(PartyTyping.wordAtEnd("ok "))
        assertNull(PartyTyping.wordAtEnd("a"))
        assertEquals("don't", PartyTyping.wordAtEnd("I don't"))
        val long = "a".repeat(PartyTyping.MAX_LINE)
        assertEquals(long, PartyTyping.swapWord(long, "b".repeat(PartyTyping.MAX_LINE)))
    }

    @Test
    fun everyLetterHasAKey() {
        val keys = (PartyTyping.LETTERS_LEFT + PartyTyping.LETTERS_RIGHT).joinToString("")
        assertTrue(('a'..'z').all { c -> keys.count { it == c } == 1 })
        assertTrue(('0'..'9').all { it in (PartyTyping.SIGNS_LEFT + PartyTyping.SIGNS_RIGHT).joinToString("") })
    }

    private fun session(everyone: Boolean, you: String): WatchPartySession {
        val s = WatchPartySession("p", PartySocketOpener { _, _ -> }, TestScope())
        s.handle("""{"t":"hello","you":"$you","serverMs":100000,"state":{"playing":true,"positionMs":60000,"at":100000,"rate":1,"seq":3,"host":"h","everyoneControls":$everyone},"presence":[],"stamps":true}""")
        s.connectedForTest()
        return s
    }

    @Test
    fun pauseReallyPausesOrAsksTheHost() {
        val host = session(false, "h")
        assertTrue(host.wish("pause"))
        assertTrue(host.wish("back"))
        assertFalse(host.wish("stop"))
        val sent = host.drainOutgoing()
        assertEquals(2, sent.size)
        assertTrue("\"action\":\"pause\"" in sent[0] && "\"action\":\"seek\"" in sent[1] && "\"positionMs\":50" in sent[1], sent.toString())

        val guest = session(false, "g")
        assertTrue(guest.wish("pause"))
        assertFalse(guest.wish("pause")) // not again right away
        assertEquals(listOf("""{"t":"ask","what":"pause"}"""), guest.drainOutgoing())
        assertTrue("\"control\"" in session(true, "g").also { it.wish("pause") }.drainOutgoing().single())
    }

    @Test
    fun onlySomeoneWhoCanSeesTheQuestion() {
        val ask = """{"t":"ask","from":"g","what":"back","serverMs":100000}"""
        val guest = session(false, "x").also { it.handle(ask) }
        assertNull(guest.view.value.ask)
        val host = session(false, "h")
        host.handle("""{"t":"ask","from":"g","what":"<b>","serverMs":100000}""")
        assertNull(host.view.value.ask)
        host.handle(ask)
        assertEquals("back", host.view.value.ask?.what)
        host.grantAsk()
        assertNull(host.view.value.ask)
        assertTrue("\"seek\"" in host.drainOutgoing().single())
    }

    private class Fake : com.mugiverse.community.party.WatchPartyPlayer {
        val got = mutableListOf<com.mugiverse.community.party.PlayerCommand>()
        override fun snapshot() = com.mugiverse.community.party.PlayerSnapshot(1_000, false, sourceKey = "a")
        override fun apply(command: com.mugiverse.community.party.PlayerCommand) { got += command }
    }

    @Test
    fun theNextEpisodeTakesTheOthersAlong() {
        fun hello(you: String) = WatchPartySession("p", PartySocketOpener { _, _ -> }, TestScope()).also {
            it.handle("""{"t":"hello","you":"$you","serverMs":100000,"state":{"playing":true,"positionMs":60000,"at":100000,"rate":1,"seq":3,"host":"h","episode":{"season":1,"episode":1}},"presence":[{"id":"h","status":"playing"},{"id":"g","status":"playing"},{"id":"chatting","status":"away"}]}""")
        }
        val host = hello("h")
        host.moveToEpisode(1, 1) // already there
        assertTrue(host.drainOutgoing().isEmpty())
        host.moveToEpisode(1, 2)
        assertEquals(listOf("""{"t":"episode","season":1,"episode":2}"""), host.drainOutgoing())
        assertEquals(listOf("g"), host.view.value.waitingFor) // not someone who only chats
        val player = Fake()
        host.attachPlayer(player, com.mugiverse.community.party.CheckedSource("a", com.mugiverse.community.party.Eligibility.Supported))
        host.drainOutgoing()
        host.startNow()
        assertTrue(com.mugiverse.community.party.PlayerCommand.Play in player.got)
        assertNull(host.view.value.waitingFor)
        assertTrue("\"action\":\"play\"" in host.drainOutgoing().single())
        val guest = hello("g")
        guest.moveToEpisode(1, 2)
        assertTrue(guest.drainOutgoing().isEmpty())
    }

    @Test
    fun typingShowsAndGoesAway() {
        val s = session(false, "me")
        s.typing()
        s.typing() // now and then, not for every letter
        assertEquals(listOf("""{"t":"typing"}"""), s.drainOutgoing())
        s.handle("""{"t":"typing","from":"me","serverMs":1}""")
        assertTrue(s.view.value.typing.isEmpty())
        s.handle("""{"t":"typing","from":"g","serverMs":1}""")
        s.handle("""{"t":"typing","from":"g","serverMs":1}""")
        assertEquals(listOf("g"), s.view.value.typing)
        s.handle("""{"type":"changed"}""") // the message is there
        assertTrue(s.view.value.typing.isEmpty())
    }

    @Test
    fun theKeysFitEveryScreen() {
        // upright phones, a wide phone, a fold, tablets both ways
        for (w in listOf(320f, 360f, 412f, 480f, 600f, 673f, 800f, 915f, 1280f)) {
            val half = PartyTyping.halfOf(w)
            assertTrue(half * 2 + 20 <= w, "$w")
            assertTrue(half / 5 >= 28f, "$w: keys too small")
        }
        assertTrue(PartyTyping.beside(800f, 360f))
        assertFalse(PartyTyping.beside(412f, 915f))
        assertFalse(PartyTyping.beside(800f, 1280f))
        // upright: the whole video fits above, also under a camera hole, and the keys always have room
        for ((w, h) in listOf(360f to 780f, 412f to 915f, 673f to 841f, 800f to 1280f)) for (top in listOf(0f, 48f)) {
            val below = PartyTyping.below(w, h, top)
            assertTrue(h - top - below >= w * 9 / 16, "$w x $h: video cut")
            assertTrue(below >= 280f, "$w x $h: no room")
        }
    }

    @Test
    fun theLookIsKept() {
        val all = com.mugiverse.community.party.ChatLook(false, com.mugiverse.community.party.ChatLook.Back.Solid, true, com.mugiverse.community.party.ChatLook.Size.Big)
        assertEquals(all, com.mugiverse.community.party.ChatLook.read(all.save()))
        for (bad in listOf(null, "", "x", "1,What,0,Huge")) assertEquals(com.mugiverse.community.party.ChatLook(), com.mugiverse.community.party.ChatLook.read(bad))
    }
}

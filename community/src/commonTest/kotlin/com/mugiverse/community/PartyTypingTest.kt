package com.mugiverse.community

import com.mugiverse.community.party.PartySocketOpener
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
        val all = com.mugiverse.community.party.ChatLook(false, com.mugiverse.community.party.ChatLook.Back.Solid, true, com.mugiverse.community.party.ChatLook.Size.Big, 10)
        assertEquals(all, com.mugiverse.community.party.ChatLook.read(all.save()))
        // saved before there was a slider, or nonsense: Glass
        for (old in listOf("1,Shade,0,Normal", "1,Shade,0,Normal,900", "1,Shade,0,Normal,x")) assertEquals(45, com.mugiverse.community.party.ChatLook.read(old).keys)
        for (bad in listOf(null, "", "x", "1,What,0,Huge")) assertEquals(com.mugiverse.community.party.ChatLook(), com.mugiverse.community.party.ChatLook.read(bad))
    }

    /** Pretend thumbs that land next to where they aim: how many letters come out right. */
    private fun thumbs(rows: List<String>, width: Float, height: Float, spread: Double, guess: Boolean): Pair<Double, Double> {
        val touch = com.mugiverse.community.party.KeyTouch
        val spots = touch.spots(rows.map { touch.row(it) }, width, height, 4f, 6f)
        val r = kotlin.random.Random(7)
        fun off() = (kotlin.math.sqrt(-2 * kotlin.math.ln(1 - r.nextDouble())) * kotlin.math.cos(2 * kotlin.math.PI * r.nextDouble()) * spread).toFloat()
        var boxes = 0; var picked = 0; var n = 0
        val said = "did you see his hand omg no way that was so good wait who is that guy this part is so sad pause for a sec what did he say yes he moved it first are you still watching next episode please look at his face im crying"
        repeat(60) {
            var before: Char? = null
            for (c in said) {
                if (c == ' ') { before = null; continue }
                val k = spots.first { it.id == "$c" }
                val x = k.x + k.w / 2 + off(); val y = k.y + k.h / 2 + off()
                n++
                if (spots.firstOrNull { x >= it.x && x < it.x + it.w && y >= it.y && y < it.y + it.h }?.id == "$c") boxes++
                if (touch.pick(spots, x, y, before, guess)?.id == "$c") picked++
                before = c
            }
        }
        return 100.0 * boxes / n to 100.0 * picked / n
    }

    @Test
    fun tapsNextToAKeyStillCount() {
        val touch = com.mugiverse.community.party.KeyTouch
        for ((name, width) in listOf("small phone" to 250f, "chat" to 284f, "wide chat" to 360f)) for (spread in listOf(6.0, 8.0, 9.4)) {
            val (before, plain) = thumbs(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm?"), width, 42f, spread, false)
            val smart = thumbs(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm?"), width, 42f, spread, true).second
            println("TOUCH $name $spread: before ${before.toInt()} closest ${plain.toInt()} with guess ${smart.toInt()}")
            assertTrue(plain > before && smart >= plain - 0.5, "$name $spread")
        }
        // the middle of a key is always that key, however odd the word
        val spots = touch.spots(listOf(touch.row("qwertyuiop"), touch.row("asdfghjkl"), touch.row("zxcvbnm?") + (PartyTyping.ERASE to 1f), listOf(touch.SIGNS to 1.6f, touch.SPACE to 4f, touch.SEND to 1.8f)), 284f, 42f, 4f, 6f)
        for (k in spots) for (b in listOf<Char?>(null) + ('a'..'z')) assertEquals(k.id, touch.pick(spots, k.x + k.w / 2, k.y + k.h / 2, b, true)?.id)
        // Send never goes off from a tap on the row above it, and space works along its whole width
        val space = spots.first { it.id == touch.SPACE }
        for (i in 1..9) assertEquals(touch.SPACE, touch.pick(spots, space.x + space.w * i / 10, space.y + space.h / 2, 't', true)?.id)
        val send = spots.first { it.id == touch.SEND }
        assertTrue(touch.pick(spots, send.x + send.w / 2, send.y - 14f, 'e', true)?.id != touch.SEND)
        assertTrue(spots.all { it.x >= 0 && it.x + it.w <= 284.01f })
    }

    @Test
    fun theNextEpisodeStartsWhenEveryoneWatchingIsReady() {
        val scope = TestScope()
        val s = WatchPartySession("p", PartySocketOpener { _, _ -> }, scope)
        val who = """[{"id":"h","status":"playing"},{"id":"g","status":"playing"},{"id":"chatting","status":"away"}]"""
        fun state(seq: Int, next: String) = """{"playing":true,"positionMs":1000,"at":1,"rate":1,"seq":$seq,"host":"h","episode":{"season":1,"episode":1}$next}"""
        s.handle("""{"t":"hello","you":"h","serverMs":1,"stamps":true,"state":${state(1, "")},"presence":$who}""")
        s.offerNext(null) // nothing to take back
        s.offerNext(1 to 1) // that's this one
        assertTrue(s.drainOutgoing().isEmpty())
        s.offerNext(1 to 2)
        assertEquals(listOf("""{"t":"next","season":1,"episode":2}"""), s.drainOutgoing())
        s.attachPlayer(Fake(), com.mugiverse.community.party.CheckedSource("a", com.mugiverse.community.party.Eligibility.Supported))
        fun ready(seq: Int, ids: String) {
            s.handle("""{"t":"state","action":"next_ready","serverMs":1,"state":${state(seq, ""","next":{"season":1,"episode":2,"ready":[$ids]}""")}}""")
            scope.advanceTimeBy(1_000)
        }
        ready(2, "\"h\"")
        assertEquals(listOf("g"), s.nextWaitsFor())
        assertTrue(s.drainOutgoing().none { "\"episode\",\"season\"" in it || "\"t\":\"episode\"" in it })
        ready(3, "\"g\"") // the host isn't ready
        assertTrue(s.drainOutgoing().none { "\"t\":\"episode\"" in it })
        ready(4, "\"h\",\"g\"")
        assertEquals(1, s.drainOutgoing().count { it == """{"t":"episode","season":1,"episode":2}""" }) // once
        assertEquals(listOf("g"), s.view.value.waitingFor)
        s.stop()
    }
}

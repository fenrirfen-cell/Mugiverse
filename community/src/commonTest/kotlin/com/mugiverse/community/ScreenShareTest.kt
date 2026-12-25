package com.mugiverse.community

import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.share.ShareChoice
import com.mugiverse.community.share.ShareMessage
import com.mugiverse.community.share.ShareQuality
import com.mugiverse.community.share.ShowSound
import com.mugiverse.community.share.stereo
import com.mugiverse.community.ui.watchingText
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ScreenShareTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Test
    fun picturesFitTheChosenSizeWithEvenSides() {
        assertEquals(576 to 1280, ShareQuality.Smooth.fit(1080, 2400))
        assertEquals(1280 to 576, ShareQuality.Smooth.fit(2400, 1080))
        assertEquals(864 to 1920, ShareQuality.of(ShareChoice(), watching = 1).fit(1080, 2400))
        assertEquals(ShareQuality.Smooth, ShareQuality.of(ShareChoice(), watching = 2))
        assertEquals(384 to 854, ShareQuality.of(ShareChoice(smooth = false)).fit(1080, 2400))
        // small screens are never blown up
        assertEquals(720 to 1080, ShareQuality.Smooth.fit(721, 1080))
    }

    @Test
    fun readsServerMessages() {
        val hello = json.decodeFromString(ShareMessage.serializer(), """{"t":"welcome","ice":[{"urls":["stun:stun.example:3478"]}],"viewers":[{"conn":"c1","id":"p1"}]}""")
        assertEquals("stun:stun.example:3478", hello.ice[0].urls[0])
        assertEquals("c1", hello.viewers[0].conn)
        // a relay added later on the server needs no new app
        val relay = json.decodeFromString(ShareMessage.serializer(), """{"t":"welcome","ice":[{"urls":["turn:x"],"username":"u","credential":"p"}],"host":true}""")
        assertEquals("u", relay.ice[0].username)
        assertNotNull(json.decodeFromString(ShareMessage.serializer(), """{"t":"rtc","from":"c1","data":{"kind":"answer","sdp":"v=0"}}""").data)
        assertEquals(48, json.decodeFromString(TitleCard.serializer(), """{"kind":"screen","titles":[],"shareId":"s1","sound":true,"minutes":48}""").minutes)
    }

    /** Left = the video's own time in ms / 100 000, right = minus that. */
    private fun fill(sound: ShowSound, fromMs: Int, ms: Int, rate: Int = 48_000) {
        val pairs = rate / 1000 * ms
        sound.hear(fromMs.toDouble(), FloatArray(pairs * 2) { i -> ((fromMs + (i / 2) * 1000.0 / rate) / 100_000).toFloat() * if (i % 2 == 0) 1 else -1 }, pairs, rate)
    }

    @Test
    fun theFriendHearsWhatIsHeardHereAtThatMoment() {
        val sound = ShowSound()
        val out = FloatArray(960)
        for (at in 10_000 until 12_000 step 20) fill(sound, at, 20)
        var now = 10_500.0
        repeat(100) {
            sound.next(now, 1.0, out, 480, 48_000)
            assertTrue(abs(out[0] * 100_000 - now) < 2.0, "at $now: ${out[0] * 100_000}")
            assertEquals(-out[0], out[1])
            now += 10
        }
        // paused: silence, also while there is more to play
        sound.next(Double.NaN, 1.0, out, 480, 48_000)
        assertTrue(out.all { it == 0f })
        // skipped: right there again
        sound.clear()
        fill(sound, 50_000, 200)
        sound.next(50_050.0, 1.0, out, 480, 48_000)
        assertTrue(abs(out[0] * 100_000 - 50_050) < 2.0)
    }

    @Test
    fun otherRatesAndSpeedsAndAWobblyClockStayTogether() {
        val sound = ShowSound()
        val out = FloatArray(960)
        for (at in 0 until 4_000 step 20) fill(sound, at, 20, 44_100)
        var now = 500.0
        var last = 0f
        repeat(150) { i ->
            // the player's word on where it is jumps about by a few ms
            sound.next(now + if (i % 2 == 0) 4 else -4, 1.5, out, 480, 48_000)
            if (i > 0) assertTrue(abs(out[0] - last) * 100_000 < 1.0, "a click at $i: ${(out[0] - last) * 100_000}")
            last = out[958] + (out[958] - out[956])
            assertTrue(abs(out[0] * 100_000 - now) < 12.0)
            now += 15
        }
    }

    @Test
    fun theConnectionTextAsksForLeftAndRight() {
        val sdp = "v=0\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\na=rtpmap:8 PCMA/8000\r\n"
        val with = stereo(sdp)
        assertTrue("a=fmtp:111 minptime=10;useinbandfec=1;stereo=1;sprop-stereo=1;maxaveragebitrate=128000\r\n" in with)
        assertEquals(with, stereo(with))
        assertEquals("v=0\r\n", stereo("v=0\r\n"))
        assertTrue("a=fmtp:96 stereo=1" in stereo("a=rtpmap:96 opus/48000/2\r\n"))
    }

    @Test
    fun saysWhoIsWatching() {
        assertEquals("Nobody is watching yet", watchingText(emptyList()))
        assertEquals("A is watching", watchingText(listOf("A")))
        assertEquals("A and B are watching", watchingText(listOf("A", "B")))
    }
}

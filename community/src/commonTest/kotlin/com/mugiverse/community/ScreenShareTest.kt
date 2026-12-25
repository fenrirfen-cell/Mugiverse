package com.mugiverse.community

import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.share.ShareChoice
import com.mugiverse.community.share.ShareMessage
import com.mugiverse.community.share.ShareQuality
import com.mugiverse.community.share.SoundBuffer
import com.mugiverse.community.ui.watchingText
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test
    fun soundStartsAfterALittleIsSavedAndNeverFallsFarBehind() {
        val buffer = SoundBuffer(piece = 4, startAt = 3, most = 5)
        val into = ByteArray(4) { 9 }
        buffer.add(byteArrayOf(1, 1, 1, 1, 2, 2), 6)
        assertFalse(buffer.next(into))
        assertEquals(listOf<Byte>(0, 0, 0, 0), into.toList())
        buffer.add(byteArrayOf(2, 2, 3, 3, 3, 3), 6)
        assertTrue(buffer.next(into))
        assertEquals(listOf<Byte>(1, 1, 1, 1), into.toList())
        assertTrue(buffer.next(into))
        assertTrue(buffer.next(into))
        assertEquals(listOf<Byte>(3, 3, 3, 3), into.toList())
        assertFalse(buffer.next(into))
        // far too much at once: the oldest whole pieces go
        buffer.add(ByteArray(40) { (it / 4).toByte() }, 40)
        assertTrue(buffer.next(into))
        assertEquals(listOf<Byte>(5, 5, 5, 5), into.toList())
    }

    @Test
    fun saysWhoIsWatching() {
        assertEquals("Nobody is watching yet", watchingText(emptyList()))
        assertEquals("A is watching", watchingText(listOf("A")))
        assertEquals("A and B are watching", watchingText(listOf("A", "B")))
    }
}

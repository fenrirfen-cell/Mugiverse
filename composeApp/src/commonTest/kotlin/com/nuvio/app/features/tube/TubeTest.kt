package com.nuvio.app.features.tube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TubeTest {
    private val rails = TubeChannel("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv", "Far Rails")
    private val pan = TubeChannel("https://www.youtube.com/@SmallPan", "Small Pan")
    private fun v(id: String, c: TubeChannel, at: Long = 0) = TubeVideo(id, "Video $id", c.name, c.url, 600, at)

    @Test
    fun linksOfEveryKind() {
        val id = "dQw4w9WgXcQ"
        listOf(
            "https://www.youtube.com/watch?v=$id", "https://m.youtube.com/watch?app=m&v=$id&t=10s", "https://youtu.be/$id?si=abc",
            "https://www.youtube.com/shorts/$id", "https://www.youtube.com/live/$id", "look: https://youtu.be/$id",
        ).forEach { assertEquals(id, TubeRules.videoId(it), it) }
        assertNull(TubeRules.videoId("watch slow trains"))
        assertNull(TubeRules.videoId("hello-world"))
        assertNull(TubeRules.videoId("https://example.com/watch?v=$id"))
        assertNull(TubeRules.videoId("https://www.youtube.com/@SmallPan"))
    }

    @Test
    fun theSameChannelWrittenDifferently() {
        assertEquals(TubeRules.channelKey(rails.url), TubeRules.channelKey(rails.url + "/videos"))
        assertEquals(TubeRules.channelKey("https://m.youtube.com/@smallpan/"), pan.key)
        val d = TubeData().withChannel(rails).withChannel(rails.copy(url = rails.url + "/", image = "pic"))
        assertEquals(1, d.channels.size)
        assertEquals("pic", d.channels.single().image)
        assertTrue(d.follows(rails.url))
        assertFalse(d.follows(""))
        assertTrue(d.withoutChannel(rails.url).channels.isEmpty())
    }

    @Test
    fun timesReadLikeTheMockup() {
        assertEquals("14:08", TubeRules.clock(848))
        assertEquals("1:02:03", TubeRules.clock(3723))
        assertEquals("", TubeRules.clock(0))
        assertEquals("12 min left", TubeRules.left(614, 1350))
        val day = 86_400_000L
        val now = 400 * day
        assertEquals("today", TubeRules.ago(now - 1000, now))
        assertEquals("yesterday", TubeRules.ago(now - day, now))
        assertEquals("3 days ago", TubeRules.ago(now - 3 * day, now))
        assertEquals("1 week ago", TubeRules.ago(now - 8 * day, now))
        assertEquals("11 months ago", TubeRules.ago(now - 364 * day, now))
        assertEquals("1 year ago", TubeRules.ago(now - 366 * day, now))
        assertEquals("", TubeRules.ago(0, now))
    }

    @Test
    fun resumeOffersOnlyWhatYouReallyStarted() {
        val a = v("aaaaaaaaaaa", rails)
        val b = v("bbbbbbbbbbb", pan)
        val d = TubeData().at(a, 300, 600).at(b, 4, 600)
        assertEquals(a.id, d.carryOn?.video?.id)
        assertEquals(300, d.positionOf(a.id))
        // as good as over: starts from the beginning next time
        val over = d.at(a, 590, 600)
        assertNull(over.carryOn)
        assertEquals(0, over.positionOf(a.id))
        assertEquals(2, over.watched.size)
    }

    @Test
    fun newVideosAndUpNext() {
        val feed = TubeFeedData(
            mapOf(
                rails.key to TubeChannelPage(rails, listOf(v("r1111111111", rails, 50), v("r2222222222", rails, 10))),
                pan.key to TubeChannelPage(pan, listOf(v("p1111111111", pan, 30))),
            ),
        )
        assertEquals(listOf("r1111111111", "p1111111111", "r2222222222"), feed.videos(listOf(rails, pan), null).map { it.id })
        assertEquals(listOf("p1111111111"), feed.videos(listOf(rails, pan), pan.key).map { it.id })
        // a channel you no longer follow is gone at once
        assertEquals(listOf("p1111111111"), feed.videos(listOf(pan), null).map { it.id })
        val next = feed.upNext(v("r1111111111", rails), listOf(rails, pan), emptyList())
        assertEquals(listOf("r2222222222", "p1111111111"), next.map { it.id })
    }

    @Test
    fun myListTogglesAndTubeNeedsAndroid() {
        val a = v("aaaaaaaaaaa", rails)
        assertTrue(TubeData().toggled(a).isSaved(a.id))
        assertFalse(TubeData().toggled(a).toggled(a).isSaved(a.id))
        assertFalse(TubeBridge.available)
    }
}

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
        val v1 = v("r1111111111", rails)
        val near = listOf(v("n1111111111", pan), v1)
        assertEquals(listOf("n1111111111", "p1111111111", "r2222222222"), feed.upNext(v1, listOf(rails, pan), near).map { it.id })
        // "Play all": the rest of the playlist comes first
        val queue = listOf(v("q1111111111", pan), v1, v("q2222222222", pan))
        assertEquals("q2222222222", feed.upNext(v1, listOf(rails, pan), near, queue).first().id)
    }

    @Test
    fun myListTogglesAndTubeNeedsAndroid() {
        val a = v("aaaaaaaaaaa", rails)
        assertTrue(TubeData().toggled(a).isSaved(a.id))
        assertFalse(TubeData().toggled(a).toggled(a).isSaved(a.id))
        assertFalse(TubeBridge.available)
    }

    @Test
    fun youTubesPageAroundAVideo() {
        val answer = """{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[
          {"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"Slow "},{"text":"train"}]},"viewCount":{"videoViewCountRenderer":{"viewCount":{"simpleText":"846,112 views"},"shortViewCount":{"simpleText":"846K views"}}},"relativeDateText":{"simpleText":"3 days ago"},
            "videoActions":{"likeButtonViewModel":{"x":{"buttonViewModel":{"iconName":"LIKE","title":"31K"}}}}}},
          {"videoSecondaryInfoRenderer":{"owner":{"videoOwnerRenderer":{"thumbnail":{"thumbnails":[{"url":"small"},{"url":"large"}]},"title":{"runs":[{"text":"Far Rails","navigationEndpoint":{"browseEndpoint":{"browseId":"UCabcdefghijklmnopqrstuv"}}}]},"subscriberCountText":{"simpleText":"1.2M subscribers"}}},"attributedDescription":{"content":"Three days."}}}]}},
          "secondaryResults":{"secondaryResults":{"results":[
            {"lockupViewModel":{"contentId":"nuv1oOgzLKQ","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBadgeViewModel":{"text":"1:05:15"}}]}},
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Night train"},"image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":[{"url":"face"}]}}},"tap":{"browseEndpoint":{"browseId":"UCzyxwvutsrqponmlkjihgfe"}}}},
                "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Small Pan"}}]},{"metadataParts":[{"text":{"content":"7.8M views"}},{"text":{"content":"2 weeks ago"}}]}]}}}}}},
            {"lockupViewModel":{"contentId":"RDnuv1oOgzLKQ","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST"}}]}}}},
          "engagementPanels":[{"engagementPanelSectionListRenderer":{"targetId":"engagement-panel-macro-markers-description-chapters","content":{"macroMarkersListRenderer":{"contents":[
            {"macroMarkersListItemRenderer":{"title":{"simpleText":"The sea"},"onTap":{"watchEndpoint":{"startTimeSeconds":600}}}},
            {"macroMarkersListItemRenderer":{"title":{"simpleText":"Leaving"},"onTap":{"watchEndpoint":{"startTimeSeconds":0}}}}]}}}}]}"""
        val now = 100 * 86_400_000L
        val d = TubeNext.read(answer, now)
        assertEquals(listOf("Slow train", "846K views", "3 days ago", "31K", "Three days.", "1.2M"), listOf(d.title, d.views, d.date, d.likes, d.description, d.followers))
        assertEquals("Far Rails", d.channel?.name)
        assertEquals("large", d.channel?.image)
        assertEquals(listOf(0L, 600L), d.chapters.map { it.at })
        val r = d.related.single()
        assertEquals(listOf("nuv1oOgzLKQ", "Night train", "Small Pan", "7.8M views", "face"), listOf(r.id, r.title, r.channel, r.views, r.face))
        assertEquals(3915, r.seconds)
        assertEquals(now - 14 * 86_400_000L, r.at)
        // a page YouTube changed completely: empty, no crash
        assertEquals(TubeDetails(), TubeNext.read("{}", now))
    }

    @Test
    fun onlySponsorsOfThisVideoAreSkipped() {
        val answer = """[{"videoID":"dQw4w9WgXcQ","segments":[{"category":"sponsor","actionType":"skip","segment":[60.5,90]},{"category":"sponsor","actionType":"mute","segment":[1,20]},{"category":"sponsor","actionType":"skip","segment":[5,5.5]}]},
            {"videoID":"aaaaaaaaaaa","segments":[{"category":"sponsor","actionType":"skip","segment":[0,30]}]}]"""
        assertEquals(listOf(TubeSkip(60.5, 90.0)), TubeNext.sponsors(answer, "dQw4w9WgXcQ"))
        assertEquals(524405, TubeNext.dislikes("""{"likes":1,"dislikes":524405}"""))
        assertNull(TubeNext.dislikes("{}"))
    }

    @Test
    fun shortNumbersAndAMixedPage() {
        assertEquals(listOf("950", "1.2K", "31K", "2M", "2.1M"), listOf(950L, 1_240L, 31_900L, 2_000_000L, 2_190_000L).map(TubeRules::short))
        val a = listOf(v("a1111111111", rails), v("a2222222222", rails))
        val b = listOf(v("b1111111111", pan), v("a1111111111", rails), v("b2222222222", pan))
        assertEquals(listOf("a1111111111", "b1111111111", "a2222222222"), TubeRules.mix(listOf(a, b), setOf("b2222222222")).map { it.id })
    }

    @Test
    fun aKeptPlaylist() {
        val p = TubePlaylist("https://www.youtube.com/playlist?list=PL1", "Slow trains")
        assertTrue(TubeData().kept(p).keeps(p.url))
        assertFalse(TubeData().kept(p).kept(p).keeps(p.url))
    }

    @Test
    fun youTubesWebsiteAsBackup() {
        assertEquals("https://m.youtube.com/results?search_query=slow%20trains%20%26%20caf%C3%A9", TubeRules.searchPage(" slow trains & caf\u00e9 "))
        assertTrue(TubeRules.onSite("https://www.youtube.com/channel/UC1"))
        assertTrue(TubeRules.onSite("https://m.youtube.com"))
        assertTrue(TubeRules.onSite("https://youtu.be/dQw4w9WgXcQ"))
        for (other in listOf("https://notyoutube.com/", "https://youtube.com.evil.org/", "http://youtube.com/", "intent://m.youtube.com/", "https://evil.org/?youtube.com"))
            assertFalse(TubeRules.onSite(other), other)
    }

    @Test
    fun historyKeepsWhatLeavesTheResumeCard() {
        val a = v("aaaaaaaaaaa", rails)
        val d = TubeData().at(a, 120, 600, 1_000)
        assertEquals(0.2f, d.watched.single().part)
        assertNull(d.withoutResume(a.id).carryOn)
        assertEquals(1, d.withoutResume(a.id).watched.size)
        // watching on brings the card back
        assertEquals(a.id, d.withoutResume(a.id).at(a, 200, 600, 2_000).carryOn?.video?.id)
        assertEquals(1f, d.at(a, 599, 600).watched.single().part)
        assertTrue(TubeData().listen)
        assertEquals(listOf("Today", "Yesterday", "Last days", "Earlier"), listOf(20L, 19L, 15L, 3L).map { TubeRules.heading(it, 20) })
    }

    @Test
    fun becauseYouWatched() {
        val seen = listOf(v("aaaaaaaaaaa", rails), v("bbbbbbbbbbb", pan), v("ccccccccccc", pan))
        val near = listOf((1..14).map { v("near-one-" + it.toString().padStart(2, '0'), rails) }, (1..3).map { v("near-two--$it", pan) }, (8..16).map { v("near-one-" + it.toString().padStart(2, '0'), rails) } + seen[0])
        val rows = TubeForYou.rows(seen, near, seen.map { it.id }.toSet())
        // the second had too little to show
        assertEquals(listOf("aaaaaaaaaaa", "ccccccccccc"), rows.map { it.video.id })
        val all = rows.flatMap { r -> r.videos.map { it.id } }
        assertEquals(all.size, all.toSet().size)
        assertFalse("aaaaaaaaaaa" in all)
    }

    @Test
    fun yourListAndSigningIn() {
        assertEquals("https://www.youtube.com/watch_videos?video_ids=dQw4w9WgXcQ,yPYZpwSpKmA&title=Watched%20in%20Tube", TubeRules.listPage(listOf("dQw4w9WgXcQ", "no", "yPYZpwSpKmA", "dQw4w9WgXcQ"), "Watched in Tube"))
        assertTrue(TubeRules.onSite(TubeRules.listPage(listOf("dQw4w9WgXcQ"), "x")))
        assertTrue(TubeRules.onSignIn(TubeRules.SIGN_IN))
        assertTrue(TubeRules.onSignIn("https://accounts.google.co.uk/accounts/SetSID"))
        for (other in listOf("https://accounts.google.com.evil.org/", "https://accounts-google.com/", "http://accounts.google.com/", "https://drive.google.com/", "https://accounts.google.com@evil.org/", "https://evil.org/accounts.google.com"))
            assertFalse(TubeRules.onSignIn(other), other)
    }
}

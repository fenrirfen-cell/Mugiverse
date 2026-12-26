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
        assertEquals("1 minute ago", TubeRules.ago(now - 1000, now))
        assertEquals("3 hours ago", TubeRules.ago(now - day / 8, now))
        assertTrue(TubeRules.isNew(now - day / 8, now) && !TubeRules.isNew(now - day, now) && !TubeRules.isNew(0, now))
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

    @Test
    fun datesTheShortWay() {
        val day = 86_400_000L
        val now = 20_000 * day
        fun back(text: String) = now - TubeRules.whenWas(text, now)
        assertEquals(listOf(3 * day, 14 * day, 30 * day + day / 2, 17 * 365 * day, 11 * day / 24, 20 * 60_000L, 5_000L), listOf("3d ago", "2w ago", "1mo ago", "17y ago", "Streamed 11h ago", "20m ago", "5s ago").map(::back))
        assertEquals(3 * day, back("Streamed 3 days ago"))
        assertEquals(0, TubeRules.whenWas("Premieres soon", now))
        // Dec 24, 2026 is day 20811, a Thursday
        assertEquals(listOf("Today", "Yesterday", "Tuesday", "Friday", "Dec 17", "Dec 31, 2025", "Feb 29, 2024"), listOf(20811L, 20810L, 20809L, 20805L, 20804L, 20453L, 19782L).map { TubeRules.dayName(it, 20811) })
    }

    @Test
    fun yourOwnYouTubePages() {
        val answer = """{"signedIn":true,"more":"next","rows":[{"h":"Today"},
          {"l":{"contentId":"nuv1oOgzLKQ","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailOverlayProgressBarViewModel":{"startPercent":40}},{"thumbnailBadgeViewModel":{"text":"10:00"}}]}},
            "metadata":{"lockupMetadataViewModel":{"title":{"content":"Night train"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Small Pan"}},{"text":{"content":"432K views"}}]}]}}}}}},
          {"l":{"contentId":"RDnuv1oOgzLKQ","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST"}},{"h":"Yesterday"},
          {"v":{"videoId":"dQw4w9WgXcQ","headline":{"runs":[{"text":"Slow train"}]},"shortBylineText":{"runs":[{"text":"Far Rails","navigationEndpoint":{"browseEndpoint":{"browseId":"UCabcdefghijklmnopqrstuv"}}}]},
            "lengthText":{"runs":[{"text":"3:20"}]},"viewCountText":{"runs":[{"text":"1,234,567 views"}]},"publishedTimeText":{"runs":[{"text":"3d ago"}]},"thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":100}}]}}]}"""
        val now = 100 * 86_400_000L
        val p = TubeNext.mine(answer, now)
        assertEquals(listOf("Today", "Yesterday"), p.rows.map { it.day })
        assertEquals("next", p.more)
        assertTrue(p.signedIn)
        val (a, b) = p.rows.map { it.video }
        assertEquals(listOf("Small Pan", "432K views", "Far Rails", "1.2M views", rails.url), listOf(a.channel, a.views, b.channel, b.views, b.channelUrl))
        assertEquals(listOf(600L, 200L, now - 3 * 86_400_000L), listOf(a.seconds, b.seconds, b.at))
        assertEquals(listOf(0.4f, 1f), p.rows.map { it.part })
        assertEquals(TubeMinePage(emptyList()), TubeNext.mine("{}", now))
        // what only MugiTube knows goes on top of its day, and older days wait until you get there
        val here = listOf(TubeWatched(v("aaaaaaaaaaa", pan), 60, 600, now), TubeWatched(a, 60, 600, now), TubeWatched(v("bbbbbbbbbbb", pan), 60, 600, now - 30 * 86_400_000L))
        val state = TubeMine.State(p.rows, p.more, asked = true)
        assertEquals(listOf("Today" to listOf("aaaaaaaaaaa", a.id), "Yesterday" to listOf(b.id)), TubeMine.days(state, here, 100) { it / 86_400_000L }.map { (d, r) -> d to r.map { it.video.id } })
        assertEquals(3, TubeMine.days(state.copy(more = null), here, 100) { it / 86_400_000L }.size)
        assertEquals(2, TubeMine.days(TubeMine.State(), here, 100) { it / 86_400_000L }.size)
    }

    @Test
    fun channelsYouFollowOnYouTube() {
        val a = "UCaaaaaaaaaaaaaaaaaaaaaa"
        val b = "UCbbbbbbbbbbbbbbbbbbbbbb"
        val d = "UCdddddddddddddddddddddd"
        val page = TubeNext.mine("""{"signedIn":true,"rows":[
          {"c":{"channelId":"$a","title":{"runs":[{"text":"Small Pan"}]},"thumbnails":[{"url":"//yt3.ggpht.com/a=s88"}]}},
          {"c":{"title":{"simpleText":"Far Rails"},"thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/b"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$b"}}}},
          {"l":{"contentId":"$d","contentType":"LOCKUP_CONTENT_TYPE_CHANNEL","metadata":{"lockupMetadataViewModel":{"title":{"content":"Dog Days"}}}}},
          {"c":{"channelId":"$a","title":{"simpleText":"Small Pan"}}},{"c":{"title":{"simpleText":"no code"}}}]}""", 0)
        assertEquals(listOf("Small Pan" to "https://yt3.ggpht.com/a=s88", "Far Rails" to "https://yt3.ggpht.com/b", "Dog Days" to null), page.channels.map { it.name to it.image })
        assertEquals(listOf(a, b, d), page.channels.map { it.key })
        assertTrue(page.rows.isEmpty())
        // the ones you follow here first, each once
        val here = listOf(TubeChannel("https://www.youtube.com/channel/$b", "Far Rails"), TubeChannel("https://www.youtube.com/@only", "Only here"))
        fun video(id: String, at: Long, by: String) = TubeVideo(id, id, "x", "https://www.youtube.com/channel/$by", at = at)
        val s = TubeSubs.State(page.channels, whole = true, videos = listOf(video("new", 90, a), video("suggested", 80, "UCzzzzzzzzzzzzzzzzzzzzzz"), video("undated", 0, d), video("old", 20, a)))
        val all = TubeSubs.all(here, s)
        assertEquals(listOf("Far Rails", "Only here", "Small Pan", "Dog Days"), all.map { it.name })
        assertEquals(listOf("new", "undated", "mine", "old"), TubeSubs.videos(listOf(video("mine", 50, b), video("old", 20, a)), s, all).map { it.id })
        // without the list, the makers of the videos stand in for it and nothing is left out
        val bare = s.copy(channels = emptyList(), whole = false)
        assertEquals(3, TubeSubs.all(emptyList(), bare).size)
        assertEquals(4, TubeSubs.videos(emptyList(), bare, emptyList()).size)
        assertTrue(s.follows("https://m.youtube.com/channel/$d") && !s.follows("https://www.youtube.com/@only"))
    }

    @Test
    fun homeKeepsToWhatYouLike() {
        fun video(id: String, title: String, channel: String) = TubeVideo(id, title, channel, "https://www.youtube.com/@" + channel.replace(" ", ""))
        val data = TubeData()
            .at(video("w1", "TOXIC AF Reddit Updates", "Charlotte Dobre"), 900, 1500, 1).at(video("w2", "Slow cooking gone wrong", "Pan World"), 3, 900, 2)
            .at(video("w3", "Gianmarco Soresi | Hot Ones Game Night", "First We Feast"), 700, 2100, 3)
        val near = listOf(
            video("m1", "Adele - Easy On Me (Official Video)", "AdeleVEVO"), video("m2", "Golden Christmas Oldies 50s 60s 70s Frank Sinatra", "Midnight Horizon"), video("m3", "Top 50 Christmas Songs of All Time", "Christmas Forever"),
            video("g1", "BEST OF GIANMARCO SORESI CROWD WORK 2026", "Gianmarco Soresi"), video("g2", "The Basement Yard | Hot Ones Game Night", "First We Feast"), video("g3", "The Absolute Scum Of Reddit", "Kallmekris2"), video("x1", "Fixing an old tractor", "Farm Life"), video("x2", "More slow cooking", "Pan World"),
        )
        val taste = TubeTaste.of(data)
        assertEquals(setOf("g1", "g2", "g3"), taste.best(near).map { it.id }.toSet())
        // left after 3 seconds: not something to ask YouTube about
        assertEquals(listOf("w3", "w1"), TubeForYou.seeds(data))
        assertFalse(taste.music)
        // once you play music here, music that goes with it may come
        val song = TubeTaste.of(data.at(video("w4", "Adele - Hello (Official Video)", "AdeleVEVO"), 200, 300, 4))
        assertTrue(song.fits(near[0]) && !song.fits(near[1]))
        assertEquals("hot ones", taste.searches(data.lookedFor(" hot ones ")).first())
        assertTrue(TubeTaste.of(TubeData()).empty)
    }

    @Test
    fun theListBehindTheBell() {
        val now = 1_000_000_000_000L
        val hour = 3_600_000L
        fun row(id: String, text: String, ago: String, extra: String = "") = """{"n":{"notificationId":"9","shortMessage":{"simpleText":${kotlinx.serialization.json.JsonPrimitive(text)}},"sentTimeText":{"simpleText":"$ago"},"navigationEndpoint":{"watchEndpoint":{"videoId":"$id"$extra}}}}"""
        val rows = listOf(
            row("aaaaaaaaaaa", "Far Rails uploaded: The night train through the snow", "2 hours ago"),
            row("bbbbbbbbbbb", "\uD83D\uDD34 Wild Camp is live: Sleeping under the stars", "5 minutes ago"),
            row("ccccccccccc", "Recommended: Ten cats", "1 hour ago"),
            row("ddddddddddd", "Ann replied: nice", "1 hour ago", ""","linkedCommentId":"x""""),
            row("eeeeeeeeeee", "Small Pan: One pan, three dinners", "3 days ago"),
            """{"n":{"shortMessage":{"simpleText":"Far Rails posted: hello"},"navigationEndpoint":{"browseEndpoint":{"browseId":"x"}}}}""",
        )
        val list = TubeNext.alerts("""{"signedIn":"true","alerts":[${rows.joinToString(",") { it.removePrefix("{\"n\":").removeSuffix("}") }}]}""", now)
        assertTrue(list.signedIn)
        assertEquals(listOf("The night train through the snow", "Sleeping under the stars", "One pan, three dinners"), list.items.map { it.video.title })
        assertEquals(listOf("Far Rails uploaded a video", "Wild Camp is live now", "Small Pan uploaded a video"), list.items.map(TubeAlerts::line))
        assertEquals(now - 2 * hour, list.items[0].at)
        // switched on: nothing old; later: only what is new, once, and not from days ago
        assertTrue(TubeAlerts.fresh(list.items, TubeAlerts.Kept(), now).isEmpty())
        val kept = TubeAlerts.Kept(started = true).with(listOf("aaaaaaaaaaa"))
        assertEquals(listOf("bbbbbbbbbbb"), TubeAlerts.fresh(list.items, kept, now).map { it.video.id })
        // which one a notification of the YouTube app is about
        assertEquals("aaaaaaaaaaa", TubeAlerts.about(list.items, listOf("Far Rails", "The night train through the snow"))?.video?.id)
        assertEquals("bbbbbbbbbbb", TubeAlerts.about(list.items, listOf("Wild Camp is live: Sleeping under the st\u2026"))?.video?.id)
        assertEquals("eeeeeeeeeee", TubeAlerts.about(list.items, listOf("Small Pan", "One pan, three din\u2026"))?.video?.id)
        assertEquals(null, TubeAlerts.about(list.items, listOf("Far Rails", "Something else")))
        assertFalse(TubeNext.alerts("""{"signedIn":"false","alerts":[]}""", now).signedIn)
    }

    @Test
    fun membersOnlyVideosAreKnownBeforeYouTap() {
        fun row(id: String, badge: String) = """{"l":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"Audit | Post Show"},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Small Pan"}}]}$badge]}}}}}}"""
        fun old(id: String, style: String) = """{"v":{"videoId":"$id","title":{"simpleText":"Slow train"},"badges":[{"metadataBadgeRenderer":{"style":"$style","label":"x"}}]}}"""
        val answer = """{"rows":[${row("aaaaaaaaaaa", """,{"badges":[{"badgeViewModel":{"badgeStyle":"BADGE_MEMBERS_ONLY","badgeText":"Members only"}}]}""")},${row("bbbbbbbbbbb", "")},
            ${old("ccccccccccc", "BADGE_STYLE_TYPE_MEMBERS_ONLY")},${old("ddddddddddd", "BADGE_STYLE_TYPE_SIMPLE")}]}"""
        val all = TubeNext.mine(answer, 0).rows.map { it.video }
        assertEquals(listOf(true, false, true, false), all.map { it.members })
        assertEquals(listOf("Small Pan", "Small Pan"), all.take(2).map { it.channel })
        assertEquals(4, all.unlocked(false).size)
        assertEquals(listOf("bbbbbbbbbbb", "ddddddddddd"), all.unlocked(true).map { it.id })
        // autoplay steps over them, unless you're watching one
        assertEquals("ddddddddddd", TubeRules.after(all[1], all)?.id)
        assertEquals("ccccccccccc", TubeRules.after(all[0].copy(id = "bbbbbbbbbbb"), all)?.id)
        assertEquals("bbbbbbbbbbb", TubeRules.after(null, all)?.id)
        assertNull(TubeRules.after(all[3], all))
    }

    @Test
    fun aVideosOwnPageSaysWhoMayPlayIt() {
        fun page(badges: String) = TubeNext.read("""{"contents":{"twoColumnWatchNextResults":{"results":{"results":{"contents":[{"videoPrimaryInfoRenderer":{"title":{"simpleText":"Slow train"}$badges}}]}}}}}""", 0).members
        assertEquals(true, page(""","badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_MEMBERS_ONLY","label":"Members only"}}]"""))
        assertEquals(true, page(""","badges":[{"metadataBadgeRenderer":{"style":"SOMETHING_NEW","label":"Members first"}}]"""))
        assertEquals(false, page(""))
        assertNull(TubeNext.read("{}", 0).members)
    }

    @Test
    fun keptVideosFollowTheirPageAndNotificationsSayIt() {
        val a = v("aaaaaaaaaaa", rails)
        val d = TubeData().toggled(a).at(a, 120, 600)
        assertTrue(d.withMembers(a.id, false) === d)
        val locked = d.withMembers(a.id, true)
        assertTrue(locked.saved.single().members && locked.watched.single().video.members)
        assertFalse(locked.withMembers(a.id, false).saved.single().members)
        assertEquals("Far Rails uploaded a video", TubeAlerts.line(TubeAlert(a)))
        assertEquals("\u2605 Members only \u00b7 Far Rails uploaded a video", TubeAlerts.line(TubeAlert(a.copy(members = true))))
    }

    @Test
    fun pullingAVideoDown() {
        assertTrue(TubeRules.pulledAway(140f, 0f))
        assertTrue(TubeRules.pulledAway(40f, 1_500f))
        // a small slip, a slow short pull, and one that changed its mind
        assertFalse(TubeRules.pulledAway(10f, 2_000f))
        assertFalse(TubeRules.pulledAway(60f, 200f))
        assertFalse(TubeRules.pulledAway(200f, -800f))
    }
}

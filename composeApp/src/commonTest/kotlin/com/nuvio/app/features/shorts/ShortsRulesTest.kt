package com.nuvio.app.features.shorts

import com.nuvio.app.features.shorts.ShortsRules.LinkCheck
import com.nuvio.app.features.shorts.ShortsRules.Move
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortsRulesTest {
    @Test
    fun pastedLinksBecomeSecureOnes() {
        assertEquals("https://dramas.example.com/home", assertIs<LinkCheck.Ok>(ShortsRules.checkLink(" dramas.example.com/home ")).url)
        assertEquals("https://dramas.example.com", assertIs<LinkCheck.Ok>(ShortsRules.checkLink("http://dramas.example.com")).url)
        assertEquals("Example", assertIs<LinkCheck.Ok>(ShortsRules.checkLink("https://m.example.co.kr/x")).name)
        assertIs<LinkCheck.Ok>(ShortsRules.checkLink("https://www.youtube.com/@someone"))
    }

    @Test
    fun trickLinksAreRefused() {
        listOf(
            "", "not a link", "ftp://example.com", "market://details?id=x", "intent://x#Intent;end", "javascript:alert(1)", "file:///sdcard/x",
            "https://youtube.com@evil.example", "https://192.168.1.1", "localhost", "https://router.lan", "https://xn--yutube-wqf.com",
            "https://y0utube.com", "https://netflix-login.com", "https://exämple.com", "https://[::1]/",
        ).forEach { assertIs<LinkCheck.Stop>(ShortsRules.checkLink(it), it) }
    }

    @Test
    fun appJumpsNeverHappenByThemselves() {
        val here = "https://dramas.example.com/watch/1"
        listOf("intent://x#Intent;scheme=app;end", "market://details?id=x", "https://play.google.com/store/apps/details?id=x", "someapp://open", "https://promo.onelink.me/abc")
            .forEach { assertEquals(Move.LEAVES_APP, ShortsRules.move(here, it, arriving = false), it) }
    }

    @Test
    fun theSiteItselfAndTappedLinksWork() {
        val here = "https://dramas.example.com/watch/1"
        assertEquals(Move.STAY, ShortsRules.move(here, "https://www.example.com/watch/2", arriving = false))
        assertEquals(Move.OTHER_SITE, ShortsRules.move(here, "https://ads.other.com", arriving = false))
        assertEquals(Move.STAY, ShortsRules.move(here, "https://newname.other.com", arriving = true))
        assertEquals(Move.OTHER_SITE, ShortsRules.move(here, "https://x.profitableratecpm.com", arriving = true))
        assertEquals(Move.STAY, ShortsRules.move(null, "https://example.com", arriving = false))
        assertEquals(Move.STAY, ShortsRules.move(here, "about:blank", arriving = false))
    }

    @Test
    fun onlyTappedWindowsToTheSameSiteAreFollowed() {
        val here = "https://example.com/a"
        assertTrue(ShortsRules.followsNewWindow(here, "https://www.example.com/b", tapped = true))
        assertFalse(ShortsRules.followsNewWindow(here, "https://www.example.com/b", tapped = false))
        assertFalse(ShortsRules.followsNewWindow(here, "https://ads.other.com", tapped = true))
        assertFalse(ShortsRules.followsNewWindow(here, "market://details?id=x", tapped = true))
    }

    @Test
    fun titlesAndEpisodes() {
        assertEquals("The Second Vow", ShortsRules.cleanTitle("The Second Vow Episode 14 - ReelHaven", "ReelHaven"))
        assertEquals("The Second Vow", ShortsRules.cleanTitle("ReelHaven | The Second Vow | EP 3", "ReelHaven"))
        assertEquals("ReelHaven", ShortsRules.cleanTitle("", "ReelHaven"))
        assertEquals("Episode 14", ShortsRules.episodeOf("The Second Vow Episode 14 - ReelHaven"))
        assertEquals("Episode 3", ShortsRules.episodeOf("Vow EP.03"))
        assertNull(ShortsRules.episodeOf("The Second Vow"))
    }

    @Test
    fun frontAndSearchPagesAreNotDramas() {
        assertFalse(ShortsRules.isDramaPage("https://example.com/"))
        assertFalse(ShortsRules.isDramaPage("https://example.com/en"))
        assertFalse(ShortsRules.isDramaPage("https://example.com/search?q=x"))
        assertTrue(ShortsRules.isDramaPage("https://example.com/watch/second-vow/14"))
        assertTrue(ShortsRules.isDramaPage("https://example.com/?v=abc"))
    }

    @Test
    fun popUpAdCompaniesAreStoppedEvenWhenTapped() {
        val here = "https://example.com/watch/1"
        assertTrue(ShortsGuard.isPopupAdHost("pl123.profitableratecpm.com"))
        assertTrue(ShortsGuard.isPopupAdHost("www.highcpmgate.com"))
        assertTrue(ShortsGuard.isPopupAdHost("a.magsrv.com"))
        assertFalse(ShortsGuard.isPopupAdHost("example.com"))
        assertFalse(ShortsGuard.isPopupAdHost("imasdk.googleapis.com")) // the site's own video ads
        assertFalse(ShortsGuard.isPopupAdHost(null))
        assertEquals(Move.OTHER_SITE, ShortsRules.move(here, "https://x.profitableratecpm.com/go", arriving = false))
        assertTrue("say('abc1')" in ShortsGuard.script("a'b)c1"))
    }

    @Test
    fun theBigListCoversWhatIsUnderAnAddress() {
        val list = DomainList.of(sequenceOf("# Title: x", "", "bad-ads.example", "s.half.example", "not a domain", "<html>.x"))
        assertEquals(2, list.size)
        assertTrue(list.covers("bad-ads.example"))
        assertTrue(list.covers("A.B.bad-ads.example"))
        assertTrue(list.covers("s.half.example"))
        assertFalse(list.covers("half.example"))
        assertFalse(list.covers("notbad-ads.example"))
        assertFalse(list.covers("example"))
        val many = DomainList.of((0 until 9_000).asSequence().map { "ads$it.example" })
        assertEquals(9_000, many.size)
        assertTrue(many.covers("x.ads8999.example"))
        assertFalse(many.covers("ads9000.example"))
        try {
            ShortsGuard.list = list
            assertTrue(ShortsGuard.isPopupAdHost("cdn.bad-ads.example"))
            assertFalse(ShortsGuard.isPopupAdHost("example.com"))
        } finally {
            ShortsGuard.list = null
        }
    }

    @Test
    fun blockAllAdsCanBeSwitchedBackAndAllowedPerSite() {
        assertTrue(ShortsGuard.isAdHost("securepubads.g.doubleclick.net"))
        assertTrue(ShortsGuard.isAdHost("imasdk.googleapis.com"))
        assertFalse(ShortsGuard.isAdHost("fonts.googleapis.com"))
        assertFalse(ShortsGuard.isAdHost("example.com"))
        val data = ShortsData()
        assertTrue(data.blocksAdsOn("www.example.com"))
        val allowed = data.withAdsOn("www.example.com", ok = true)
        assertFalse(allowed.blocksAdsOn("m.example.com"))
        assertTrue(allowed.blocksAdsOn("other.com"))
        assertTrue(allowed.withAdsOn("example.com", ok = false).blocksAdsOn("example.com"))
        assertFalse(data.copy(blockAds = false).blocksAdsOn("other.com"))
        // the switch off: pop-ups and scams are still stopped
        assertTrue(ShortsGuard.isPopupAdHost("www.highcpmgate.com"))
    }

    @Test
    fun hidingRulesBecomePlainCss() {
        val r = HidingRules.of(sequenceOf(
            "[Adblock Plus 2.0]", "! Title: EasyList", "##.ad-banner", "###AD_300", "##div[id^=\"ad-\"]", "good.com#@#.ad-banner",
            "~plain.com##.sponsor", "drama.com,other.com##.sidebar", "##.x:has-text(ad)", "##+js(aopr, x)", "##^script", "||ads.com^", "##.y{color:red}",
            "@@||calm.com^\$elemhide", "@@||own.com^\$generichide", "@@||part.com/path\$elemhide",
        ))
        assertEquals(6, r.size) // 4 for every site, 1 rule for two sites
        val css = r.cssFor("www.anything.net")
        assertTrue(".ad-banner" in css && "#AD_300" in css && "div[id^=\"ad-\"]{display:none!important}" in css)
        assertFalse("sidebar" in css || "has-text" in css || "color" in css || "+js" in css)
        assertFalse(".ad-banner" in r.cssFor("m.good.com"))
        assertFalse(".sponsor" in r.cssFor("plain.com"))
        assertTrue(".sidebar" in r.cssFor("www.drama.com"))
        assertEquals("", r.cssFor("calm.com"))
        assertEquals("", r.cssFor("own.com"))
        assertTrue(".ad-banner" in r.cssFor("part.com"))
    }

    @Test
    fun blockedAdsGetAStandIn() {
        fun mime(url: String, accept: String? = null) = ShortsStandIns.answerFor(url, accept).mime
        assertTrue("ALL_ADS_COMPLETED" in ShortsStandIns.answerFor("https://imasdk.googleapis.com/js/sdkloader/ima3.js", "*/*").text)
        assertTrue("googletag" in ShortsStandIns.answerFor("https://securepubads.g.doubleclick.net/tag/js/gpt.js", null).text)
        assertTrue("<VAST" in ShortsStandIns.answerFor("https://pubads.g.doubleclick.net/gampad/ads?iu=/1/x&output=xml_vast4", null).text)
        assertEquals("text/html", mime("https://ads.example/frame", "text/html,application/xhtml+xml"))
        assertEquals("image/svg+xml", mime("https://ads.example/p.gif?x=1", "image/avif,*/*"))
        assertEquals("application/javascript", mime("https://ads.example/vast-client.js"))
        assertTrue("say('abc1|'" in ShortsStandIns.popups("a'b)c1"))
    }

    private fun drama(ep: Int, image: String? = null) = ShortDrama("https://example.com/w/$ep", "The Second Vow", "ReelHaven", "Episode $ep", image)

    @Test
    fun carryOnAndSavedFollowTheNewestEpisode() {
        val data = ShortsData().toggled(drama(1, "https://example.com/p.jpg")).opened(drama(2))
        assertEquals("Episode 2", data.last?.episode)
        assertEquals("https://example.com/p.jpg", data.last?.image)
        assertEquals(listOf("Episode 2"), data.saved.map { it.episode })
        assertTrue(data.isSaved(drama(9)))
        assertTrue(data.toggled(drama(9)).saved.isEmpty())
    }

    @Test
    fun historyGoesByDay() {
        fun d(title: String, at: Long) = ShortDrama("https://example.com/$title", title, "Site", at = at)
        val data = ShortsData(last = d("C", 25), recent = listOf(d("B", 21), d("A", 12), d("Old", 0)))
        val days = data.history({ it / 10 }) { "day $it" }
        assertEquals(listOf("day 2" to listOf("C", "B"), "day 1" to listOf("A"), "Earlier" to listOf("Old")), days.map { (n, l) -> n to l.map { it.title } })
        assertEquals(2, data.copy(last = d("B", 21)).history({ it / 10 }) { "day $it" }.sumOf { it.second.size } - 1)
    }

    @Test
    fun aSiteIsListedOnce() {
        val data = ShortsData().withSite(ShortSite("https://example.com", "One")).withSite(ShortSite("https://m.example.com/home", "Two"))
        assertEquals(listOf("Two"), data.sites.map { it.name })
    }

    @Test
    fun pinsKeepTheirOrderAndStayInYourSites() {
        val a = ShortSite("https://one.example", "One")
        val b = ShortSite("https://two.test", "Two")
        val data = ShortsData().withSite(a).withSite(b).withPin(b, 5).withPin(a, 9)
        assertEquals(listOf("Two", "One"), data.pins().map { it.name })
        assertEquals(listOf("One", "Two"), data.sites.map { it.name })
        assertEquals(listOf("One"), data.withPin(b, 0).pins().map { it.name })
        // adding the same site again keeps the pin; removing it takes the button away too
        assertTrue(data.withSite(ShortSite("https://one.example/home", "One again")).pins().any { it.name == "One again" })
        assertEquals(listOf("Two"), data.withoutSite(a).pins().map { it.name })
    }

    @Test
    fun yourOrderKeepsPinnedSitesInFront() {
        val a = ShortSite("https://one.example", "One")
        val b = ShortSite("https://two.test", "Two")
        val c = ShortSite("https://three.example.net", "Three")
        val d = ShortSite("https://four.example.org", "Four")
        val data = listOf(a, b, c, d).fold(ShortsData()) { all, s -> all.withSite(s) }.withPin(b, 5).withPin(d, 9)
        assertEquals(listOf("Two", "Four", "One", "Three"), data.shelf().map { it.name })
        val moved = data.withOrder(listOf(d.url, b.url, c.url, a.url))
        assertEquals(listOf("Four", "Two", "Three", "One"), moved.shelf().map { it.name })
        // even an order that mixes them up can't put a site before a pinned one, and nothing gets lost
        assertEquals(listOf("Two", "Four", "One", "Three"), data.withOrder(listOf(a.url, b.url, d.url)).shelf().map { it.name })
        // a new pin still goes behind the older ones
        assertEquals(listOf("Four", "Two", "One", "Three"), moved.withPin(a, 20).shelf().map { it.name })
    }

    @Test
    fun yourOwnNameForASiteNeverLosesItsDramas() {
        val site = ShortSite("https://example.com", "ReelHaven")
        val data = ShortsData().withSite(site).toggled(drama(1)).opened(drama(1)).withNick(site, "  Night dramas ")
        assertEquals("Night dramas", data.sites.single().label)
        assertEquals("ReelHaven", data.sites.single().name)
        assertEquals("Night dramas", data.labelOn("https://m.example.com/w/2", "ReelHaven"))
        assertEquals("Other", data.labelOn("https://other.test/w/2", "Other"))
        // the next episode is still the same drama
        val next = data.opened(drama(2))
        assertEquals(1, next.recent.size)
        assertEquals(listOf("Episode 2"), next.saved.map { it.episode })
        // adding the site again keeps your name; an empty name brings the site's own back
        assertEquals("Night dramas", data.withSite(ShortSite("https://www.example.com/home", "ReelHaven")).sites.single().label)
        assertEquals("ReelHaven", data.withNick(site, " ").sites.single().label)
        assertEquals("", data.withNick(site, "ReelHaven").sites.single().nick)
    }

    @Test
    fun sitesSavedBeforePinsStillLoad() {
        val old = "{\"sites\":[{\"url\":\"https://one.example\",\"name\":\"One\"}]}"
        val data = kotlinx.serialization.json.Json.decodeFromString(ShortsData.serializer(), old)
        assertEquals(listOf("One"), data.sites.map { it.name })
        assertTrue(data.pins().isEmpty())
    }

    @Test
    fun recentlyWatchedKeepsOneEntryPerDramaNewestFirst() {
        fun d(title: String, ep: String, image: String? = null) = ShortDrama(url = "https://one.example/$title/$ep", title = title, site = "One", episode = ep, image = image)
        // Carry on from before the history existed isn't lost
        val data = ShortsData(last = d("Old", "Episode 9")).opened(d("A", "Episode 1", "https://one.example/a.jpg")).opened(d("B", "Episode 1")).opened(d("a", "Episode 2"))
        assertEquals(listOf("a", "B", "Old"), data.recent.map { it.title })
        assertEquals("Episode 2", data.recent.first().episode)
        assertEquals("https://one.example/a.jpg", data.recent.first().image)
        // the one on the Carry on card isn't shown twice; taken off there, it stays in the history
        assertEquals(listOf("B", "Old"), data.recentRow().map { it.title })
        assertEquals(3, data.copy(last = null).recentRow().size)
        assertEquals(listOf("a", "Old"), data.withoutRecent(d("B", "Episode 7")).recent.map { it.title })
        val many = (1..140).fold(ShortsData()) { all, n -> all.opened(d("Drama $n", "Episode 1")) }
        assertEquals(ShortsData.RECENT, many.recent.size)
        assertEquals("Drama 140", many.recent.first().title)
    }

    @Test
    fun backgroundListeningIsOnForDataSavedBeforeIt() {
        val old = "{\"sites\":[],\"blockAds\":false}"
        assertTrue(kotlinx.serialization.json.Json.decodeFromString(ShortsData.serializer(), old).listenAway)
    }

    @Test
    fun iconsComeFromTheSiteItself() {
        assertEquals("https://m.example.com/apple-touch-icon.png", ShortsRules.iconsOf("https://m.example.com/a?b=c").first())
        assertTrue(ShortsRules.iconsOf("https://192.168.0.1/a").isEmpty())
    }

    private fun tabbed(vararg names: String) = names.foldIndexed(ShortsData()) { i, d, n ->
        d.withOpened("https://one.example/watch/$n-1", "One", "t$n", at = 10L * (i + 1)).withTabAt("t$n", "https://one.example/watch/$n-1", ShortDrama("https://one.example/watch/$n-1", n, "One", "Episode 1"))
    }

    @Test
    fun everyDramaGetsItsOwnTab() {
        val d = tabbed("A", "B")
        assertEquals(listOf("A", "B"), d.tabs.map { it.title })
        assertEquals("tB", d.front)
        // the same page again is the same tab
        val back = d.withOpened("https://one.example/watch/A-1", "One", "new", at = 50)
        assertEquals("tA", back.front)
        assertEquals(2, back.tabs.size)
    }

    @Test
    fun aDramaOnAnotherEpisodeIsStillTheSameTab() {
        val d = tabbed("A", "B").opened(ShortDrama("https://one.example/watch/A-7", "A", "One", "Episode 7"))
        assertEquals("tA", d.withOpened("https://one.example/watch/A-7", "One", "new", at = 50).front)
    }

    @Test
    fun aSitesFrontPageIsOpenOnlyOnce() {
        val d = tabbed("A").withOpened("https://one.example/", "One", "home", at = 50)
        assertEquals(2, d.tabs.size)
        assertEquals(2, d.withFront("tA", 60).withOpened("https://one.example/", "One", "again", at = 70).tabs.size)
    }

    @Test
    fun theNinthTabReplacesTheOneNotUsedLongest() {
        val full = tabbed("A", "B", "C", "D", "E", "F", "G", "H").withFront("tA", 100)
        val d = full.withOpened("https://one.example/watch/I-1", "One", "tI", at = 200)
        assertEquals(listOf("tA", "tC", "tD", "tE", "tF", "tG", "tH", "tI"), d.tabs.map { it.id })
    }

    @Test
    fun aDramaYouWatchedStaysOpenWhenYouGoOn() {
        fun drama(name: String, ep: Int = 1) = ShortDrama("https://one.example/watch/$name-$ep", name, "One", "Episode $ep")
        val a = tabbed("A")
        // another drama in the same tab: the one you watched keeps a tab of its own, right before it
        val b = a.withTabAt("tA", drama("B").url, drama("B"), keep = "new")
        assertEquals(listOf("new" to "A", "tA" to "B"), b.tabs.map { it.id to it.title })
        assertEquals("https://one.example/watch/A-1", b.tabs.first().url)
        assertEquals("tA", b.front)
        // the next episode is no reason for a new tab, and neither is a drama you didn't watch
        assertEquals(1, a.withTabAt("tA", drama("A", 2).url, drama("A", 2), keep = "new").tabs.size)
        assertEquals(listOf("B"), a.withTabAt("tA", drama("B").url, drama("B")).tabs.map { it.title })
        // over the site's own page, and only one of those
        val home = a.withTabAt("tA", "https://one.example/", null, keep = "new")
        assertEquals(listOf("A", ""), home.tabs.map { it.title })
        val twice = tabbed("A").withOpened("https://one.example/", "One", "site", at = 50).withFront("tA", 60).withTabAt("tA", "https://one.example/", null, keep = "new")
        assertEquals(listOf("new", "tA"), twice.tabs.map { it.id })
        // going back to it doesn't open it twice
        assertEquals(listOf("tA" to "A"), home.withTabAt("tA", drama("A").url, drama("A")).tabs.map { it.id to it.title })
        // never more than there's room for, and the new ones stay
        val full = tabbed("A", "B", "C", "D", "E", "F", "G", "H").let { it.withTabAt("tH", drama("I").url, drama("I"), keep = "new") }
        assertEquals(listOf("tB", "tC", "tD", "tE", "tF", "tG", "new", "tH"), full.tabs.map { it.id })
    }

    @Test
    fun closingATabBringsBackTheOneBefore() {
        val d = tabbed("A", "B", "C").withFront("tA", 100)
        assertEquals("tC", d.withoutTab("tA").front)
        assertEquals("tA", d.withoutTab("tB").front)
        assertEquals(null, tabbed("A").withoutTab("tA").tabInFront)
    }

    @Test
    fun aTabFollowsWhereYouGo() {
        val d = tabbed("A").withTabAt("tA", "https://one.example/watch/A-2", ShortDrama("https://one.example/watch/A-2", "A", "One", "Episode 2"))
        assertEquals("Episode 2", d.tabs.single().episode)
        assertEquals("", d.withTabAt("tA", "https://one.example/", null).tabs.single().title)
        assertEquals(d, d.withTabAt("tA", "about:blank", null))
    }

    @Test
    fun dataFromBeforeTabsStillLoads() {
        val d = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(ShortsData.serializer(), "{\"sites\":[]}")
        assertEquals(emptyList(), d.tabs)
    }
}

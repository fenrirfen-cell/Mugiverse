package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class DebridTurnsTest {
    private val rd = DebridProviders.REAL_DEBRID_ID
    private val tb = DebridProviders.TORBOX_ID
    private val pm = DebridProviders.PREMIUMIZE_ID

    @Test
    fun linksSayWhichServiceTheyUse() {
        listOf("[RD+] Torrentio\n4k HDR", "[RD\u26A1] Comet 1080p", "[RD download] Torrentio", "MediaFusion RD \u26A1\uFE0F 4K", "\u26A1 RD 1080p", "Real-Debrid 4K", "RealDebrid")
            .forEach { assertEquals(rd, DebridTurnRules.fromText(it), it) }
        listOf("[TB+] Torrentio", "TorBox 4K", "TB\u26A1").forEach { assertEquals(tb, DebridTurnRules.fromText(it), it) }
        listOf("[PM+] Torrentio", "Premiumize").forEach { assertEquals(pm, DebridTurnRules.fromText(it), it) }
        // nothing about a service, a release group, or two services at once
        listOf("Torrentio 4k", "Show.S01E01.1080p.RD.mkv", "Third 1080p", "[RDX] x", "[RD+] or [TB+]", "", null)
            .forEach { assertNull(DebridTurnRules.fromText(it), it.toString()) }
    }

    @Test
    fun addressesSayItToo() {
        assertEquals(rd, DebridTurnRules.fromUrl("https://torrentio.strem.fun/resolve/realdebrid/KEY/hash/null/1/file.mkv"))
        assertEquals(rd, DebridTurnRules.fromUrl("https://sgp1.download.real-debrid.com/d/ABC/file.mkv"))
        assertEquals(tb, DebridTurnRules.fromUrl("https://store-1.weur.tb-cdn.st/dld/x"))
        assertNull(DebridTurnRules.fromUrl("https://example.com/video.mkv?from=realdebrid"))
        assertNull(DebridTurnRules.fromUrl("magnet:?xt=urn:btih:realdebrid"))
    }

    @Test
    fun aLinkIsMatchedByWhatItCarries() {
        val link = StreamItem(name = "[RD+] Torrentio", url = "https://x.example/play", addonName = "Torrentio", addonId = "addon:t:https://x.example/manifest.json")
        assertEquals(rd, DebridTurnRules.serviceOf(link, activeResolver = tb))
        val torrent = StreamItem(name = "Torrentio 4k", infoHash = "a".repeat(40), addonName = "Torrentio", addonId = "addon:t:https://x.example/manifest.json")
        assertEquals(tb, DebridTurnRules.serviceOf(torrent, activeResolver = tb))
        assertNull(DebridTurnRules.serviceOf(torrent, activeResolver = null))
    }

    /** The TV app has the same test with the same values: both must work out the same fingerprint. */
    @Test
    fun phoneAndTvShareOneFingerprint() {
        val a = DebridTurnRules.addonPrint(rd, "https://torrentio.strem.fun/realdebrid=KEY/manifest.json")
        assertEquals("299acf3fa83c674faf31f771508670aca9959e8d7260d810bcca86943c345a3c", a)
        assertEquals(a, DebridTurnRules.addonPrint(rd, "stremio://torrentio.strem.fun/realdebrid=KEY/"))
        assertNotEquals(a, DebridTurnRules.addonPrint(tb, "https://torrentio.strem.fun/realdebrid=KEY/manifest.json"))
        assertEquals("https://x.example/c/manifest.json", DebridTurnRules.addonUrl("addon:org.x:https://x.example/c/manifest.json"))
        assertNull(DebridTurnRules.addonUrl("plugin:x"))
    }

    @Test
    fun onlyGuardedServicesAwayFromHomeAreTaken() {
        val inUse = mapOf(rd to DebridTurns.InUse(away = "TV"), tb to DebridTurns.InUse(away = "TV"))
        // off entirely until the app has given this device a name
        assertNull(DebridTurns.takenBy(rd, inUse, DebridTurns.Choice()))
    }
}

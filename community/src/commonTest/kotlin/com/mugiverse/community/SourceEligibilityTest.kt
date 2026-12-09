package com.mugiverse.community

import com.mugiverse.community.model.PartyState
import com.mugiverse.community.party.Eligibility
import com.mugiverse.community.party.Eligibility.Reason
import com.mugiverse.community.party.PartySocketOpener
import com.mugiverse.community.party.PlayerCommand
import com.mugiverse.community.party.PlayerSnapshot
import com.mugiverse.community.party.SourceEligibility
import com.mugiverse.community.party.SourceFacts
import com.mugiverse.community.party.SourceKind
import com.mugiverse.community.party.SyncStatus
import com.mugiverse.community.party.WatchPartyPlayer
import com.mugiverse.community.party.WatchPartySession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceEligibilityTest {
    private val ok = SourceFacts(
        kind = SourceKind.PluginStream, providerAdult = null, catalogId = "tmdb:movie:603", catalogAdult = false,
        requestedHost = "cdn.example-stream.net", resolvedHost = "edge7.example-stream.net", resolvedPath = "/hls/master.m3u8",
    )

    private fun reason(f: SourceFacts) = (SourceEligibility.check(f) as? Eligibility.Unsupported)?.reason

    @Test
    fun ordinaryPluginAndDebridStreamsAreSupported() {
        assertEquals(Eligibility.Supported, SourceEligibility.check(ok))
        // A missing plugin adult flag (Nuvio has none) isn't an adult flag.
        assertEquals(Eligibility.Supported, SourceEligibility.check(ok.copy(providerAdult = null)))
        // Ordinary Debrid-resolved streams from compatible plugins (AllDebrid-style "/dl/" paths too).
        assertEquals(Eligibility.Supported, SourceEligibility.check(ok.copy(debridResolved = true, resolvedHost = "abcd.debrid.it", resolvedPath = "/dl/abc123def/movie.mkv")))
        assertEquals(Eligibility.Supported, SourceEligibility.check(ok.copy(kind = SourceKind.PluginTorrent, requestedHost = null, resolvedHost = null, resolvedPath = null)))
        assertEquals(Eligibility.Supported, SourceEligibility.check(ok.copy(catalogId = "anilist:21")))
    }

    @Test
    fun personalMediaIsNeverSynced() {
        for (k in listOf(SourceKind.LocalFile, SourceKind.Download, SourceKind.CustomUrl, SourceKind.Playlist, SourceKind.ScreenShare)) assertEquals(Reason.PersonalMedia, reason(ok.copy(kind = k)), k.name)
        assertEquals(Reason.PersonalCloud, reason(ok.copy(kind = SourceKind.PersonalCloud)))
        assertEquals(Reason.PersonalCloud, reason(ok.copy(kind = SourceKind.MediaServer)))
        // Personal Debrid cloud files are excluded even when a plugin hands them over.
        assertEquals(Reason.PersonalCloud, reason(ok.copy(debridResolved = true, personalLibrary = true)))
        assertEquals(Reason.ExternalPlayer, reason(ok.copy(externalPlayer = true)))
        assertEquals(Reason.UnknownSource, reason(ok.copy(kind = SourceKind.Unknown)))
    }

    @Test
    fun fileHostsAndMirrorsAreCaughtWhateverThePluginCallsItself() {
        for (host in listOf("drive.google.com", "doc-0s-8c-docs.googleusercontent.com", "drive.usercontent.google.com", "onedrive.live.com", "contoso-my.sharepoint.com", "www.dropbox.com", "dl.dropboxusercontent.com", "mega.nz", "gfs270n122.userstorage.mega.co.nz", "pixeldrain.com")) {
            assertEquals(Reason.FileHost, reason(ok.copy(resolvedHost = host)), host)
            assertEquals(Reason.FileHost, reason(ok.copy(requestedHost = host)), host)
        }
        // Drive index mirrors on generic hosting are caught by their paths.
        assertEquals(Reason.FileHost, reason(ok.copy(resolvedHost = "my-index.workers.dev", resolvedPath = "/0:/Movies/Film (1999)/film.mkv")))
        assertEquals(Reason.FileHost, reason(ok.copy(resolvedHost = "proxy.example.org", resolvedPath = "/uc?export=download&id=1abcdefghijk")))
        // Look-alike names aren't file hosts.
        assertFalse(SourceEligibility.isFileHost("drive.google.com.example.net"))
        assertFalse(SourceEligibility.isFileHost("notmega.nz.example.com"))
    }

    @Test
    fun titlesNeedAPublicCatalogIdentityAndAnAdultCheck() {
        assertEquals(Reason.NoCatalogTitle, reason(ok.copy(catalogId = null)))
        assertEquals(Reason.NoCatalogTitle, reason(ok.copy(catalogId = "secret:123")))
        assertEquals(Reason.NoCatalogTitle, reason(ok.copy(catalogId = "https://example.com/x")))
        assertEquals(Reason.AdultTitle, reason(ok.copy(catalogAdult = true)))
        assertEquals(Reason.AdultPlugin, reason(ok.copy(providerAdult = true)))
        // Couldn't check the title: no sync (fail closed).
        assertEquals(Reason.Unverified, reason(ok.copy(catalogAdult = null)))
    }

    private class FakePlayer : WatchPartyPlayer {
        var position = 0L
        val applied = mutableListOf<PlayerCommand>()
        override fun snapshot() = PlayerSnapshot(position, isPlaying = true, durationMs = 8_160_000)
        override fun apply(command: PlayerCommand) {
            applied += command
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun sourceDetailsNeverLeaveTheDeviceAndSwitchingStopsSyncForThisPersonOnly() {
        val scope = TestScope()
        val session = WatchPartySession("p1", PartySocketOpener { _, _ -> }, scope)
        session.handle("""{"t":"hello","you":"me","state":{"playing":true,"positionMs":60000,"at":1,"seq":3,"host":"h"},"presence":[],"serverMs":1}""")
        val canary = ok.copy(
            requestedHost = "canary-host-7f3a.example", resolvedHost = "canary-resolved-91bd.example",
            resolvedPath = "/token=CANARYTOKEN123/file-CANARYNAME.mkv", debridResolved = true,
        )
        val player = FakePlayer()
        session.attachPlayer(player, SourceEligibility.check(canary))
        scope.advanceTimeBy(1_200)
        var sent = session.drainOutgoing().joinToString("\n")
        assertTrue(sent.contains("\"status\""))
        for (secret in listOf("canary", "CANARY", "token", "debrid", "example", ".mkv", "tmdb", "provider", "plugin")) assertFalse(sent.contains(secret), secret)
        // Switching to an unsupported source: sync stops for this person (status only), player left alone.
        session.updateEligibility(SourceEligibility.check(canary.copy(kind = SourceKind.PersonalCloud)))
        assertEquals(SyncStatus.UnsupportedSource, session.view.value.syncStatus)
        sent = session.drainOutgoing().joinToString("\n")
        assertTrue(sent.contains("\"unsupported\""))
        assertFalse(sent.contains("positionMs"))
        assertFalse(sent.contains("PersonalCloud") || sent.contains("cloud"))
        player.applied.clear()
        scope.advanceTimeBy(3_000)
        assertTrue(player.applied.none { it is PlayerCommand.SeekTo || it is PlayerCommand.Play || it is PlayerCommand.Pause })
        // Back to a supported source: syncing resumes.
        session.updateEligibility(Eligibility.Supported)
        scope.advanceTimeBy(1_200)
        assertTrue(player.applied.any { it is PlayerCommand.SeekTo })
        session.stop()
    }

    @Test
    fun withoutAnEligibilityCheckNothingIsSynced() {
        val scope = TestScope()
        val session = WatchPartySession("p1", PartySocketOpener { _, _ -> }, scope)
        session.attachPlayer(FakePlayer())
        assertEquals(SyncStatus.UnsupportedSource, session.view.value.syncStatus)
        assertEquals(Reason.UnknownSource, session.view.value.unsupported)
    }

    @Test
    fun reactionsAndManualTiming() {
        val scope = TestScope()
        val session = WatchPartySession("p1", PartySocketOpener { _, _ -> }, scope)
        session.react("laugh")
        session.react("https://example.com/x.gif")
        assertEquals(1, session.drainOutgoing().size)
        session.handle("""{"t":"reaction","from":"a","emoji":"fire","serverMs":5}""")
        session.handle("""{"t":"reaction","from":"a","emoji":"<img>","serverMs":6}""")
        assertEquals(listOf("fire"), session.view.value.reactions.map { it.emoji })
        session.adjustTiming(500_000)
        assertEquals(60_000L, session.view.value.offsetMs)
        val state = PartyState(playing = false, positionMs = 10_000, at = 1, seq = 1, host = "h")
        val driver = com.mugiverse.community.party.SyncDriver().apply { offsetMs = 2_000 }
        assertEquals(PlayerCommand.SeekTo(12_000), driver.step(state, PlayerSnapshot(0, false), 1, null, null).last())
    }
}

package com.nuvio.app.friends

import com.nuvio.app.assistant.AssistantPreferences
import com.nuvio.app.assistant.AssistantStreamRanker
import com.nuvio.app.assistant.AssistantStreamRequest
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals

class PartyPickTest {
    private fun source(file: String) = StreamItem(name = file, url = "https://example.com/$file", addonName = "A", addonId = "a", behaviorHints = StreamBehaviorHints(filename = file))

    private val sharp = source("Star.Harbor.S01E01.2160p.WEB-DL.H265-ONE.mkv")
    private val other = source("Star.Harbor.S01E01.1080p.WEB-DL.H264-TWO.mkv")
    private val hosts = source("Star.Harbor.S01E01.1080p.WEB-DL.H264-THREE.mkv")

    private fun best(order: List<String>, first: Boolean, vararg all: StreamItem): StreamItem {
        val exact = PartyCopy.facts(hosts.behaviorHints.filename, null, null, null).toSet()
        return AssistantStreamRanker.rank(
            all.toList(),
            AssistantStreamRequest(AssistantPreferences(language = "any", cachedOnly = false, qualityOrder = order), relaxLanguage = true, season = 1, episode = 1, hostCopy = { PartyCopyMarks(exact, null) { it } }, hostFirst = first),
        ).first()
    }

    @Test
    fun aFriendNeverLowersYourQualityUnlessYouChooseThat() {
        val mine = listOf("2160p", "1080p", "720p")
        assertEquals(sharp, best(mine, false, other, hosts, sharp))
        assertEquals(hosts, best(mine, true, other, hosts, sharp))
    }

    @Test
    fun amongEquallySharpOnesTheSameCopyIsTaken() {
        assertEquals(hosts, best(listOf("1080p", "2160p"), false, sharp, other, hosts))
    }
}

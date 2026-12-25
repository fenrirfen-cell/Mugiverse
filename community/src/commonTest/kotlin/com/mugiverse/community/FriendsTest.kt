package com.mugiverse.community

import com.mugiverse.community.api.CommunityApi
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.ReportRequest
import com.mugiverse.community.model.ReportSnapshot
import com.mugiverse.community.model.StoryIdentity
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.qr.friendCodeFrom
import com.mugiverse.community.qr.friendQrContent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FriendsTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun api(status: HttpStatusCode, body: String): CommunityApi {
        val engine = MockEngine { request ->
            requests += request
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        return CommunityApi("https://community.example/", HttpClient(engine))
    }

    @Test
    fun friendCodesFromQrTypedOrPasted() {
        val code = "ABCDE-FGHJK-LMNPQ"
        assertEquals("MUGIFRIEND:$code", friendQrContent(code))
        assertEquals(code, friendCodeFrom(friendQrContent(code)))
        assertEquals(code, friendCodeFrom(" abcde fghjk lmnpq "))
        assertEquals(code, friendCodeFrom("ABCDEFGHJKLMNPQ"))
        // Links and other QR codes aren't friend codes.
        assertNull(friendCodeFrom("https://example.com/add?code=ABCDE"))
        assertNull(friendCodeFrom(null))
        assertEquals("ABCDE-FGHJK", friendCodeFrom("abcde fghjk")) // the newer, shorter codes
        assertNull(friendCodeFrom("ABCDE-FGH"))
    }

    @Test
    fun blockedSlurIsAPrivateEditableRefusalNotResting() = runTest {
        val api = api(HttpStatusCode.UnprocessableEntity, """{"error":{"code":"blocked_hate","message":"This message wasn't sent because it includes a slur. Edit it and try again.","spans":[[4,11]]}}""")
        val error = assertFailsWith<CommunityException> { api.post("conv:d-1", NewPost(body = "you xxxxxxx")) }
        assertTrue(error.blockedHate)
        assertEquals(listOf(listOf(4, 11)), error.spans)
        assertFalse(error.resting)
    }

    @Test
    fun pausedFeatureIsNotResting() = runTest {
        val api = api(HttpStatusCode.ServiceUnavailable, """{"error":{"code":"feature_paused","message":"This feature is paused right now.","feature":"groups"}}""")
        val error = assertFailsWith<CommunityException> { api.conversations() }
        assertTrue(error.featurePaused)
        assertFalse(error.resting)
        assertEquals("groups", error.feature)
    }

    @Test
    fun sharedTitlesAndReportsSendOnlyWhatTheMemberChose() = runTest {
        val api = api(HttpStatusCode.Created, """{"posts":[],"authors":[]}""")
        api.post("conv:g-1", NewPost(body = "", card = TitleCard("recommend", listOf(StoryIdentity(format = "original_web_novel", title = "My Novel")))))
        val sent = (requests.last().body as TextContent).text
        assertTrue(sent.contains("\"original_web_novel\""))
        for (word in listOf("http", "url", "source", "plugin", "debrid", "file")) assertFalse(sent.contains(word), word)
        val reportApi = api(HttpStatusCode.Created, """{"id":"r1"}""")
        reportApi.report(ReportRequest(category = "harassment", roomId = "conv:g-1", postId = "p9", extra = listOf("p3"), snapshot = ReportSnapshot("p5", "p9", authorized = true)))
        val report = (requests.last().body as TextContent).text
        assertTrue(report.contains("\"authorized\":true"))
        assertFalse(report.contains("\"text\""))
    }

    @Test
    fun privacyChosenMeansOnlyThoseFriends() {
        val some = com.mugiverse.community.model.PrivacyWho("chosen", listOf("a"))
        assertEquals(listOf(true, false, false), listOf(some.allows("a"), some.allows("b"), some.allows(null)))
        assertEquals(listOf(false, true), listOf("nobody", "friends").map { com.mugiverse.community.model.PrivacyWho(it, listOf("a")).allows("a") })
    }
}

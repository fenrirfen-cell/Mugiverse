package com.mugiverse.community

import com.mugiverse.community.api.CommunityApi
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.SpoilerScope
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
import kotlin.test.assertTrue

class CommunityApiTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun api(status: HttpStatusCode, body: String): CommunityApi {
        val engine = MockEngine { request ->
            requests += request
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        return CommunityApi("https://community.example/", HttpClient(engine))
    }

    @Test
    fun sendsBearerTokenAndOnlyThePostFields() = runTest {
        val api = api(HttpStatusCode.Created, """{"posts":[{"id":"p1","seq":1,"author":"a","body":"hi","createdAt":1,"spoiler":{"kind":"episode","season":1,"episode":2}}],"authors":[{"id":"a","handle":"Nova","avatar":"avatar_01"}]}""")
        api.token = "session-token"
        val page = api.post("story:tmdb:tv:1", NewPost(body = "hi", spoiler = SpoilerScope.episode(1, 2)))
        assertEquals("Nova", page.authors.single().handle)
        val request = requests.single()
        assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
        assertEquals("/v1/rooms/story:tmdb:tv:1/posts", request.url.encodedPath.replace("%3A", ":"))
        val sent = (request.body as TextContent).text
        assertTrue(sent.contains("\"season\":1"))
        // Nothing about the local profile, device or progress is ever part of a request.
        for (word in listOf("profile", "device", "progress", "history", "email")) assertFalse(sent.contains(word), word)
    }

    @Test
    fun serverRefusalsBecomeReadableErrors() = runTest {
        val api = api(HttpStatusCode.Forbidden, """{"error":{"code":"muted","message":"You can read but not post until your mute ends.","until":123}}""")
        val error = assertFailsWith<CommunityException> { api.me() }
        assertEquals("muted", error.code)
        assertEquals(123L, error.until)
        assertFalse(error.resting)
    }

    @Test
    fun freeLimitPagesMeanResting() = runTest {
        val api = api(HttpStatusCode.TooManyRequests, "<html>Error 1027</html>")
        val error = assertFailsWith<CommunityException> { api.status() }
        assertTrue(error.resting)
    }

    @Test
    fun pausedIsNotResting() = runTest {
        val api = api(HttpStatusCode.ServiceUnavailable, """{"error":{"code":"paused","message":"Community is paused right now."}}""")
        val error = assertFailsWith<CommunityException> { api.me() }
        assertTrue(error.paused)
        assertFalse(error.resting)
    }
}

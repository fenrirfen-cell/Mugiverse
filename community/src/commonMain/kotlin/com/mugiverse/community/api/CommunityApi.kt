package com.mugiverse.community.api

import com.mugiverse.community.model.*
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A server refusal with its stable code and a message safe to show. */
class CommunityException(val status: Int, val code: String, override val message: String, val until: Long? = null, val retryAfterMs: Long? = null) :
    Exception(message) {
    /** Cloudflare's free daily limit was reached (or the server is otherwise unavailable): show "Community is resting". */
    val resting: Boolean get() = status == 429 && code == "quota" || status == 502 || status == 503 && code != "paused" || status == 0
    val paused: Boolean get() = code == "paused"
    val signedOut: Boolean get() = status == 401 && code == "signed_out"
}

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

@Serializable private data class Ok(val ok: Boolean = true)
@Serializable private data class ActionList(val actions: List<MyAction>)
@Serializable private data class ReportList(val reports: List<ReportSummary>)
@Serializable private data class MemberList(val members: List<MemberSummary>)
@Serializable private data class AppealList(val appeals: List<AppealItem>)
@Serializable private data class AuditList(val entries: List<AuditEntry>)
@Serializable private data class Created(val id: String)
@Serializable private data class Elevated(val elevatedUntil: Long)
@Serializable private data class Relations(val hidden: List<PublicProfile>, val blocked: List<String> = emptyList())
@Serializable data class Filters(val general: FilterTerms, val mature: FilterTerms)

class CommunityApi(baseUrl: String, private val http: HttpClient) {
    private val base = baseUrl.trimEnd('/')
    var token: String? = null

    private suspend fun <T> call(method: HttpMethod, path: String, body: JsonObject? = null, out: KSerializer<T>): T {
        val response = try {
            http.request("$base$path") {
                this.method = method
                token?.let { header("Authorization", "Bearer $it") }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
            }
        } catch (e: Exception) {
            throw CommunityException(0, "offline", "Community can't be reached right now.")
        }
        val text = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) {
            val info = runCatching { json.decodeFromString(ApiErrorBody.serializer(), text).error }.getOrNull()
            // Cloudflare's own over-limit page (error 1027) is not our JSON: treat as resting.
            val code = info?.code ?: if (status == 429 || status == 503) "quota" else "server"
            throw CommunityException(if (info == null && status == 503) 429 else status, code, info?.message ?: "Community is resting. Please try again later.", info?.until, info?.retryAfterMs)
        }
        return json.decodeFromString(out, text)
    }

    private fun obj(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject(build)
    private inline fun <reified T> enc(value: T): JsonObject = json.encodeToJsonElement(kotlinx.serialization.serializer<T>(), value) as JsonObject
    private fun seg(value: String) = value.encodeURLPathPart()

    // -------------------------------------------------------------- public
    suspend fun status(): Status = call(HttpMethod.Get, "/v1/status", out = Status.serializer())
    suspend fun config(): CommunityConfig = call(HttpMethod.Get, "/v1/config", out = CommunityConfig.serializer())
    suspend fun challenge(purpose: String): Challenge = call(HttpMethod.Post, "/v1/auth/challenge", obj { put("purpose", purpose) }, Challenge.serializer())
    suspend fun handleAvailable(handle: String): HandleCheck =
        call(HttpMethod.Get, "/v1/handles/available?handle=${handle.encodeURLParameter()}", out = HandleCheck.serializer())

    suspend fun register(
        challengeId: String, deviceKey: String, signature: String, handle: String, avatar: String,
        birthYear: Int, birthMonth: Int, accepted: Versions, turnstile: String,
    ): AuthResult = call(HttpMethod.Post, "/v1/auth/register", obj {
        put("challengeId", challengeId); put("deviceKey", deviceKey); put("signature", signature)
        put("handle", handle); put("avatar", avatar); put("birthYear", birthYear); put("birthMonth", birthMonth)
        put("accepted", enc(accepted)); put("turnstile", turnstile)
    }, AuthResult.serializer())

    suspend fun login(challengeId: String, deviceKey: String, signature: String): AuthResult =
        call(HttpMethod.Post, "/v1/auth/login", obj { put("challengeId", challengeId); put("deviceKey", deviceKey); put("signature", signature) }, AuthResult.serializer())

    suspend fun recover(challengeId: String, deviceKey: String, signature: String, phrase: String, turnstile: String): AuthResult =
        call(HttpMethod.Post, "/v1/auth/recover", obj {
            put("challengeId", challengeId); put("deviceKey", deviceKey); put("signature", signature); put("phrase", phrase); put("turnstile", turnstile)
        }, AuthResult.serializer())

    // -------------------------------------------------------------- account
    suspend fun logout() { call(HttpMethod.Post, "/v1/auth/logout", obj {}, Ok.serializer()) }
    suspend fun revokeAll() { call(HttpMethod.Post, "/v1/auth/revoke-all", obj {}, Ok.serializer()) }
    suspend fun me(): Me = call(HttpMethod.Get, "/v1/me", out = Me.serializer())
    suspend fun rename(handle: String): Me = call(HttpMethod.Patch, "/v1/me", obj { put("handle", handle) }, Me.serializer())
    suspend fun setAvatar(avatar: String): Me = call(HttpMethod.Patch, "/v1/me", obj { put("avatar", avatar) }, Me.serializer())
    suspend fun acceptTerms(versions: Versions): Me = call(HttpMethod.Post, "/v1/me/terms", obj { put("accepted", enc(versions)) }, Me.serializer())
    suspend fun deleteAccount() { call(HttpMethod.Delete, "/v1/me", out = Ok.serializer()) }
    suspend fun myActions(): List<MyAction> = call(HttpMethod.Get, "/v1/me/actions", out = ActionList.serializer()).actions
    suspend fun appeal(actionId: String, text: String) {
        call(HttpMethod.Post, "/v1/appeals", obj { put("actionId", actionId); put("text", text) }, Ok.serializer())
    }

    // -------------------------------------------------------------- rooms
    suspend fun rooms(kind: String? = null, query: String? = null): List<RoomInfo> {
        val params = listOfNotNull(kind?.let { "kind=${it.encodeURLParameter()}" }, query?.takeIf { it.isNotBlank() }?.let { "q=${it.encodeURLParameter()}" })
        return call(HttpMethod.Get, "/v1/rooms" + if (params.isEmpty()) "" else "?" + params.joinToString("&"), out = RoomList.serializer()).rooms
    }
    suspend fun myRooms(): List<RoomInfo> = call(HttpMethod.Get, "/v1/rooms/mine", out = RoomList.serializer()).rooms
    suspend fun room(id: String): RoomInfo = call(HttpMethod.Get, "/v1/rooms/${seg(id)}", out = RoomInfo.serializer())
    suspend fun storyRoom(mediaKey: String, mediaType: String, title: String): RoomInfo =
        call(HttpMethod.Post, "/v1/rooms/story", obj { put("mediaKey", mediaKey); put("mediaType", mediaType); put("title", title) }, RoomInfo.serializer())
    suspend fun follow(roomId: String, on: Boolean) {
        call(if (on) HttpMethod.Put else HttpMethod.Delete, "/v1/rooms/${seg(roomId)}/follow", out = Ok.serializer())
    }
    suspend fun posts(roomId: String, before: Long? = null, after: Long? = null, limit: Int = 50): PostPage {
        val params = listOfNotNull(before?.let { "before=$it" }, after?.let { "after=$it" }, "limit=$limit").joinToString("&")
        return call(HttpMethod.Get, "/v1/rooms/${seg(roomId)}/posts?$params", out = PostPage.serializer())
    }
    suspend fun post(roomId: String, post: NewPost): PostPage = call(HttpMethod.Post, "/v1/rooms/${seg(roomId)}/posts", enc(post), PostPage.serializer())
    suspend fun react(roomId: String, postId: String, reaction: String, on: Boolean): Post =
        call(if (on) HttpMethod.Put else HttpMethod.Delete, "/v1/rooms/${seg(roomId)}/posts/${seg(postId)}/reactions/${seg(reaction)}", out = Post.serializer())
    suspend fun deletePost(roomId: String, postId: String) {
        call(HttpMethod.Delete, "/v1/rooms/${seg(roomId)}/posts/${seg(postId)}", out = Ok.serializer())
    }

    // -------------------------------------------------------------- safety
    suspend fun report(request: ReportRequest): String = call(HttpMethod.Post, "/v1/reports", enc(request), Created.serializer()).id
    suspend fun setRelation(publicId: String, kind: String, on: Boolean) {
        call(if (on) HttpMethod.Put else HttpMethod.Delete, "/v1/relations/${seg(publicId)}/${seg(kind)}", out = Ok.serializer())
    }
    suspend fun hiddenMembers(): List<PublicProfile> = call(HttpMethod.Get, "/v1/relations", out = Relations.serializer()).hidden

    // -------------------------------------------------------------- owner and moderators
    suspend fun claimOwner(code: String, challengeId: String, stepUpKey: String, signature: String): Me =
        call(HttpMethod.Post, "/v1/owner/claim", obj { put("code", code); put("challengeId", challengeId); put("stepUpKey", stepUpKey); put("signature", signature) }, Me.serializer())
    suspend fun registerStepUpKey(challengeId: String, stepUpKey: String, signature: String) {
        call(HttpMethod.Post, "/v1/mod/key", obj { put("challengeId", challengeId); put("stepUpKey", stepUpKey); put("signature", signature) }, Ok.serializer())
    }
    suspend fun stepUp(challengeId: String, signature: String): Long =
        call(HttpMethod.Post, "/v1/mod/step-up", obj { put("challengeId", challengeId); put("signature", signature) }, Elevated.serializer()).elevatedUntil
    suspend fun overview(): ModOverview = call(HttpMethod.Get, "/v1/mod/overview", out = ModOverview.serializer())
    suspend fun reports(status: String = "open"): List<ReportSummary> = call(HttpMethod.Get, "/v1/mod/reports?status=$status", out = ReportList.serializer()).reports
    suspend fun report(id: String): ReportDetail = call(HttpMethod.Get, "/v1/mod/reports/${seg(id)}", out = ReportDetail.serializer())
    suspend fun decide(reportId: String, decision: Decision) {
        call(HttpMethod.Post, "/v1/mod/reports/${seg(reportId)}/decision", enc(decision), Ok.serializer())
    }
    suspend fun members(query: String): List<MemberSummary> =
        call(HttpMethod.Get, "/v1/mod/members?q=${query.encodeURLParameter()}", out = MemberList.serializer()).members
    suspend fun member(publicId: String): MemberDetail = call(HttpMethod.Get, "/v1/mod/members/${seg(publicId)}", out = MemberDetail.serializer())
    suspend fun actOnMember(publicId: String, action: String, reason: String, confirm: Boolean, durationMs: Long? = null): MemberDetail =
        call(HttpMethod.Post, "/v1/mod/members/${seg(publicId)}/action", obj {
            put("action", action); put("reason", reason); put("confirm", confirm); durationMs?.let { put("durationMs", it) }
        }, MemberDetail.serializer())
    suspend fun setRole(publicId: String, role: String) {
        call(HttpMethod.Put, "/v1/mod/members/${seg(publicId)}/role", obj { put("role", role) }, Ok.serializer())
    }
    suspend fun resetModeratorKey(publicId: String) { call(HttpMethod.Delete, "/v1/mod/members/${seg(publicId)}/key", out = Ok.serializer()) }
    suspend fun appeals(): List<AppealItem> = call(HttpMethod.Get, "/v1/mod/appeals", out = AppealList.serializer()).appeals
    suspend fun decideAppeal(id: String, reverse: Boolean, note: String?) {
        call(HttpMethod.Post, "/v1/mod/appeals/${seg(id)}/decision", obj { put("decision", if (reverse) "reverse" else "uphold"); note?.let { put("note", it) } }, Ok.serializer())
    }
    suspend fun filters(): Filters = call(HttpMethod.Get, "/v1/mod/filters", out = Filters.serializer())
    suspend fun setFilters(area: String, terms: FilterTerms) { call(HttpMethod.Put, "/v1/mod/filters/${seg(area)}", enc(terms), Ok.serializer()) }
    suspend fun roomControls(roomId: String, locked: Boolean?, slowModeMs: Long?): RoomInfo =
        call(HttpMethod.Put, "/v1/mod/rooms/${seg(roomId)}", obj { locked?.let { put("locked", it) }; slowModeMs?.let { put("slowModeMs", it) } }, RoomInfo.serializer())
    suspend fun approvePost(roomId: String, postId: String) { call(HttpMethod.Post, "/v1/mod/rooms/${seg(roomId)}/posts/${seg(postId)}/approve", obj {}, Ok.serializer()) }
    suspend fun removePost(roomId: String, postId: String, reason: String) {
        call(HttpMethod.Post, "/v1/mod/rooms/${seg(roomId)}/posts/${seg(postId)}/remove", obj { put("reason", reason) }, Ok.serializer())
    }
    suspend fun emergency(on: Boolean) { call(HttpMethod.Post, "/v1/mod/emergency", obj { put("on", on); put("confirm", true) }, Ok.serializer()) }
    suspend fun audit(target: String? = null): List<AuditEntry> =
        call(HttpMethod.Get, "/v1/mod/audit" + (target?.let { "?target=${it.encodeURLParameter()}" } ?: ""), out = AuditList.serializer()).entries
    suspend fun verifyAudit(from: Long, limit: Int = 300): AuditVerification =
        call(HttpMethod.Get, "/v1/mod/audit/verify?from=$from&limit=$limit", out = AuditVerification.serializer())
}


package com.mugiverse.community.model

import kotlinx.serialization.Serializable

/** Wire models for the Community server (see community-server/src/api.ts). */

@Serializable
data class PublicProfile(val id: String, val handle: String, val avatar: String)

@Serializable
data class Versions(val terms: String, val guidelines: String, val privacy: String, val ageQuestion: String = "1")

@Serializable
data class Contact(val email: String? = null, val rulesUrl: String? = null)

@Serializable
data class CommunityConfig(
    val contact: Contact = Contact(),
    val versions: Versions,
    val avatars: List<String>,
    val reactions: List<String>,
    val stickers: List<String> = emptyList(),
    val tags: Map<String, List<String>> = emptyMap(),
    val reportCategories: List<String> = emptyList(),
    val limits: Limits = Limits(),
) {
    @Serializable
    data class Limits(val postChars: Int = 2000, val noteChars: Int = 500, val appealChars: Int = 1000)
}

@Serializable
data class Challenge(val id: String, val nonce: String, val message: String, val expiresAt: Long)

@Serializable
data class Me(
    val id: String,
    val handle: String,
    val avatar: String,
    val role: String,
    val status: String,
    val statusUntil: Long? = null,
    val statusReason: String? = null,
    val needsTerms: Boolean = false,
    val versions: Versions? = null,
    val matureEligible: Boolean = false,
    val renameAvailableAt: Long? = null,
    val hasStepUpKey: Boolean = false,
)

@Serializable
data class AuthResult(val token: String, val expiresAt: Long, val me: Me, val recoveryPhrase: String? = null)

@Serializable
data class HandleCheck(val available: Boolean, val reason: String? = null)

@Serializable
data class RoomInfo(
    val id: String,
    val kind: String,
    val area: String,
    val mediaKey: String? = null,
    val mediaType: String? = null,
    val title: String,
    val locked: Boolean = false,
    val slowModeMs: Long = 0,
    val followers: String = "<10",
    val recentlyActive: Boolean = false,
    val system: Boolean = false,
)

@Serializable
data class RoomList(val rooms: List<RoomInfo>)

/** Mirrors the server's SpoilerScope union. */
@Serializable
data class SpoilerScope(
    val kind: String,
    val version: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val volume: Int? = null,
    val chapter: Double? = null,
) {
    companion object {
        val None = SpoilerScope("none")
        val Unknown = SpoilerScope("unknown")
        fun episode(season: Int, episode: Int, version: String? = null) = SpoilerScope("episode", version, season = season, episode = episode)
        fun chapter(chapter: Double, volume: Int? = null, version: String? = null) = SpoilerScope("chapter", version, volume = volume, chapter = chapter)
        fun whole(version: String? = null) = SpoilerScope("whole", version)
    }
}

@Serializable
data class Post(
    val id: String,
    val seq: Long,
    val author: String,
    val body: String? = null,
    val replyTo: String? = null,
    val tags: List<String> = emptyList(),
    val spoiler: SpoilerScope = SpoilerScope.None,
    val sticker: String? = null,
    val createdAt: Long,
    val reactions: Map<String, Int> = emptyMap(),
    val mine: List<String> = emptyList(),
    val removed: String? = null,
    val pendingReview: Boolean = false,
)

@Serializable
data class PostPage(val posts: List<Post>, val authors: List<PublicProfile>)

@Serializable
data class NewPost(
    val body: String,
    val replyTo: String? = null,
    val tags: List<String> = emptyList(),
    val spoiler: SpoilerScope? = null,
    val sticker: String? = null,
)

@Serializable
data class ReportRequest(
    val category: String,
    val roomId: String? = null,
    val postId: String? = null,
    val targetPublicId: String? = null,
    val note: String? = null,
)

@Serializable
data class MyAction(
    val id: String,
    val kind: String,
    val reason: String,
    val rule: String? = null,
    val at: Long,
    val until: Long? = null,
    val reversed: Boolean = false,
    val appeal: String? = null,
)

@Serializable
data class ApiErrorBody(val error: ApiErrorInfo)

@Serializable
data class ApiErrorInfo(val code: String, val message: String, val until: Long? = null, val retryAfterMs: Long? = null)

// ---------------------------------------------------------------- moderation

@Serializable
data class ModOverview(
    val pendingReports: Int,
    val urgentReports: Int,
    val activeMembers: Int,
    val suspended: Int,
    val banned: Int,
    val openAppeals: Int,
    val emergency: Boolean,
)

@Serializable
data class ReportSummary(
    val id: String,
    val category: String,
    val urgent: Boolean,
    val createdAt: Long,
    val roomId: String? = null,
    val postId: String? = null,
    val status: String,
    val target: PublicProfile? = null,
)

@Serializable
data class LadderSuggestion(val strikes: Int, val action: String, val durationMs: Long? = null)

@Serializable
data class ReportDetail(
    val id: String,
    val category: String,
    val urgent: Boolean,
    val createdAt: Long,
    val status: String,
    val roomId: String? = null,
    val postId: String? = null,
    val excerpt: String? = null,
    val note: String? = null,
    val resolution: String? = null,
    val target: PublicProfile? = null,
    val targetActiveStrikes: Int = 0,
    val targetOtherReports: Int = 0,
    val suggestion: LadderSuggestion? = null,
)

@Serializable
data class Decision(
    val decision: String,
    val rule: String? = null,
    val reason: String? = null,
    val severity: String = "ordinary",
    val confirm: Boolean = false,
    val durationMs: Long? = null,
)

@Serializable
data class MemberSummary(val id: String, val handle: String, val avatar: String, val status: String)

@Serializable
data class HistoryEntry(
    val id: String,
    val kind: String,
    val reason: String,
    val rule: String? = null,
    val at: Long,
    val until: Long? = null,
    val reversed: Boolean = false,
)

@Serializable
data class MemberDetail(
    val id: String,
    val handle: String,
    val avatar: String,
    val status: String,
    val statusUntil: Long? = null,
    val role: String,
    val joined: Long,
    val activeStrikes: Int,
    val suggestion: LadderSuggestion,
    val history: List<HistoryEntry>,
)

@Serializable
data class AppealItem(val id: String, val text: String, val at: Long, val action: AppealAction, val member: PublicProfile)

@Serializable
data class AppealAction(val kind: String, val reason: String, val rule: String? = null, val at: Long)

@Serializable
data class FilterTerms(val block: List<String> = emptyList(), val review: List<String> = emptyList())

@Serializable
data class AuditEntry(
    val seq: Long,
    val at: Long,
    val actor: String,
    val action: String,
    val target: String? = null,
    val reason: String? = null,
    val detail: String? = null,
)

@Serializable
data class AuditVerification(val ok: Boolean, val through: Long, val done: Boolean, val problem: String? = null)

@Serializable
data class Status(val ok: Boolean, val paused: Boolean)

package com.mugiverse.community.state

import com.mugiverse.community.model.ConversationInfo
import com.mugiverse.community.model.ConversationSummary
import com.mugiverse.community.model.FriendsOverview
import com.mugiverse.community.model.Post
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.RoomInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** How many messages one request asks for. Fewer coming back means there is nothing older. */
internal const val CHAT_PAGE = 50

/** What was last seen of one chat. */
internal data class CachedChat(
    val info: ConversationInfo? = null,
    val room: RoomInfo? = null,
    val posts: List<Post>? = null,
    val authors: Map<String, PublicProfile> = emptyMap(),
)

/**
 * What Friends last showed, so opening a chat and going back don't wait for the server (the screens still refresh
 * right away). Memory only, never written to the phone's storage; cleared when the profile changes or on sign-out.
 */
internal class ChatCache {
    var conversations: List<ConversationSummary>? = null
    var friends: FriendsOverview? = null
        set(value) { field = value; friendsAt = nowMillis() }
    private var friendsAt = 0L
    private val chats = MutableStateFlow<Map<String, CachedChat>>(emptyMap())

    fun chat(id: String): CachedChat? = chats.value[id]
    fun update(id: String, change: (CachedChat) -> CachedChat) = chats.update { it + (id to change(it[id] ?: CachedChat())) }
    fun remove(id: String) {
        chats.update { it - id }
        conversations = conversations?.filterNot { it.id == id }
    }

    fun markRead(id: String) {
        conversations = conversations?.map { if (it.id == id) it.copy(unread = false) else it }
    }

    /** Active status is only worth showing while it's fresh. */
    fun friendsFresh(): Boolean = friends != null && nowMillis() - friendsAt < 5 * 60_000

    fun clear() {
        conversations = null
        friends = null
        chats.value = emptyMap()
    }
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/**
 * The newest page replaces what's on screen for the stretch it covers, so removed or blocked messages go away.
 * Older messages stay only when the page connects to them (no hole in between), and a message sent while the page
 * was loading ([newestBefore] = the newest one when it was asked for) isn't lost.
 */
internal fun mergeNewest(current: List<Post>, page: List<Post>, newestBefore: Long, replaceAll: Boolean, pageSize: Int = CHAT_PAGE): List<Post> {
    val top = page.maxOfOrNull { it.seq } ?: -1L
    val sentMeanwhile = current.filter { it.seq > top && it.seq > newestBefore }
    val older = if (replaceAll || page.size < pageSize || !connects(current, page)) emptyList() else {
        val bottom = page.minOf { it.seq }
        current.filter { it.seq < bottom }
    }
    return (sentMeanwhile + page + older).distinctBy { it.id }.sortedByDescending { it.seq }
}

internal fun connects(current: List<Post>, page: List<Post>): Boolean {
    val ids = page.mapTo(HashSet()) { it.id }
    return current.any { it.id in ids }
}

/** Where a message sits in its group: messages by one person within 5 minutes read as one block. */
internal data class MessagePlace(val newDay: Boolean, val first: Boolean, val last: Boolean, val showTime: Boolean)

/** [posts] newest first, as on screen. */
internal fun placeOf(posts: List<Post>, index: Int, day: (Long) -> Long, gapMs: Long = 5 * 60_000): MessagePlace {
    val post = posts[index]
    val older = posts.getOrNull(index + 1)
    val newer = posts.getOrNull(index - 1)
    val newDay = older == null || day(older.createdAt) != day(post.createdAt)
    val pauseAfter = newer == null || newer.createdAt - post.createdAt > gapMs || day(newer.createdAt) != day(post.createdAt)
    return MessagePlace(
        newDay = newDay,
        first = older == null || newDay || older.author != post.author || post.createdAt - older.createdAt > gapMs,
        last = newer == null || pauseAfter || newer.author != post.author,
        showTime = pauseAfter,
    )
}

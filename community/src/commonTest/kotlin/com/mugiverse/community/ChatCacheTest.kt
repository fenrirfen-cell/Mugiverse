package com.mugiverse.community

import com.mugiverse.community.model.ConversationSummary
import com.mugiverse.community.model.Post
import com.mugiverse.community.state.ChatCache
import com.mugiverse.community.state.CachedChat
import com.mugiverse.community.state.mergeNewest
import com.mugiverse.community.state.placeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatCacheTest {
    private fun post(seq: Long, author: String = "a", at: Long = seq * 1000) = Post(id = "p$seq", seq = seq, author = author, createdAt = at)
    private fun posts(vararg seq: Long) = seq.map { post(it) }
    private fun seqs(list: List<Post>) = list.map { it.seq }

    @Test
    fun aShortPageIsTheWholeChatSoRemovedMessagesGoAway() {
        assertEquals(listOf(5L, 3L), seqs(mergeNewest(posts(5, 4, 3, 2), posts(5, 3), newestBefore = 5, replaceAll = false, pageSize = 3)))
        assertEquals(emptyList(), seqs(mergeNewest(posts(5, 4), emptyList(), newestBefore = 5, replaceAll = false, pageSize = 3)))
    }

    @Test
    fun olderMessagesStayWhenThePageConnects() {
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), seqs(mergeNewest(posts(5, 4, 3, 2), posts(6, 5, 4), newestBefore = 5, replaceAll = false, pageSize = 3)))
    }

    @Test
    fun aHoleIsNeverLeftInTheMiddle() {
        assertEquals(listOf(20L, 19L, 18L), seqs(mergeNewest(posts(5, 4, 3), posts(20, 19, 18), newestBefore = 5, replaceAll = false, pageSize = 3)))
    }

    @Test
    fun whatWasRememberedIsReplacedOnOpening() {
        assertEquals(listOf(6L, 5L, 4L), seqs(mergeNewest(posts(5, 4, 3, 2), posts(6, 5, 4), newestBefore = 5, replaceAll = true, pageSize = 3)))
    }

    @Test
    fun aMessageSentWhileLoadingIsNotLost() {
        assertEquals(listOf(6L, 5L, 4L), seqs(mergeNewest(posts(6, 5, 4), posts(5, 4), newestBefore = 5, replaceAll = true, pageSize = 3)))
    }

    @Test
    fun messagesCloseTogetherByOnePersonAreOneGroup() {
        val minute = 60_000L
        // newest first: b at 21, a at 20, a at 2, a at 1
        val list = listOf(post(4, "b", 21 * minute), post(3, "a", 20 * minute), post(2, "a", 2 * minute), post(1, "a", 1 * minute))
        val places = list.indices.map { placeOf(list, it, day = { 0L }) }
        assertTrue(places[3].newDay && places[3].first && !places[3].last && !places[3].showTime)
        assertTrue(!places[2].first && places[2].last && places[2].showTime)
        assertTrue(places[1].first && places[1].last && !places[1].showTime)
        assertTrue(places[0].first && places[0].last && places[0].showTime)
    }

    @Test
    fun aNewDayStartsANewGroup() {
        val list = listOf(post(2, "a", 101), post(1, "a", 99))
        val day = { at: Long -> at / 100 }
        assertTrue(placeOf(list, 0, day).newDay)
        assertTrue(placeOf(list, 0, day).first)
        assertTrue(placeOf(list, 1, day).showTime)
    }

    @Test
    fun readingLeavingAndSigningOutUpdateWhatIsRemembered() {
        val cache = ChatCache()
        cache.conversations = listOf(ConversationSummary("c1", "dm", unread = true), ConversationSummary("c2", "dm", unread = true))
        cache.update("c1") { it.copy(posts = posts(1)) }
        cache.markRead("c1")
        assertFalse(cache.conversations!!.first().unread)
        assertTrue(cache.conversations!!.last().unread)
        cache.remove("c1")
        assertNull(cache.chat("c1"))
        assertEquals(listOf("c2"), cache.conversations!!.map { it.id })
        cache.update("c2") { CachedChat() }
        cache.clear()
        assertNull(cache.chat("c2"))
        assertNull(cache.conversations)
        assertFalse(cache.friendsFresh())
    }
}

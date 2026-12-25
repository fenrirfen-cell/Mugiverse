package com.nuvio.app.friends

import kotlin.test.Test
import kotlin.test.assertEquals

class FriendsBadgeTest {
    @Test
    fun onlyWhatGrewIsNews() {
        val seen = FriendsBadge(requests = 1, chats = 2, invites = 0)
        assertEquals(0, FriendsBadge(requests = 1, chats = 1).newSince(seen).total)
        assertEquals(FriendsBadge(chats = 1), FriendsBadge(requests = 0, chats = 3).newSince(seen))
        assertEquals(FriendsBadge(invites = 1), FriendsBadge(requests = 1, chats = 2, invites = 1).newSince(seen))
    }

    @Test
    fun countingIsNotReading() {
        // the app saw 3 chats, but only 1 was announced: the other 2 stay news; reading brings it down
        assertEquals(FriendsBadge(chats = 1), FriendsBadge(chats = 1).atMost(FriendsBadge(chats = 3, invites = 1)))
        assertEquals(FriendsBadge(), FriendsBadge(chats = 2).atMost(FriendsBadge()))
    }

    @Test
    fun everyMessageIsNewsOnce() {
        val first = FriendsWaiting("chat:a", 100)
        assertEquals(listOf(first), FriendsWaiting.news(listOf(first), emptySet(), 0))
        assertEquals(emptyList(), FriendsWaiting.news(listOf(first), setOf(first.mark), 0))
        // a second message in the same chat, still unread
        val second = FriendsWaiting("chat:a", 160)
        assertEquals(listOf(second), FriendsWaiting.news(listOf(second), setOf(first.mark), 0))
        // told about while the app was closed: not again when you open it
        assertEquals(emptyList(), FriendsWaiting.news(listOf(second), setOf(first.mark), 200))
    }

    @Test
    fun theNotificationSaysCountsOnly() {
        assertEquals("New message", FriendsBadge(chats = 1).notificationText)
        assertEquals("New messages in 2 chats · New friend request", FriendsBadge(requests = 1, chats = 2).notificationText)
    }
}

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
    fun theNotificationSaysCountsOnly() {
        assertEquals("New message", FriendsBadge(chats = 1).notificationText)
        assertEquals("New messages in 2 chats · New friend request", FriendsBadge(requests = 1, chats = 2).notificationText)
    }
}

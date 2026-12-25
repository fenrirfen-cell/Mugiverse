package com.mugiverse.community.share

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import com.mugiverse.community.*
import com.mugiverse.community.keys.*
import com.mugiverse.community.model.*
import com.mugiverse.community.state.*
import com.mugiverse.community.ui.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Test only: the new screens with pretend friends. */
object ShareGallery {
    private fun serve() = Thread {
        val s = java.net.ServerSocket(8099)
        while (true) runCatching {
            val c = s.accept()
            val line = c.getInputStream().bufferedReader().readLine() ?: ""
            val body = if ("/v1/friends" in line) """{"code":"ABCD","friends":[{"id":"f1","handle":"testluffy","avatar":"avatar_02"},{"id":"f2","handle":"Leo","avatar":"avatar_05"},{"id":"f3","handle":"Mia","avatar":"avatar_08"}],"incoming":[],"outgoing":[]}""" else """{"error":{"code":"none","message":"No"}}"""
            c.getOutputStream().write("HTTP/1.1 ${if ("/v1/friends" in line) "200 OK" else "404 Not Found"}\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray()); c.close()
        }
    }.apply { isDaemon = true }.start()

    private val fake = object : ScreenShareDevice {
        override val mine = MutableStateFlow<MyShare?>(null)
        override fun start(roomId: String, title: String, choice: ShareChoice, show: ShareShow?, started: () -> Unit) = Unit
        override fun stop() = Unit
        override fun react(emoji: String) = Unit
        override fun watch(roomId: String, shareId: String, name: String) = Unit
    }

    private fun controller(): CommunityController {
        serve()
        val host = object : CommunityHost {
            override val enabled = MutableStateFlow(true)
            override val serverUrl = "http://127.0.0.1:8099"
            override val localProfileKey = MutableStateFlow("p1")
            override val privateContextActive = MutableStateFlow(false)
            override suspend fun confirmedProgress(mediaKey: String): ConfirmedProgress? = null
            override suspend fun publicTitle(mediaKey: String): PublicTitle? = null
            override fun localStore(profileKey: String) = object : LocalStore { override fun get(key: String): String? = null; override fun put(key: String, value: String?) = Unit }
            override fun openTitle(mediaKey: String) = Unit
            override suspend fun turnstileToken(siteKey: String): String? = null
            override fun saveExport(fileName: String, json: String) = Unit
        }
        val c = CommunityController(host, { error("no keys") }, HttpClient(OkHttp), CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + CoroutineExceptionHandler { _, e -> android.util.Log.i("BENCH", "gallery $e") }))
        c.screenShare = fake
        c.start()
        c.chats.update("conv:1") { it.copy(info = ConversationInfo(id = "conv:1", kind = "dm", members = listOf(ConversationMember("me", "PirateKingLuffy", "avatar_03"), ConversationMember("f1", "testluffy", "avatar_02")))) }
        return c
    }

    @Composable
    fun Page(page: Int) {
        val c = remember { controller() }
        val scene = Brush.linearGradient(listOf(Color(0xFF24205A), Color(0xFF7A4B86), Color(0xFF21433F)))
        val talk = remember { c.shareTalk("conv:1", "s1").also { t ->
            listOf(ShownMessage("p1", "f1", "Watch what he does now"), ShownMessage("m1", null, "No way!"), ShownMessage("p2", "f1", "I love this part")).forEach { t.history.add(it); if (page != 2) t.shown.add(it) }
        } }
        Box(Modifier.fillMaxSize().background(scene)) {
            when (page) {
                0, 1 -> ShareWatchOverlay(
                    c, "conv:1", "s1", "testluffy", if (page == 0) WatchState.Live else WatchState.Away, if (page == 0) "We should turn back now." else "", true, true,
                    if (page == 0) listOf(ShareReaction(1, "f1", "wow")) else emptyList(), if (page == 0) "Picture 0.31 s late · sound 0.29 s\nWay 12 · wait 40 · unpack 9 · sound wait 80 ms\n1920x1080 · 24 a second · 4.1 Mbit" else null, {}, { _, _ -> }, {}, {}, {},
                )
                2 -> { fake.mine.value = MyShare("conv:1", "testluffy", "s1", 0, true, listOf("f1"), listOf(ShareReaction(1, "f1", "laugh")), true); ShareHostOverlay(c, true) { _, _ -> } }
                3 -> { fake.mine.value = MyShare("conv:1", "testluffy", "s1", 0, true); Column(Modifier.fillMaxSize().background(Color(0xFF111118)).padding(top = 40.dp)) { ShareHomeBar(c, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)); Text("Watch", color = Color.White, fontSize = 28.sp, modifier = Modifier.padding(16.dp)) } }
                4 -> PartyJoinScreen("testluffy", "avatar_02", "Star Harbor", 1, 1, PartyJoinStep.Choice("4K", "1080p", true, true) {}, { Box(it.background(scene)) }, {}, {})
                5 -> StartShareSheet("testluffy", {}, {})
                6 -> ShareShowSheet(c, ShareShow("tmdb:tv:1", "tv", "Star Harbor", 1, 1), {}, {})
                7 -> Column(Modifier.fillMaxSize().background(Color(0xFF0C1D3A)).padding(20.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    CompositionLocalProvider(LocalShareCards provides ShareCards("conv:1", "s1") { "PirateKingLuffy" }) {
                        ScreenCardView(c, TitleCard("screen", listOf(StoryIdentity(format = "tv", title = "Star Harbor")), season = 1, episode = 1, shareId = "s1", sound = true), "me", false)
                        ScreenCardView(c, TitleCard("screen", shareId = "s0", minutes = 48), "me", false)
                    }
                    ShareBanner(MyShare("conv:1", "testluffy", "s1", System.currentTimeMillis() - 60_000, true), { "testluffy" }, {}) {}
                }
            }
        }
    }
}

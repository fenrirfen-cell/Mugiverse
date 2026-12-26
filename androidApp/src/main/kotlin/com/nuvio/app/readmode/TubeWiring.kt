package com.nuvio.app.readmode

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Html
import com.nuvio.app.features.tube.TubeBridge
import com.nuvio.app.features.tube.TubeChannel
import com.nuvio.app.features.tube.TubeChannelAbout
import com.nuvio.app.features.tube.TubeChannelPage
import com.nuvio.app.features.tube.TubeComment
import com.nuvio.app.features.tube.TubeComments
import com.nuvio.app.features.tube.TubeDetails
import com.nuvio.app.features.tube.TubeNext
import com.nuvio.app.features.tube.TubeNotices
import com.nuvio.app.features.tube.TubePage
import com.nuvio.app.features.tube.TubePageActivity
import com.nuvio.app.features.tube.TubePlaylist
import com.nuvio.app.features.tube.TubePlaylistPage
import com.nuvio.app.features.tube.TubeQueue
import com.nuvio.app.features.tube.TubeResults
import com.nuvio.app.features.tube.TubeRules
import com.nuvio.app.features.tube.TubeSiteActivity
import com.nuvio.app.features.tube.TubeSkip
import com.nuvio.app.features.tube.TubeVideo
import com.nuvio.app.features.tube.TubeWatchActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * What Tube knows about YouTube: search and channel pages, read with NewPipeExtractor (GPL-3.0, already here for
 * CloudStream). It only reads lists. The video itself is played by YouTube's own player, see TubePlayer.
 */
internal object TubeWiring {
    fun install(context: Context, start: (Intent) -> Unit) {
        val app = context.applicationContext
        TubeBridge.open = { video -> TubeQueue.videos = emptyList(); start(TubeWatchActivity.intent(app, video)) }
        TubeBridge.openChannel = { c -> start(TubePageActivity.intent(app, c)) }
        TubeBridge.openPlaylist = { p -> start(TubePageActivity.intent(app, p)) }
        TubeBridge.signIn = { start(TubeSiteActivity.signIn(app)) }
        TubeBridge.signOut = { TubeSiteActivity.signOut() }
        TubeBridge.checkSignIn = { TubeSiteActivity.checkSignIn() }
        TubeBridge.mine = { what, more -> TubeSiteActivity.mine(app, what, more) }
        TubeNotices.install(app)
        TubeBridge.openList = { videos -> openList(app, videos, start) }
        TubeBridge.openSite = { page -> start(TubeSiteActivity.intent(app, page)) }
        TubeBridge.search = { words -> runInterruptible(Dispatchers.IO) { search(words) } }
        TubeBridge.channel = { url -> runInterruptible(Dispatchers.IO) { channel(url) } }
        TubeBridge.video = { id -> runInterruptible(Dispatchers.IO) { video(id) } }
        TubeBridge.details = { id -> runInterruptible(Dispatchers.IO) { details(id) } }
        TubeBridge.comments = { id -> runInterruptible(Dispatchers.IO) { comments(id) } }
        TubeBridge.moreComments = { token -> runInterruptible(Dispatchers.IO) { next(token, comments) } }
        TubeBridge.moreVideos = { token -> runInterruptible(Dispatchers.IO) { next(token, videos) } }
        TubeBridge.about = { url -> runInterruptible(Dispatchers.IO) { about(url) } }
        TubeBridge.live = { url -> runInterruptible(Dispatchers.IO) { tab(url, ChannelTabs.LIVESTREAMS) } }
        TubeBridge.playlists = { url -> runInterruptible(Dispatchers.IO) { playlists(url) } }
        TubeBridge.playlist = { url -> runInterruptible(Dispatchers.IO) { playlist(url) } }
        TubeBridge.popular = { kind -> runInterruptible(Dispatchers.IO) { popular(kind) } }
        TubeBridge.sponsors = { id -> runInterruptible(Dispatchers.IO) { sponsors(id) } }
        TubeBridge.dislikes = { id -> runInterruptible(Dispatchers.IO) { TubeNext.dislikes(read("https://returnyoutubedislikeapi.com/votes?videoId=$id")) } }
    }

    /** Where you're signed in to YouTube: in Tube, or else in your phone's browser. The YouTube app doesn't know this kind of link. */
    private fun openList(context: Context, videos: List<TubeVideo>, start: (Intent) -> Unit) {
        val day = java.text.SimpleDateFormat("MMM d", Locale.US).format(java.util.Date())
        val page = TubeRules.listPage(videos.map { it.id }, "Watched in MugiTube, $day")
        TubeSiteActivity.checkSignIn()
        if (TubeBridge.signedIn.value) { start(TubeSiteActivity.intent(context, page)); return }
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val any = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val browser = runCatching { context.packageManager.resolveActivity(any, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        // no usual browser chosen: Android asks which one
        val named = browser != null && browser != "android" && !browser.contains("resolver") && runCatching { context.startActivity(Intent(open).setPackage(browser)) }.isSuccess
        if (!named) runCatching { context.startActivity(open) }.onFailure { android.widget.Toast.makeText(context, "No browser found to open YouTube", android.widget.Toast.LENGTH_LONG).show() }
    }

    @Synchronized
    private fun ready() {
        if (NewPipe.getDownloader() != null) return
        // English, so "3 days ago" can always be read
        NewPipe.init(Fetch, Localization("en", "US"), ContentCountry(country()))
    }

    private fun country() = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"

    private fun search(words: String): TubeResults {
        ready()
        val yt = ServiceList.YouTube
        val found = SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery(words, emptyList(), "")).relatedItems
        return TubeResults(
            channels = found.filterIsInstance<ChannelInfoItem>().map { TubeChannel(it.url, it.name.orEmpty(), face(it.thumbnails)) }.distinctBy { it.key }.take(3),
            videos = videos(found, "", ""),
        )
    }

    private fun channel(url: String): TubeChannelPage {
        ready()
        val info = ChannelInfo.getInfo(ServiceList.YouTube, url)
        val c = TubeChannel(info.url, info.name.orEmpty(), face(info.avatars))
        val tab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
        val items = if (tab == null) emptyList() else ChannelTabInfo.getInfo(ServiceList.YouTube, tab).relatedItems
        return TubeChannelPage(c, videos(items, c.name, c.url))
    }

    // --- the full pages (Dec 24)

    /** How to get what comes after a list, by the code the screen has for it. The oldest are forgotten. */
    private class Rest<T> {
        private val asks = object : LinkedHashMap<String, () -> TubePage<T>>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, () -> TubePage<T>>?): Boolean = size > 200
        }

        @Synchronized fun keep(ask: () -> TubePage<T>): String = java.util.UUID.randomUUID().toString().also { asks[it] = ask }
        @Synchronized fun find(token: String): () -> TubePage<T> = asks[token] ?: throw IOException("This list is too old")
    }

    private val comments = Rest<TubeComment>()
    private val videos = Rest<TubeVideo>()

    private fun <T> next(token: String, rest: Rest<T>): TubePage<T> { ready(); return rest.find(token)() }

    /** The same question YouTube's own page asks when you open a video. */
    private fun details(id: String): TubeDetails {
        ready()
        val version = runCatching { YoutubeParsingHelper.getClientVersion() }.getOrDefault("2.20260120.01.00")
        val client = JSONObject().put("hl", "en").put("gl", country()).put("clientName", "WEB").put("clientVersion", version)
            .put("originalUrl", "https://www.youtube.com").put("platform", "DESKTOP").put("utcOffsetMinutes", 0)
        val body = JSONObject().put("context", JSONObject().put("client", client)).put("videoId", id).toString().encodeToByteArray()
        val headers = mapOf(
            "Content-Type" to listOf("application/json"), "Origin" to listOf("https://www.youtube.com"), "Referer" to listOf("https://www.youtube.com"),
            "X-YouTube-Client-Name" to listOf("1"), "X-YouTube-Client-Version" to listOf(version),
        )
        val answer = Fetch.post("https://www.youtube.com/youtubei/v1/next?prettyPrint=false", headers, body)
        if (answer.responseCode() != 200) throw IOException("YouTube ${answer.responseCode()}")
        return TubeNext.read(answer.responseBody(), System.currentTimeMillis())
    }

    private fun comments(id: String): TubeComments {
        ready()
        val url = "https://www.youtube.com/watch?v=$id"
        val info = CommentsInfo.getInfo(ServiceList.YouTube, url)
        return TubeComments(commentPage(url, info.relatedItems, info.nextPage), info.commentsCount, info.isCommentsDisabled)
    }

    private fun commentPage(url: String, items: List<CommentsInfoItem>, after: Page?): TubePage<TubeComment> {
        fun later(page: Page) = comments.keep { CommentsInfo.getMoreItems(ServiceList.YouTube, url, page).let { commentPage(url, it.items, it.nextPage) } }
        return TubePage(
            items.map { c ->
                val text = c.commentText
                TubeComment(
                    name = c.uploaderName.orEmpty(), face = face(c.uploaderAvatars),
                    text = if (text.type == Description.HTML) Html.fromHtml(text.content.orEmpty(), Html.FROM_HTML_MODE_COMPACT).toString().trim() else text.content.orEmpty().trim(),
                    date = c.textualUploadDate.orEmpty(),
                    likes = c.textualLikeCount?.trim()?.takeIf { it.isNotEmpty() && it != "0" } ?: if (c.likeCount > 0) TubeRules.short(c.likeCount.toLong()) else "",
                    replies = c.replyCount, openReplies = c.replies?.let(::later),
                )
            },
            after?.let(::later),
        )
    }

    private fun about(url: String): TubeChannelAbout {
        ready()
        val info = ChannelInfo.getInfo(ServiceList.YouTube, url)
        fun has(what: String) = info.tabs.any { what in it.contentFilters }
        return TubeChannelAbout(
            channel = TubeChannel(info.url, info.name.orEmpty(), face(info.avatars)),
            followers = if (info.subscriberCount > 0) TubeRules.short(info.subscriberCount) else "",
            banner = (info.banners.filter { it.width >= 1000 }.minByOrNull { it.width } ?: info.banners.maxByOrNull { it.width })?.url,
            live = has(ChannelTabs.LIVESTREAMS), playlists = has(ChannelTabs.PLAYLISTS), videos = tab(info, ChannelTabs.VIDEOS),
        )
    }

    private fun tab(url: String, what: String): TubePage<TubeVideo> { ready(); return tab(ChannelInfo.getInfo(ServiceList.YouTube, url), what) }

    private fun tab(info: ChannelInfo, what: String): TubePage<TubeVideo> {
        val link = info.tabs.firstOrNull { what in it.contentFilters } ?: return TubePage(emptyList())
        fun page(items: List<InfoItem>, after: Page?): TubePage<TubeVideo> = TubePage(
            videos(items, info.name.orEmpty(), info.url),
            after?.let { videos.keep { ChannelTabInfo.getMoreItems(ServiceList.YouTube, link, it).let { m -> page(m.items, m.nextPage) } } },
        )
        return ChannelTabInfo.getInfo(ServiceList.YouTube, link).let { page(it.relatedItems, it.nextPage) }
    }

    private fun playlists(url: String): List<TubePlaylist> {
        ready()
        val info = ChannelInfo.getInfo(ServiceList.YouTube, url)
        val link = info.tabs.firstOrNull { ChannelTabs.PLAYLISTS in it.contentFilters } ?: return emptyList()
        return ChannelTabInfo.getInfo(ServiceList.YouTube, link).relatedItems.filterIsInstance<PlaylistInfoItem>()
            .map { TubePlaylist(it.url, it.name.orEmpty(), info.name.orEmpty(), it.streamCount.coerceAtLeast(0), picture(it.thumbnails)) }.distinctBy { it.url }
    }

    private fun playlist(url: String): TubePlaylistPage {
        ready()
        val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
        fun page(items: List<InfoItem>, after: Page?): TubePage<TubeVideo> = TubePage(
            videos(items, "", ""),
            after?.let { videos.keep { PlaylistInfo.getMoreItems(ServiceList.YouTube, url, it).let { m -> page(m.items, m.nextPage) } } },
        )
        return TubePlaylistPage(TubePlaylist(url, info.name.orEmpty(), info.uploaderName.orEmpty(), info.streamCount.coerceAtLeast(0), picture(info.thumbnails)), page(info.relatedItems, info.nextPage))
    }

    private fun popular(kind: String): List<TubeVideo> {
        ready()
        val chart = runCatching {
            val e = ServiceList.YouTube.kioskList.getExtractorById(if (kind == "music") "trending_music" else "trending_gaming", null)
            e.fetchPage()
            videos(KioskInfo.getInfo(e).relatedItems, "", "")
        }.getOrDefault(emptyList())
        if (chart.isNotEmpty()) TubeBridge.charts += kind else TubeBridge.charts -= kind
        // YouTube takes these charts away in some countries, or for a while
        return chart.ifEmpty { search(if (kind == "music") "official music video" else "gaming").videos }
    }

    /** SponsorBlock only hears the first four letters of a code, which many videos share. */
    private fun sponsors(id: String): List<TubeSkip> {
        val code = java.security.MessageDigest.getInstance("SHA-256").digest(id.encodeToByteArray()).joinToString("") { "%02x".format(it) }.take(4)
        val ask = URLEncoder.encode("[\"sponsor\"]", "UTF-8")
        val answer = Fetch.execute(Request.newBuilder().get("https://sponsor.ajay.app/api/skipSegments/$code?categories=$ask").build())
        return if (answer.responseCode() == 200) TubeNext.sponsors(answer.responseBody(), id) else emptyList()
    }

    private fun read(url: String): String {
        val answer = Fetch.execute(Request.newBuilder().get(url).build())
        if (answer.responseCode() != 200) throw IOException("${answer.responseCode()}")
        return answer.responseBody()
    }

    private fun picture(images: List<Image>): String? = (images.filter { it.width >= 300 }.minByOrNull { it.width } ?: images.maxByOrNull { it.width })?.url

    /** From YouTube's own description of a link (oEmbed): its title and channel. */
    private fun video(id: String): TubeVideo {
        val link = URLEncoder.encode("https://www.youtube.com/watch?v=$id", "UTF-8")
        val answer = Fetch.execute(Request.newBuilder().get("https://www.youtube.com/oembed?format=json&url=$link").build())
        // the video's own page knows whether it's only for paying members, also when the description is refused
        val around = runCatching { details(id) }.getOrNull()
        if (answer.responseCode() != 200) {
            val c = around?.channel
            if (around == null || around.title.isEmpty()) throw IOException("oEmbed ${answer.responseCode()}")
            return TubeVideo(id, around.title, c?.name.orEmpty(), c?.url.orEmpty(), face = c?.image, members = around.members == true)
        }
        val o = JSONObject(answer.responseBody())
        val page = o.optString("author_url")
        // the channel's lasting address, so Follow and "Following" know it again
        val channel = runCatching { ready(); ChannelInfo.getInfo(ServiceList.YouTube, page).url }.getOrDefault(page)
        return TubeVideo(id, o.optString("title"), o.optString("author_name"), channel, members = around?.members == true)
    }

    private fun videos(items: List<InfoItem>, channel: String, channelUrl: String): List<TubeVideo> =
        // Shorts have a world of their own
        items.filterIsInstance<StreamInfoItem>().filterNot { it.isShortFormContent }.mapNotNull { i ->
            val id = TubeRules.videoId(i.url) ?: return@mapNotNull null
            TubeVideo(
                id = id, title = i.name.orEmpty(),
                channel = i.uploaderName?.takeIf { it.isNotBlank() } ?: channel,
                channelUrl = i.uploaderUrl?.takeIf { it.isNotBlank() } ?: channelUrl,
                seconds = i.duration.coerceAtLeast(0),
                // the reader doesn't know YouTube's short way ("3d ago") everywhere
                at = runCatching { i.uploadDate?.instant?.toEpochMilli() }.getOrNull() ?: TubeRules.whenWas(i.textualUploadDate.orEmpty(), System.currentTimeMillis()),
                face = face(i.uploaderAvatars), views = if (i.viewCount > 0) TubeRules.short(i.viewCount) + " views" else "",
                members = i.contentAvailability == ContentAvailability.MEMBERSHIP,
            )
        }.distinctBy { it.id }

    /** Sharp enough for a small circle, without loading the largest. */
    private fun face(images: List<Image>): String? =
        (images.filter { it.height >= 120 }.minByOrNull { it.height } ?: images.maxByOrNull { it.height })?.url

    private object Fetch : Downloader() {
        override fun execute(request: Request): Response {
            val c = URL(request.url()).openConnection() as HttpURLConnection
            try {
                c.requestMethod = request.httpMethod()
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
                request.headers().forEach { (name, values) ->
                    values.forEachIndexed { i, v -> if (i == 0) c.setRequestProperty(name, v) else c.addRequestProperty(name, v) }
                }
                request.dataToSend()?.let { body ->
                    c.doOutput = true
                    c.setFixedLengthStreamingMode(body.size)
                    c.outputStream.use { it.write(body) }
                }
                val code = c.responseCode
                if (code == 429) throw ReCaptchaException("YouTube asks for a pause", request.url())
                val text = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                val headers = c.headerFields.filterKeys { it != null }
                return Response(code, c.responseMessage.orEmpty(), headers, text, c.url.toString())
            } finally {
                c.disconnect()
            }
        }
    }
}

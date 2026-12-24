package com.nuvio.app.readmode

import android.content.Context
import android.content.Intent
import com.nuvio.app.features.tube.TubeBridge
import com.nuvio.app.features.tube.TubeChannel
import com.nuvio.app.features.tube.TubeChannelPage
import com.nuvio.app.features.tube.TubeResults
import com.nuvio.app.features.tube.TubeRules
import com.nuvio.app.features.tube.TubeVideo
import com.nuvio.app.features.tube.TubeWatchActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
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
        TubeBridge.open = { video -> start(TubeWatchActivity.intent(app, video)) }
        TubeBridge.search = { words -> runInterruptible(Dispatchers.IO) { search(words) } }
        TubeBridge.channel = { url -> runInterruptible(Dispatchers.IO) { channel(url) } }
        TubeBridge.video = { id -> runInterruptible(Dispatchers.IO) { video(id) } }
    }

    @Synchronized
    private fun ready() {
        if (NewPipe.getDownloader() != null) return
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        // English, so "3 days ago" can always be read
        NewPipe.init(Fetch, Localization("en", "US"), ContentCountry(country))
    }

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

    /** From YouTube's own description of a link (oEmbed): its title and channel. */
    private fun video(id: String): TubeVideo {
        val link = URLEncoder.encode("https://www.youtube.com/watch?v=$id", "UTF-8")
        val answer = Fetch.execute(Request.newBuilder().get("https://www.youtube.com/oembed?format=json&url=$link").build())
        if (answer.responseCode() != 200) throw IOException("oEmbed ${answer.responseCode()}")
        val o = JSONObject(answer.responseBody())
        val page = o.optString("author_url")
        // the channel's lasting address, so Follow and "Following" know it again
        val channel = runCatching { ready(); ChannelInfo.getInfo(ServiceList.YouTube, page).url }.getOrDefault(page)
        return TubeVideo(id, o.optString("title"), o.optString("author_name"), channel)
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
                at = runCatching { i.uploadDate?.instant?.toEpochMilli() }.getOrNull() ?: 0,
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

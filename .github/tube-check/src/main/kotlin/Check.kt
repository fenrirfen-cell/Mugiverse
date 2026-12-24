import com.nuvio.app.features.tube.TubeNext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList.YouTube
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

// Asks YouTube the same things Tube does, about a video and a channel that have been there for years.
private const val VIDEO = "dQw4w9WgXcQ"
private const val CHANNEL = "https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw"

/** YouTube answered, but not with what Tube needs. */
private class Broken(what: String) : Exception(what)

/** No answer, or not for this computer: that says nothing about Tube. */
private class NoAnswer(what: String) : Exception(what)

private fun need(ok: Boolean, what: String) { if (!ok) throw Broken(what) }

private object Fetch : Downloader() {
    override fun execute(request: Request): Response {
        val c = URI(request.url()).toURL().openConnection() as HttpURLConnection
        c.requestMethod = request.httpMethod()
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
        request.headers().forEach { (name, values) -> values.forEachIndexed { i, v -> if (i == 0) c.setRequestProperty(name, v) else c.addRequestProperty(name, v) } }
        request.dataToSend()?.let { body -> c.doOutput = true; c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        if (code == 429 || code == 403 || code >= 500) throw IOException("answer $code")
        val text = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        return Response(code, c.responseMessage.orEmpty(), c.headerFields.filterKeys { it != null }, text, c.url.toString())
    }
}

private fun read(url: String): String = Fetch.execute(Request.newBuilder().get(url).build()).let { need(it.responseCode() == 200, "answer ${it.responseCode()}"); it.responseBody() }

private fun page(): String {
    val version = runCatching { YoutubeParsingHelper.getClientVersion() }.getOrDefault("2.20260120.01.00")
    val body = buildJsonObject {
        putJsonObject("context") { putJsonObject("client") {
            put("hl", "en"); put("gl", "US"); put("clientName", "WEB"); put("clientVersion", version)
            put("originalUrl", "https://www.youtube.com"); put("platform", "DESKTOP"); put("utcOffsetMinutes", 0)
        } }
        put("videoId", VIDEO)
    }.toString().encodeToByteArray()
    val headers = mapOf(
        "Content-Type" to listOf("application/json"), "Origin" to listOf("https://www.youtube.com"), "Referer" to listOf("https://www.youtube.com"),
        "X-YouTube-Client-Name" to listOf("1"), "X-YouTube-Client-Version" to listOf(version),
    )
    val answer = Fetch.post("https://www.youtube.com/youtubei/v1/next?prettyPrint=false", headers, body)
    need(answer.responseCode() == 200, "answer ${answer.responseCode()}")
    return answer.responseBody()
}

private fun search(only: List<String>) = SearchInfo.getInfo(YouTube, YouTube.searchQHFactory.fromQuery("rick astley", only, "")).relatedItems
private fun details() = TubeNext.read(page(), System.currentTimeMillis())
private val channel by lazy { ChannelInfo.getInfo(YouTube, CHANNEL) }
private fun tab(what: String) = channel.tabs.firstOrNull { what in it.contentFilters }?.let { ChannelTabInfo.getInfo(YouTube, it).relatedItems } ?: throw Broken("the tab is missing")

private val checks: List<Pair<String, () -> Unit>> = listOf(
    "Search" to { need(search(emptyList()).any { it is StreamInfoItem }, "no videos") },
    // asked for channels only: in an ordinary search YouTube sometimes leaves the channel out
    "Channels in search" to { need(search(listOf("channels")).any { it is ChannelInfoItem && it.name.isNotBlank() }, "none") },
    "Up next" to {
        val next = details().related
        need(next.size >= 5, "only ${next.size} videos")
        need(next.count { it.channel.isNotEmpty() && it.seconds > 0 } >= 3, "no channel names or lengths")
    },
    "Views, likes and description" to {
        val d = details()
        val gone = listOfNotNull("title".takeIf { d.title.isEmpty() }, "views".takeIf { d.views.isEmpty() }, "likes".takeIf { d.likes.isEmpty() },
            "description".takeIf { d.description.isEmpty() }, "channel".takeIf { d.channel == null }, "followers".takeIf { d.followers.isEmpty() })
        need(gone.isEmpty(), "missing: ${gone.joinToString()}")
    },
    "Comments" to {
        val c = CommentsInfo.getInfo(YouTube, "https://www.youtube.com/watch?v=$VIDEO")
        need(c.relatedItems.isNotEmpty(), "none")
        need(c.relatedItems.any { !it.commentText?.content.isNullOrBlank() && !it.uploaderName.isNullOrBlank() }, "no text or names")
    },
    "Channel page" to { need(channel.name.isNotBlank(), "no name"); need(tab(ChannelTabs.VIDEOS).any { it is StreamInfoItem }, "no videos") },
    "Playlists" to {
        val list = tab(ChannelTabs.PLAYLISTS).filterIsInstance<PlaylistInfoItem>().firstOrNull() ?: throw Broken("none")
        need(PlaylistInfo.getInfo(YouTube, list.url).relatedItems.isNotEmpty(), "a playlist without videos")
    },
    "The player" to { need("www-widgetapi" in read("https://www.youtube.com/iframe_api"), "looks different") },
    "Skip sponsors" to {
        val code = java.security.MessageDigest.getInstance("SHA-256").digest(VIDEO.encodeToByteArray()).joinToString("") { "%02x".format(it) }.take(4)
        val answer = read("https://sponsor.ajay.app/api/skipSegments/$code?categories=%5B%22sponsor%22%5D")
        need(listOf("videoID", "segments", "segment", "actionType", "category").all { "\"$it\"" in answer }, "looks different")
    },
    "Dislike count" to { need(TubeNext.dislikes(read("https://returnyoutubedislikeapi.com/votes?videoId=$VIDEO")) != null, "no number") },
)

private fun run(check: () -> Unit) = try {
    check()
} catch (e: Exception) {
    val all = generateSequence<Throwable>(e) { it.cause }.take(8).toList()
    throw when {
        e is Broken -> e
        all.any { it is IOException && it !is ReCaptchaException || it is ReCaptchaException } -> NoAnswer(all.last().message ?: "no answer")
        else -> Broken("${e.javaClass.simpleName}: ${e.message.orEmpty().take(200)}")
    }
}

fun main(args: Array<String>) {
    NewPipe.init(Fetch, Localization("en", "US"), ContentCountry("US"))
    val broken = mutableListOf<String>()
    var silent = 0
    val lines = checks.map { (name, check) ->
        var line = ""
        // three times, so a hiccup isn't called a break
        for (turn in 1..3) {
            try {
                run(check)
                line = "- ✅ $name"
                break
            } catch (e: Broken) {
                line = "- ❌ $name: ${e.message}"
            } catch (e: NoAnswer) {
                line = "- ❔ $name: no answer (${e.message})"
            }
            if (turn < 3) Thread.sleep(20_000)
        }
        if (line.startsWith("- ❌")) broken += name
        if (line.startsWith("- ❔")) silent++
        println(line)
        line
    }
    File(args[0]).writeText(lines.joinToString("\n") + "\n")
    File(args[1]).writeText("broken=${broken.joinToString(", ")}\nsilent=$silent\n")
}

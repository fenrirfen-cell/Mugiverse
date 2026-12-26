package com.nuvio.app.features.tube

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class TubeChapter(val at: Long, val title: String, val image: String? = null)

/** A part someone was paid for, in seconds. */
data class TubeSkip(val from: Double, val to: Double)

/** Everything around a video: what's under it on YouTube's own page. */
data class TubeDetails(
    val title: String = "",
    val views: String = "",
    val date: String = "",
    val likes: String = "",
    val description: String = "",
    val channel: TubeChannel? = null,
    val followers: String = "",
    val chapters: List<TubeChapter> = emptyList(),
    val related: List<TubeVideo> = emptyList(),
    /** Only for paying members of the channel; null = the page didn't say. */
    val members: Boolean? = null,
)

data class TubePage<T>(val items: List<T>, /** Asks for what comes after these; null = that's all. */ val more: String? = null)

data class TubeComment(val name: String, val face: String?, val text: String, val date: String, val likes: String, val replies: Int = 0, val openReplies: String? = null)

data class TubeComments(val page: TubePage<TubeComment>, val count: Int = -1, val off: Boolean = false)

@Serializable
data class TubePlaylist(val url: String, val name: String, val channel: String = "", val count: Long = 0, val image: String? = null)

data class TubePlaylistPage(val list: TubePlaylist, val videos: TubePage<TubeVideo>)

data class TubeChannelAbout(val channel: TubeChannel, val followers: String, val banner: String?, val live: Boolean, val playlists: Boolean, val videos: TubePage<TubeVideo>)

/**
 * Reads the answer YouTube gives its own page for "what goes around this video". Every part is looked up on its own, so
 * when YouTube moves one of them only that one goes missing.
 */
object TubeNext {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val channelId = Regex("UC[A-Za-z0-9_-]{22}")
    private val length = Regex("(?:\\d+:)?\\d{1,2}:\\d{2}")

    fun read(answer: String, now: Long): TubeDetails {
        val root = json.parseToJsonElement(answer)
        val page = root["contents"]["twoColumnWatchNextResults"]
        val first = page["results"].find("videoPrimaryInfoRenderer")
        val second = page["results"].find("videoSecondaryInfoRenderer")
        val owner = second["owner"]["videoOwnerRenderer"]
        val ownerId = owner["title"].find("browseId").text() ?: owner["navigationEndpoint"].find("browseId").text()
        return TubeDetails(
            title = first["title"].words(),
            views = first["viewCount"].find("shortViewCount").words().ifEmpty { first["viewCount"].find("viewCount").words() },
            date = first["relativeDateText"].words().ifEmpty { first["dateText"].words() },
            likes = first.find("likeButtonViewModel").find("title").text()?.takeIf { t -> t.any { it.isDigit() } }.orEmpty(),
            description = second["attributedDescription"]["content"].text() ?: second["description"].words(),
            channel = ownerId?.let { TubeChannel("https://www.youtube.com/channel/$it", owner["title"].words(), owner["thumbnail"].pictures().lastOrNull()) }?.takeIf { it.name.isNotBlank() },
            followers = owner["subscriberCountText"].words().substringBefore(' '),
            chapters = chapters(root["engagementPanels"]),
            related = related(page["secondaryResults"], now),
            members = if (first == null) null else first["badges"].forMembers(),
        )
    }

    private fun chapters(panels: JsonElement?): List<TubeChapter> {
        val all = (panels as? JsonArray).orEmpty().map { it["engagementPanelSectionListRenderer"] }
        // the ones the maker wrote come before the ones YouTube guessed
        val panel = all.firstOrNull { it["targetId"].text() == "engagement-panel-macro-markers-description-chapters" }
            ?: all.firstOrNull { it["targetId"].text() == "engagement-panel-macro-markers-auto-chapters" }
        return panel.all("macroMarkersListItemRenderer").mapNotNull { m ->
            val at = m["onTap"].find("startTimeSeconds").text()?.toLongOrNull() ?: return@mapNotNull null
            TubeChapter(at, m["title"].words().ifEmpty { return@mapNotNull null }, m["thumbnail"].pictures().firstOrNull())
        }.distinctBy { it.at }.sortedBy { it.at }
    }

    private fun related(side: JsonElement?, now: Long): List<TubeVideo> = side.all("lockupViewModel").mapNotNull { lockup(it, now) }.distinctBy { it.id }

    /** The newer way YouTube writes a video in a list. In its history the channel and the views share one line. */
    private fun lockup(l: JsonElement?, now: Long): TubeVideo? {
        if (l["contentType"].text() != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = l["contentId"].text()?.takeIf(TubeRules::isVideoId) ?: return null
        val meta = l["metadata"]["lockupMetadataViewModel"]
        val rows = (meta["metadata"].find("metadataRows") as? JsonArray).orEmpty()
            .map { r -> r.all("text").mapNotNull { it["content"].text() }.flatMap { it.split(" \u2022 ") }.map { it.trim() }.filter { it.isNotEmpty() } }.filter { it.isNotEmpty() }
        val facts = rows.firstOrNull().orEmpty().drop(1) + rows.drop(1).flatten()
        val channel = meta["image"].all("browseId").firstNotNullOfOrNull { b -> b.text()?.takeIf { it.startsWith("UC") } }
        return TubeVideo(
            id = id,
            title = meta["title"]["content"].text() ?: return null,
            channel = rows.firstOrNull()?.firstOrNull().orEmpty(),
            channelUrl = channel?.let { "https://www.youtube.com/channel/$it" }.orEmpty(),
            seconds = l["contentImage"].all("text").firstNotNullOfOrNull { t -> t.text()?.takeIf(length::matches) }?.let(TubeRules::seconds) ?: 0,
            at = facts.firstOrNull { it.endsWith(" ago") }?.let { TubeRules.whenWas(it, now) } ?: 0,
            face = meta["image"].find("avatarViewModel").pictures().lastOrNull(),
            views = facts.firstOrNull { f -> f.any { it.isDigit() } && !f.endsWith(" ago") }.orEmpty(),
            members = meta["metadata"].all("badges").any { it.forMembers() },
        )
    }

    /** The older way, which YouTube's mobile pages still use in several kinds. */
    private fun older(v: JsonElement?, now: Long): TubeVideo? {
        val id = v["videoId"].text()?.takeIf(TubeRules::isVideoId) ?: return null
        val by = listOf("longBylineText", "ownerText", "shortBylineText").firstNotNullOfOrNull { k -> v[k]?.takeIf { it.words().isNotEmpty() } }
        val channel = (by.all("browseId") + v["channelThumbnail"].all("browseId") + v["channelThumbnailSupportedRenderers"].all("browseId")).firstNotNullOfOrNull { b -> b.text()?.takeIf { it.startsWith("UC") } }
        return TubeVideo(
            id = id,
            title = v["headline"].words().ifEmpty { v["title"].words() }.ifEmpty { return null },
            channel = by.words().trim(),
            channelUrl = channel?.let { "https://www.youtube.com/channel/$it" }.orEmpty(),
            seconds = v["lengthText"].words().trim().takeIf(length::matches)?.let(TubeRules::seconds) ?: 0,
            at = TubeRules.whenWas(v["publishedTimeText"].words(), now),
            face = (v["channelThumbnail"] ?: v["channelThumbnailSupportedRenderers"]).pictures().lastOrNull(),
            views = v["shortViewCountText"].words().ifEmpty { v["viewCountText"].words() }.takeIf { t -> t.any { it.isDigit() } }.orEmpty().let(TubeRules::shortViews),
            members = v["badges"].forMembers(),
        )
    }

    /** What [TubeMine.SCRIPT] picked out of your own YouTube pages: headings and videos in their order. */
    fun mine(answer: String, now: Long): TubeMinePage {
        val root = json.parseToJsonElement(answer)
        var day = ""
        val rows = mutableListOf<TubeMineRow>()
        val channels = mutableListOf<TubeChannel>()
        for (e in (root["rows"] as? JsonArray).orEmpty()) {
            e["h"].text()?.let { day = it.trim() }
            val channel = (e["c"] ?: e["l"])?.let(::followed)
            if (channel != null) {
                channels += channel
                continue
            }
            val l = e["l"]
            val video = (if (l != null) lockup(l, now) else older(e["v"], now)) ?: continue
            val part = listOf("startPercent", "percentDurationWatched").firstNotNullOfOrNull { k -> (l ?: e["v"]).find(k).text()?.toFloatOrNull() } ?: 0f
            rows += TubeMineRow(day, video, (part / 100f).coerceIn(0f, 1f))
        }
        return TubeMinePage(rows.distinctBy { it.day + it.video.id }, root["more"].text()?.takeIf { it.isNotEmpty() }, root["signedIn"].text() != "false", channels.distinctBy { it.key })
    }

    /** A channel in the list of the ones you follow; YouTube writes it in several ways. */
    private fun followed(c: JsonElement): TubeChannel? {
        val title = c["metadata"]["lockupMetadataViewModel"]["title"]
        val id = listOf(c["channelId"], c["contentId"], c["navigationEndpoint"].find("browseId")).firstNotNullOfOrNull { i -> i.text()?.takeIf(channelId::matches) } ?: return null
        val name = listOf(c["title"], c["displayName"], title).firstNotNullOfOrNull { t -> (t.text() ?: t.words()).trim().takeIf { it.isNotEmpty() } } ?: return null
        val picture = listOf(c["thumbnail"], c["contentImage"], c["metadata"], c).firstNotNullOfOrNull { it.pictures().lastOrNull() }
        return TubeChannel("https://www.youtube.com/channel/$id", name, picture)
    }

    private val told = Regex("^(.{1,120}?) (?:just )?(uploaded|is live|is now live|went live|is streaming|started a live ?stream|started streaming|premiered|is premiering|posted a (?:new )?(?:video|short))(?: now)?\\b[:\\s-]*(.*)$", RegexOption.IGNORE_CASE)
    private val advice = Regex("^(recommended|for you|based on|because you|check out|don't miss|watch again|continue watching|popular|trending)\\b", RegexOption.IGNORE_CASE)

    /** What [TubeAlerts.SCRIPT] found behind the bell. Only videos and live: not comments, posts or YouTube's own tips. */
    fun alerts(answer: String, now: Long): TubeAlertList {
        val root = json.parseToJsonElement(answer)
        val items = (root["alerts"] as? JsonArray).orEmpty().mapNotNull { n ->
            if (n.find("linkedCommentId") != null || n.find("getCommentsFromInboxCommand") != null) return@mapNotNull null
            val id = (n["navigationEndpoint"].find("videoId") ?: n.find("watchEndpoint").find("videoId") ?: n.find("videoId")).text()?.takeIf(TubeRules::isVideoId) ?: return@mapNotNull null
            val text = listOf("shortMessage", "title", "headline", "longMessage").firstNotNullOfOrNull { k -> n.find(k)?.let { (it.text() ?: it.words()).trim() }?.takeIf { it.isNotEmpty() } } ?: return@mapNotNull null
            val said = text.dropWhile { !it.isLetterOrDigit() && it != '"' }.replace('\n', ' ')
            if (advice.containsMatchIn(said)) return@mapNotNull null
            val m = told.find(said)
            val live = m != null && listOf("live", "stream").any { it in m.groupValues[2].lowercase() }
            val channel = m?.groupValues?.get(1) ?: said.substringBefore(": ", "").takeIf { it.length in 1..60 }.orEmpty()
            val title = (if (m != null) m.groupValues[3] else said.substringAfter(": ")).trim().trim('"').ifEmpty { said }
            val sent = (n["sentTimeText"] ?: n.find("sentTimeText") ?: n.find("timestamp")).let { it.text() ?: it.words() }
            val at = TubeRules.whenWas(sent, now)
            TubeAlert(TubeVideo(id, title, channel.trim(), at = at), live, at)
        }
        return TubeAlertList(items.distinctBy { it.video.id }, root["signedIn"].text() != "false")
    }

    /** SponsorBlock's answer for the first letters of a code: many videos, one of them ours. */
    fun sponsors(answer: String, videoId: String): List<TubeSkip> =
        (json.parseToJsonElement(answer) as? JsonArray).orEmpty().filter { it["videoID"].text() == videoId }
            .flatMap { (it["segments"] as? JsonArray).orEmpty() }
            .filter { it["actionType"].text() == "skip" && it["category"].text() == "sponsor" }
            .mapNotNull { s ->
                val part = (s["segment"] as? JsonArray)?.mapNotNull { it.text()?.toDoubleOrNull() }
                if (part?.size == 2 && part[1] - part[0] >= 2) TubeSkip(part[0], part[1]) else null
            }.sortedBy { it.from }

    fun dislikes(answer: String): Long? = json.parseToJsonElement(answer)["dislikes"].text()?.toDoubleOrNull()?.toLong()?.takeIf { it >= 0 }

    // --- looking things up

    private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

    /** The first [key] anywhere inside. */
    private fun JsonElement?.find(key: String): JsonElement? {
        when (this) {
            is JsonObject -> {
                this.get(key)?.let { return it }
                for (v in values) v.find(key)?.let { return it }
            }
            is JsonArray -> for (v in this) v.find(key)?.let { return it }
            else -> Unit
        }
        return null
    }

    private fun JsonElement?.all(key: String, into: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
        when (this) {
            is JsonObject -> for ((k, v) in this) if (k == key) into += v else v.all(key, into)
            is JsonArray -> for (v in this) v.all(key, into)
            else -> Unit
        }
        return into
    }

    /** These badges say "Members only", or "Members first": the same kind, open to everyone later. The words count too, for when YouTube renames the kind. */
    private fun JsonElement?.forMembers(): Boolean =
        (all("badgeStyle") + all("style")).any { it.text().orEmpty().endsWith("MEMBERS_ONLY") } ||
            (all("badgeText") + all("label")).any { it.text()?.trim()?.lowercase() in setOf("members only", "members first") }

    /** YouTube writes text as "simpleText", or in pieces. */
    private fun JsonElement?.words(): String =
        this["simpleText"].text() ?: (this["runs"] as? JsonArray)?.joinToString("") { it["text"].text().orEmpty() } ?: this["content"].text().orEmpty()

    private fun JsonElement?.pictures(): List<String> =
        ((find("thumbnails") ?: find("sources")) as? JsonArray).orEmpty().mapNotNull { it["url"].text() }.map { if (it.startsWith("//")) "https:$it" else it }

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList<JsonElement>()
}

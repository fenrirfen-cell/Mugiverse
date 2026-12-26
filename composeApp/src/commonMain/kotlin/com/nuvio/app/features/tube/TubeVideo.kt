package com.nuvio.app.features.tube

import kotlinx.serialization.Serializable

@Serializable
data class TubeChannel(val url: String, val name: String, val image: String? = null) {
    val key: String get() = TubeRules.channelKey(url)
}

@Serializable
data class TubeVideo(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelUrl: String = "",
    /** 0 = not known yet, or live. */
    val seconds: Long = 0,
    /** When it came out, as well as YouTube tells ("3 days ago"); 0 = not known. */
    val at: Long = 0,
    /** The channel's picture and "1.2M views", when the list it came from says so. */
    val face: String? = null,
    val views: String = "",
    /** Only for people who pay for this channel's membership (also when members just get it earlier). */
    val members: Boolean = false,
) {
    val picture: String get() = TubeRules.picture(id)
    /** For large cards. Older videos don't have it. */
    val sharp: String get() = "https://i.ytimg.com/vi/$id/hq720.jpg"
    /** Small and without black edges: only for its colors. */
    val tint: String get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
    fun isFrom(c: TubeChannel): Boolean = channelUrl.isNotEmpty() && TubeRules.channelKey(channelUrl) == c.key
}

/** Without the ones for paying members, when you don't want to see those. */
fun List<TubeVideo>.unlocked(hide: Boolean): List<TubeVideo> = if (hide) filterNot { it.members } else this

/** A video on one of your own YouTube pages. [part] = how much of it YouTube says you saw. */
data class TubeMineRow(val day: String, val video: TubeVideo, val part: Float = 0f)

data class TubeMinePage(val rows: List<TubeMineRow>, val more: String? = null, val signedIn: Boolean = true, /** On the page of the channels you follow. */ val channels: List<TubeChannel> = emptyList())

/** One line of the list behind the bell on YouTube that is about a video. [at] = when, 0 = not known. */
data class TubeAlert(val video: TubeVideo, val live: Boolean = false, val at: Long = 0)

data class TubeAlertList(val items: List<TubeAlert>, val signedIn: Boolean = true)

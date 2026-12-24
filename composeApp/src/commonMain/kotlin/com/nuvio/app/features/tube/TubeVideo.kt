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
) {
    val picture: String get() = TubeRules.picture(id)
    fun isFrom(c: TubeChannel): Boolean = channelUrl.isNotEmpty() && TubeRules.channelKey(channelUrl) == c.key
}

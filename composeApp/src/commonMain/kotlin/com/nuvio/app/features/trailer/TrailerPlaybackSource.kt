package com.nuvio.app.features.trailer

data class TrailerPlaybackSource(
    val videoUrl: String,
    val audioUrl: String? = null,
    /** Lines of the picture (1080 = Full HD); 0 when unknown. */
    val height: Int = 0,
)

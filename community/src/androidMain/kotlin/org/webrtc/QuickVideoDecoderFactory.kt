package org.webrtc

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaCrypto
import android.media.MediaFormat
import android.os.Build
import android.view.Surface

/**
 * Shows every picture as soon as it can. Many phones' video chips keep some pictures back to sort them (Samsung's up to
 * ten), although a live picture never needs sorting; asked for low delay, they don't. In this package because the library
 * keeps its decoder to itself; anything that doesn't work out here falls back to the library's usual way.
 */
class QuickVideoDecoderFactory(private val egl: EglBase.Context) : VideoDecoderFactory {
    private val usual = DefaultVideoDecoderFactory(egl)

    override fun getSupportedCodecs(): Array<VideoCodecInfo> = usual.supportedCodecs

    override fun createDecoder(info: VideoCodecInfo): VideoDecoder? {
        val quick = if (info.name.equals("H264", ignoreCase = true)) runCatching { quick(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull() else null
        return quick ?: usual.createDecoder(info)
    }

    private fun quick(mime: String): VideoDecoder? {
        val codec = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { !it.isEncoder && hardware(it) && it.supportedTypes.any { t -> t.equals(mime, ignoreCase = true) } } ?: return null
        val color = MediaCodecUtils.selectColorFormat(MediaCodecUtils.DECODER_COLOR_FORMATS, codec.getCapabilitiesForType(mime)) ?: return null
        val wrappers = MediaCodecWrapperFactoryImpl()
        return AndroidVideoDecoder({ name -> Quick(wrappers.createByCodecName(name)) }, codec.name, VideoCodecMimeType.H264, color, egl)
    }

    private fun hardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")

    private class Quick(private val codec: MediaCodecWrapper) : MediaCodecWrapper by codec {
        override fun configure(format: MediaFormat, surface: Surface?, crypto: MediaCrypto?, flags: Int) {
            // what a chip doesn't know it leaves alone
            if (Build.VERSION.SDK_INT >= 30) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            format.setInteger("vendor.rtc-ext-dec-low-latency.enable", 1) // Samsung
            format.setInteger("vendor.qti-ext-dec-low-latency.enable", 1) // Qualcomm
            format.setInteger("vdec-lowlatency", 1) // MediaTek
            format.setInteger(MediaFormat.KEY_PRIORITY, 0)
            codec.configure(format, surface, crypto, flags)
        }
    }
}

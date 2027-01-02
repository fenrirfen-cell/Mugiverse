package com.nuvio.app.features.trailer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InAppYouTubeExtractorSingleUrlTest {

    private val extractor = InAppYouTubeExtractor()

    @Test
    fun `single url mode uses the master playlist, not the best variant`() {
        val manifest = ManifestCandidate(
            client = "ios",
            priority = 2,
            manifestUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/index.m3u8",
            selectedVariantUrl = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/137/index.m3u8",
            height = 1080,
            bandwidth = 4_000_000,
        )

        assertEquals(manifest.manifestUrl, extractor.selectSingleUrlManifest(manifest))
    }

    @Test
    fun `single url mode has no manifest when there is none or it is blank`() {
        assertNull(extractor.selectSingleUrlManifest(null))
        val blank = ManifestCandidate(
            client = "ios",
            priority = 2,
            manifestUrl = "  ",
            selectedVariantUrl = "https://example.com/variant.m3u8",
            height = 720,
            bandwidth = 1,
        )
        assertNull(extractor.selectSingleUrlManifest(blank))
    }

    @Test
    fun `blank input resolves to nothing without a network call`() = kotlinx.coroutines.test.runTest {
        assertNull(extractor.extractSingleUrl(""))
        assertNull(extractor.extractSingleUrl("   "))
        assertNull(TrailerPlaybackResolver.resolveSingleUrlFromYouTubeUrl(""))
    }

    private fun video(client: String, height: Int) =
        StreamCandidate(client = client, priority = 0, url = "$client-$height", score = height.toDouble(), hasN = false, height = height, fps = 30, ext = "mp4")

    @Test
    fun `a small picture from the usual client loses to a sharp one`() {
        assertEquals("ios-1080", extractor.pickSharpVideo(listOf(video("visionos", 360), video("ios", 1080)), "visionos")?.url)
        assertEquals("visionos-720", extractor.pickSharpVideo(listOf(video("visionos", 720), video("ios", 1080)), "visionos")?.url)
        assertEquals("visionos-1440", extractor.pickSharpVideo(listOf(video("visionos", 2160), video("visionos", 1440)), "visionos")?.url)
        assertNull(extractor.pickSharpVideo(emptyList(), "visionos"))
    }

    @Test
    fun `the playlist wins when the files are small`() {
        kotlin.test.assertTrue(extractor.manifestIsSharper(1080, 360, 360))
        kotlin.test.assertTrue(extractor.manifestIsSharper(1080, 0, 360))
        kotlin.test.assertFalse(extractor.manifestIsSharper(1080, 1080, 360))
        kotlin.test.assertFalse(extractor.manifestIsSharper(360, 360, 360))
    }
}

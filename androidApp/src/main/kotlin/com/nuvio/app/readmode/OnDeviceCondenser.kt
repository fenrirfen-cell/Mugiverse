package com.nuvio.app.readmode

import android.app.Application
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizerOptions
import com.nuvio.app.features.atlas.expansion.AtlasXHooks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Optional on-device condensing of recaps that already come from licensed sources (Story Memory only, when you
 * tap "Condense"). Runs Gemini Nano through ML Kit GenAI on the phone; nothing is sent anywhere. Off by default.
 * The result is checked by Story Memory and thrown away if it names anything the sources don't.
 */
internal object OnDeviceCondenser {
    fun install(app: Application) {
        AtlasXHooks.condense = { text -> runCatching { condense(app, text) }.getOrElse { AtlasXHooks.CondenseResult(null, "On-device AI isn't available on this phone") } }
    }

    private suspend fun condense(app: Application, text: String): AtlasXHooks.CondenseResult = withContext(Dispatchers.IO) {
        val options = SummarizerOptions.builder(app)
            .setInputType(SummarizerOptions.InputType.ARTICLE)
            .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
            .setLanguage(SummarizerOptions.Language.ENGLISH)
            .build()
        val summarizer = Summarization.getClient(options)
        try {
            when (summarizer.checkFeatureStatus().get()) {
                FeatureStatus.UNAVAILABLE -> AtlasXHooks.CondenseResult(null, "On-device AI isn't supported on this phone")
                FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                    summarizer.downloadFeature(object : DownloadCallback {
                        override fun onDownloadStarted(bytesToDownload: Long) {}
                        override fun onDownloadFailed(e: GenAiException) {}
                        override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                        override fun onDownloadCompleted() {}
                    })
                    AtlasXHooks.CondenseResult(null, "The on-device model is downloading (by Android, on the phone). Try again later.")
                }
                else -> AtlasXHooks.CondenseResult(summarizer.runInference(SummarizationRequest.builder(text).build()).get().summary, null)
            }
        } finally {
            summarizer.close()
        }
    }
}

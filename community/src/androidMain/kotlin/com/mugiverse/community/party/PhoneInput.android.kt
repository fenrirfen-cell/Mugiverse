package com.mugiverse.community.party

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
actual fun rememberPhoneEars(onWords: (text: String, done: Boolean) -> Unit, onProblem: (String) -> Unit): PhoneEars? {
    val context = LocalContext.current.applicationContext
    val words by rememberUpdatedState(onWords)
    val problem by rememberUpdatedState(onProblem)
    val able = remember(context) { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        problem(if (ok) "Now hold the mic and talk" else "The mic is off for MugiVerse")
    }
    if (!able || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val ears = remember(context) { AndroidEars(context, { t, d -> words(t, d) }, { problem(it) }) }
    DisposableEffect(ears) { onDispose { ears.close() } }
    return remember(ears) {
        object : PhoneEars {
            override fun start() {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    problem("")
                    ask.launch(Manifest.permission.RECORD_AUDIO)
                } else ears.start()
            }
            override fun stop() = ears.stop()
            override fun cancel() = ears.cancel()
        }
    }
}

/** All calls on the main thread, as SpeechRecognizer wants. */
@RequiresApi(Build.VERSION_CODES.S)
private class AndroidEars(private val context: Context, private val words: (String, Boolean) -> Unit, private val problem: (String) -> Unit) : PhoneEars {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var turn = 0
    private var latest = ""
    /** Between start() and the last words (or a problem): what comes after that is ignored. */
    private var open = false
    private var listening = false
    /** The language this device really has (en-US for someone set to en-CA); null = not looked yet. */
    private var language: String? = null

    private fun intent(tag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

    override fun start() {
        cancel()
        val mine = ++turn
        latest = ""
        open = true
        val known = language
        if (known != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) listen(mine, known ?: Locale.getDefault().toLanguageTag())
        else findLanguage(mine)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun findLanguage(mine: Int) {
        val wanted = Locale.getDefault()
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { recognizer = it }
        var answered = false
        // a device that never answers: just try the person's own language
        main.postDelayed({ if (!answered && mine == turn) { answered = true; listen(mine, wanted.toLanguageTag()) } }, 1_500)
        r.checkRecognitionSupport(intent(wanted.toLanguageTag()), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                if (answered || mine != turn) return
                answered = true
                val have = pick(support.installedOnDeviceLanguages, wanted)
                if (have != null) {
                    language = have
                    listen(mine, have)
                    return
                }
                val coming = pick(support.pendingOnDeviceLanguages, wanted)
                val can = coming ?: pick(support.supportedOnDeviceLanguages, wanted)
                if (can == null) return fail("This device can't turn your language into text")
                if (coming == null) runCatching { r.triggerModelDownload(intent(can)) }
                fail("Your device is getting your language. Try again in a minute")
            }
            override fun onError(error: Int) {
                if (answered || mine != turn) return
                answered = true
                listen(mine, wanted.toLanguageTag())
            }
        })
    }

    private fun finish(text: String) { if (open) { open = false; listening = false; words(text, true) } }
    private fun fail(said: String) { if (open) { open = false; listening = false; problem(said) } }

    private fun pick(list: List<String>, wanted: Locale): String? =
        list.firstOrNull { it.equals(wanted.toLanguageTag(), ignoreCase = true) } ?: list.firstOrNull { Locale.forLanguageTag(it).language == wanted.language }

    private fun listen(mine: Int, tag: String) {
        val r = recognizer ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partialResults: Bundle?) = take(partialResults, false)
            override fun onResults(results: Bundle?) = take(results, true)
            private fun take(b: Bundle?, done: Boolean) {
                if (mine != turn || !open) return
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { latest = it }
                if (!done) { if (latest.isNotBlank()) words(latest, false) } else if (latest.isBlank()) fail("Didn't hear anything") else finish(latest)
            }
            override fun onError(error: Int) {
                if (mine != turn) return
                when {
                    // the words were there, only the ending failed
                    latest.isNotBlank() -> finish(latest)
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> fail("Didn't hear anything")
                    else -> { language = null; fail("The mic didn't work. Try again") }
                }
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        listening = true
        runCatching { r.startListening(intent(tag)) }.onFailure { fail("The mic didn't work. Try again") }
    }

    override fun stop() {
        if (!open) return
        val mine = turn
        if (!listening) { // let go before the device was ready
            turn++
            return fail("Hold the mic a bit longer")
        }
        runCatching { recognizer?.stopListening() }
        // some devices never send the ending
        main.postDelayed({ if (mine == turn) { if (latest.isNotBlank()) finish(latest) else fail("Didn't hear anything") } }, 2_500)
    }

    override fun cancel() {
        turn++
        open = false
        listening = false
        runCatching { recognizer?.cancel() }
    }

    fun close() {
        cancel()
        val old = recognizer
        recognizer = null
        // after calls that are still on their way to it: closing in the same step can crash on Android 13
        main.postDelayed({ runCatching { old?.destroy() } }, 1_000)
    }
}

@Composable
actual fun OnBack(onBack: () -> Unit) = androidx.activity.compose.BackHandler(onBack = onBack)

@Composable
actual fun rememberSpellings(word: String?): List<String> {
    val context = LocalContext.current
    var found by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    val session = remember(context) {
        runCatching {
            val manager = context.getSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE) as? TextServicesManager
            manager?.newSpellCheckerSession(null, Locale.getDefault(), object : SpellCheckerSession.SpellCheckerSessionListener {
                override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}
                override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo>?) {
                    val sentence = results?.firstOrNull() ?: return
                    val info = (0 until sentence.suggestionsCount).firstOrNull()?.let { sentence.getSuggestionsInfoAt(it) } ?: return
                    val typo = info.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0
                    val list = if (typo) (0 until info.suggestionsCount).map { info.getSuggestionAt(it) }.filter { !it.isNullOrBlank() }.distinct().take(3) else emptyList()
                    found = asked[info.cookie]?.let { it to list }
                }
            }, true)
        }.getOrNull()
    }
    DisposableEffect(session) { onDispose { runCatching { session?.close() } } }
    LaunchedEffect(session, word) {
        if (session == null || word == null) return@LaunchedEffect
        delay(150) // not for every letter
        val n = (asked.keys.maxOrNull() ?: 0) + 1
        asked.clear()
        asked[n] = word
        runCatching { session.getSentenceSuggestions(arrayOf(TextInfo(word, n, n)), 3) }
    }
    return found?.takeIf { it.first == word }?.second ?: emptyList()
}

/** Which word each question to the checker was about (one screen asks at a time, on the main thread). */
private val asked = mutableMapOf<Int, String>()

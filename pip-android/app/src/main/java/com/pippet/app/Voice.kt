package com.pippet.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/**
 * Pip's voice. One text-to-speech engine for the whole app (home screen and the floating Pip),
 * preferring Google's engine and its most natural installed voice, a touch higher and slower than default.
 */
object PipVoice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val main = Handler(Looper.getMainLooper())
    private val after = mutableMapOf<String, () -> Unit>()
    private var pending: String? = null

    /** True while Pip is speaking, so every Pip on screen moves its mouth. */
    val talking = mutableStateOf(false)

    private const val GOOGLE_TTS = "com.google.android.tts"

    fun init(ctx: Context) {
        if (tts != null) return
        val app = ctx.applicationContext
        val google = try { app.packageManager.getPackageInfo(GOOGLE_TTS, 0); true } catch (e: Exception) { false }
        val listener = TextToSpeech.OnInitListener { st ->
            if (st == TextToSpeech.SUCCESS) {
                ready = true
                applyVoice()
                pending?.let { speak(it) }; pending = null
            }
        }
        tts = if (google) TextToSpeech(app, listener, GOOGLE_TTS) else TextToSpeech(app, listener)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { main.post { talking.value = true } }
            override fun onDone(id: String?) { main.post { finish(id) } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { finish(id) } }
            override fun onStop(id: String?, interrupted: Boolean) { main.post { talking.value = false } }
        })
    }

    private fun finish(id: String?) {
        talking.value = false
        id?.let { after.remove(it)?.invoke() }
    }

    /** English voices installed on this phone (no download needed), best first. */
    fun voices(): List<Voice> {
        val t = tts ?: return emptyList()
        val lang = Locale.getDefault().language.takeIf { it == "en" } ?: "en"
        return try {
            t.voices.orEmpty()
                .filter { it.locale.language == lang && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                .sortedWith(compareByDescending<Voice> { it.locale.country == Locale.getDefault().country }
                    .thenByDescending { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name })
        } catch (e: Exception) { emptyList() }
    }

    /** A friendly label for a voice, like "Voice 3 · US · natural". */
    fun label(v: Voice, i: Int): String {
        val region = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
        val q = if (v.quality >= Voice.QUALITY_HIGH) " · natural" else ""
        val net = if (v.isNetworkConnectionRequired) " · needs internet" else ""
        return "Voice ${i + 1} · $region$q$net"
    }

    fun applyVoice() {
        val t = tts ?: return
        val all = voices()
        val chosen = all.firstOrNull { it.name == Store.voiceName } ?: all.firstOrNull { !it.isNetworkConnectionRequired } ?: all.firstOrNull()
        try {
            if (chosen != null) t.voice = chosen else t.language = Locale.getDefault()
        } catch (_: Exception) {}
        t.setPitch(Store.voicePitch)
        t.setSpeechRate(0.92f)
    }

    /** Speak, then run [then] when Pip finishes (or straight away if the phone has no voice). */
    fun speak(text: String, then: (() -> Unit)? = null) {
        val t = tts
        if (t == null || !ready) {
            if (t != null) pending = text
            fakeTalk(text, then); return
        }
        val id = "pip-${System.nanoTime()}"
        if (then != null) after[id] = then
        if (t.speak(warm(text), TextToSpeech.QUEUE_FLUSH, Bundle(), id) != TextToSpeech.SUCCESS) {
            after.remove(id); fakeTalk(text, then)
        }
    }

    fun stop() { tts?.stop(); talking.value = false }

    private fun fakeTalk(text: String, then: (() -> Unit)?) {
        talking.value = true
        main.postDelayed({ talking.value = false; then?.invoke() }, 600L + text.length * 55L)
    }

    /** Small changes that make the phone voice sound less flat: pauses at dashes and quotes, no symbols read out. */
    private fun warm(s: String) = s
        .replace("“", "").replace("”", "")
        .replace(" · ", ", ").replace(" — ", "... ").replace("…", "...")
        .replace("%", " percent")
}

/**
 * Pip's ears: turns what you say into words, showing them as you speak.
 * Uses Google's speech service when the phone has it (better than most built-in ones).
 */
class Ears(private val ctx: Context, private val onPartial: (String) -> Unit, private val onDone: (String?, String?) -> Unit) {
    private var sr: SpeechRecognizer? = null
    private var finished = false
    /** Other ways the last thing you said may have been heard, so Pip's brain can pick the likeliest. */
    var alts: List<String> = emptyList()

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onDone(null, "Voice typing isn't available on this phone."); return }
        finished = false
        sr = (googleService(ctx)?.let { SpeechRecognizer.createSpeechRecognizer(ctx, it) } ?: SpeechRecognizer.createSpeechRecognizer(ctx)).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onPartial)
                }
                override fun onResults(b: Bundle?) {
                    val all = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    alts = all.drop(1)
                    end(all.firstOrNull(), null)
                }
                override fun onError(error: Int) = end(null, message(error))
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            )
        }
    }

    /** Stop listening and keep whatever was heard. */
    fun stop() { sr?.stopListening() }

    fun cancel() { finished = true; sr?.destroy(); sr = null }

    private fun end(text: String?, err: String?) {
        if (finished) return
        finished = true
        sr?.destroy(); sr = null
        onDone(text, if (text.isNullOrBlank()) err ?: "I didn't catch that. Try again?" else null)
    }

    private fun message(e: Int) = when (e) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that. Try again?"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice typing needs the internet right now."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Pip needs the microphone. Allow it in Settings."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The mic is busy. Try again in a moment."
        else -> "Something went wrong with the mic. Try again?"
    }

    companion object {
        fun googleService(ctx: Context): ComponentName? = try {
            ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
                .firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" || it.packageName == "com.google.android.tts" }
        } catch (e: Exception) { null }
    }
}

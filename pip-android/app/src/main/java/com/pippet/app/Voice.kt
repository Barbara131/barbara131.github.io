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
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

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
    private var app: Context? = null

    /** True while Pip is speaking, so every Pip on screen moves its mouth. */
    val talking = mutableStateOf(false)

    private const val GOOGLE_TTS = "com.google.android.tts"

    fun init(ctx: Context) {
        if (tts != null) return
        val app = ctx.applicationContext
        this.app = app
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
                .sortedWith(compareByDescending<Voice> { it.locale.country == "NG" }
                    .thenByDescending { it.locale.country == Locale.getDefault().country }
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
        val a = app
        if (NaijaVoice.on && a != null) {
            tts?.stop()
            NaijaVoice.speak(a, text,
                started = { talking.value = true },
                finished = { talking.value = false; then?.invoke() },
                failed = { phoneSpeak(text, then) })
            return
        }
        phoneSpeak(text, then)
    }

    private fun phoneSpeak(text: String, then: (() -> Unit)?) {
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

    fun stop() { tts?.stop(); NaijaVoice.stop(); talking.value = false }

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

/**
 * A natural Nigerian English voice (Microsoft Azure neural voices Ezinne and Abeo), spoken a little slower
 * so Pip sounds calm. Needs the person's own Azure Speech key and region; falls back to the phone voice on any problem.
 */
object NaijaVoice {
    val VOICES = listOf("en-NG-EzinneNeural" to "Ezinne · woman", "en-NG-AbeoNeural" to "Abeo · man")

    val on get() = Store.azureKey.isNotBlank() && Store.azureRegion.isNotBlank()

    private val pool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var turn = 0

    /** The last problem, in plain words, so Settings can show it. */
    val problem = mutableStateOf<String?>(null)

    fun speak(ctx: Context, text: String, started: () -> Unit, finished: () -> Unit, failed: () -> Unit) {
        stop()
        val my = ++turn
        val key = Store.azureKey.trim()
        val region = Store.azureRegion.trim().lowercase().replace(" ", "")
        val voice = Store.azureVoice.ifBlank { VOICES[0].first }
        val file = File(ctx.cacheDir, "pip-say-$my.mp3")
        pool.execute {
            val err = try { fetch(key, region, voice, clean(text), file); null } catch (e: Exception) { e.message ?: "Couldn't reach the Nigerian voice." }
            main.post {
                if (my != turn) { file.delete(); return@post }
                if (err != null) { problem.value = err; failed(); return@post }
                problem.value = null
                play(file, my, started, finished, failed)
            }
        }
    }

    fun stop() {
        turn++
        player?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        player = null
    }

    private fun play(file: File, my: Int, started: () -> Unit, finished: () -> Unit, failed: () -> Unit) {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { done(mp, file, my, finished) }
            mp.setOnErrorListener { _, _, _ -> done(mp, file, my, finished); true }
            mp.prepare()
            player = mp
            started()
            mp.start()
        } catch (e: Exception) {
            file.delete(); failed()
        }
    }

    private fun done(mp: MediaPlayer, file: File, my: Int, finished: () -> Unit) {
        file.delete()
        if (my != turn) return
        mp.release(); player = null
        finished()
    }

    private fun fetch(key: String, region: String, voice: String, text: String, out: File) {
        val ssml = "<speak version='1.0' xml:lang='en-NG'><voice name='$voice'>" +
            "<prosody rate='-10%' pitch='-2%'>${esc(text)}</prosody></voice></speak>"
        val c = URL("https://$region.tts.speech.microsoft.com/cognitiveservices/v1").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000; c.readTimeout = 15000
            c.doOutput = true
            c.setRequestProperty("Ocp-Apim-Subscription-Key", key)
            c.setRequestProperty("Content-Type", "application/ssml+xml")
            c.setRequestProperty("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
            c.setRequestProperty("User-Agent", "Pip")
            c.outputStream.use { it.write(ssml.toByteArray(Charsets.UTF_8)) }
            when (val code = c.responseCode) {
                200 -> c.inputStream.use { inp -> out.outputStream().use { inp.copyTo(it) } }
                401, 403 -> throw Exception("The Azure key or region isn't right. Check both in Pip's voice settings.")
                429 -> throw Exception("Used up the free voice minutes for now.")
                else -> throw Exception("The Nigerian voice had a problem ($code).")
            }
        } finally { c.disconnect() }
    }

    private fun clean(s: String) = s.replace("“", "").replace("”", "").replace("…", "...").replace(" · ", ", ").replace("%", " percent")

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;").replace("\"", "&quot;")
}

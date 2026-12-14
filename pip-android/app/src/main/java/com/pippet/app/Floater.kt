package com.pippet.app

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pip as a little buddy that sits at the bottom of the screen in whatever app you're in.
 * It can talk (with a moving mouth), run around the four corners to get your attention,
 * and listen when you tap it. Drawn as an accessibility overlay, so no extra permission is needed.
 */
class Floater(private val svc: AccessibilityService) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private val wm = svc.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val dp = svc.resources.displayMetrics.density
    private var view: ComposeView? = null
    private var runner: ValueAnimator? = null

    // What the overlay shows
    private var mood by mutableStateOf(Mood.HAPPY)
    private var bubble by mutableStateOf<String?>(null)
    private val talking get() = PipVoice.talking.value
    private var listening by mutableStateOf(false)
    private var action by mutableStateOf<String?>(null)
    private var atBottom by mutableStateOf(true)
    private var atRight by mutableStateOf(true)

    /** Called with what you said (and other ways it may have been heard) after tapping Pip or Pip asking. */
    var onHeard: (String, List<String>) -> Unit = { _, _ -> }
    private var heardSoFar by mutableStateOf("")
    private var youSaid by mutableStateOf<String?>(null)
    private var listenAfter = false
    private var hideBubbleAt = 0L
    val visible get() = view != null

    // Edges the window is pinned to, so the speech bubble grows into the screen, not off it.
    private var edgeX = 0
    private var edgeY = 0

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    init {
        saved.performAttach()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        PipVoice.init(svc)
        home()
    }

    private fun screen(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = svc.resources.displayMetrics
            m.widthPixels to m.heightPixels
        }
    }

    private fun home() {
        val (w, h) = screen()
        atRight = true; atBottom = true
        edgeX = w - (12 * dp).toInt()
        edgeY = h - (96 * dp).toInt()
    }

    fun show() {
        if (view != null) return
        val v = ComposeView(svc)
        v.setViewTreeLifecycleOwner(this)
        v.setViewTreeSavedStateRegistryOwner(this)
        v.setContent { PipTheme { Overlay() } }
        v.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob ->
            if (r - l != or_ - ol || b - t != ob - ot) place(r - l, b - t)
        }
        registry.currentState = Lifecycle.State.RESUMED
        try {
            wm.addView(v, params); view = v
        } catch (e: Exception) { view = null }
    }

    fun hide() {
        runner?.cancel()
        val v = view ?: return
        view = null
        try { wm.removeView(v) } catch (_: Exception) {}
        registry.currentState = Lifecycle.State.CREATED
    }

    fun destroy() {
        hide()
        PipVoice.stop()
        registry.currentState = Lifecycle.State.DESTROYED
    }

    private fun place(w: Int, h: Int) {
        params.x = if (atRight) edgeX - w else edgeX
        params.y = if (atBottom) edgeY - h else edgeY
        view?.let { try { wm.updateViewLayout(it, params) } catch (_: Exception) {} }
    }

    private fun relayout() { view?.let { place(it.width, it.height) } }

    /**
     * Pip says something out loud and in a bubble. [ask]: listen for an answer afterwards.
     * [go]: a place to offer with a "Go" button. [run]: dash around the four corners first.
     */
    fun say(text: String, face: Mood, ask: Boolean = false, go: String? = null, run: Boolean = false) {
        youSaid = null
        mood = face
        bubble = text
        action = go
        listenAfter = ask
        hideBubbleAt = System.currentTimeMillis() + 9000 + text.length * 60L
        if (run) runCorners()
        PipVoice.speak(text) { doneTalking() }
        handler.postDelayed({ if (System.currentTimeMillis() >= hideBubbleAt && !talking && !listening) bubble = null }, 9500L + text.length * 60L)
    }

    private fun doneTalking() {
        if (listenAfter) { listenAfter = false; listen() }
    }

    /** Shows what you said while Pip thinks about its answer. */
    fun thinkingAbout(heard: String) { youSaid = heard; bubble = null; action = null }

    /** Opens a tiny see-through screen that listens through the mic, then hands back what you said. */
    fun listen() {
        if (listening) return
        PipVoice.stop()
        listening = true
        heardSoFar = ""
        TalkActivity.partial = { heardSoFar = it }
        TalkActivity.callback = { heard, alts ->
            listening = false
            heardSoFar = ""
            if (!heard.isNullOrBlank()) onHeard(heard, alts)
        }
        svc.startActivity(
            Intent(svc, TalkActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }

    /** Dash clockwise around the four corners twice, then settle back where Pip was. */
    fun runCorners() {
        val v = view ?: return
        runner?.cancel()
        val (w, h) = screen()
        val m = (12 * dp).toInt()
        val top = (40 * dp).toInt()
        val bottom = h - (96 * dp).toInt()
        val startRight = atRight; val startBottom = atBottom; val sx = edgeX; val sy = edgeY
        // (right?, bottom?) corners in order, starting from bottom-right
        val corners = listOf(true to true, true to false, false to false, false to true)
        val path = (corners + corners + listOf(corners[0])).map { (r, b) -> (if (r) w - m else m) to (if (b) bottom else top) }
        val pw = v.width.coerceAtLeast((90 * dp).toInt()); val ph = v.height.coerceAtLeast((90 * dp).toInt())
        val savedBubble = bubble
        bubble = null
        runner = ValueAnimator.ofFloat(0f, (path.size - 1).toFloat()).apply {
            duration = (path.size - 1) * 420L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                val i = f.toInt().coerceAtMost(path.size - 2)
                val k = f - i
                val (x0, y0) = path[i]; val (x1, y1) = path[i + 1]
                val cx = x0 + (x1 - x0) * k; val cy = y0 + (y1 - y0) * k
                params.x = (cx - pw / 2f).roundToInt().coerceIn(0, w - pw)
                params.y = (cy - ph / 2f).roundToInt().coerceIn(0, h - ph)
                view?.let { try { wm.updateViewLayout(it, params) } catch (_: Exception) {} }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    atRight = startRight; atBottom = startBottom; edgeX = sx; edgeY = sy
                    if (bubble == null) bubble = savedBubble
                    relayout()
                }
            })
            start()
        }
    }

    private fun dragBy(dx: Float, dy: Float) {
        runner?.cancel()
        val v = view ?: return
        val (w, h) = screen()
        params.x = (params.x + dx).roundToInt().coerceIn(0, w - v.width)
        params.y = (params.y + dy).roundToInt().coerceIn(0, h - v.height)
        try { wm.updateViewLayout(v, params) } catch (_: Exception) {}
    }

    private fun dragEnd() {
        val v = view ?: return
        val (w, h) = screen()
        atRight = params.x + v.width / 2 > w / 2
        atBottom = params.y + v.height / 2 > h / 2
        edgeX = if (atRight) params.x + v.width else params.x
        edgeY = if (atBottom) params.y + v.height else params.y
    }

    @androidx.compose.runtime.Composable
    private fun Overlay() {
        val thinking = Mind.thinking.value && youSaid != null
        val text = when {
            listening -> heardSoFar.ifBlank { "I'm listening…" }
            thinking -> "Hmm, let me think…"
            else -> bubble
        }
        val align = if (atRight) Alignment.End else Alignment.Start
        Column(horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(6.dp)) {
            if (!atBottom) Pet()
            if (text != null) Column(
                Modifier.widthIn(max = 250.dp).shadow(8.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                    .background(Color.White).border(2.dp, Blue, RoundedCornerShape(18.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (listening || thinking) {
                    Text(if (listening) "● Listening" else "You said", fontSize = 12.sp, color = if (listening) Color(0xFFDC2626) else Muted, fontWeight = FontWeight.Bold)
                    if (thinking) Text("“${youSaid}”", fontSize = 14.sp, lineHeight = 19.sp, color = Muted, fontFamily = Body)
                }
                Row {
                    Text(text, Modifier.weight(1f, fill = false), fontSize = 15.sp, lineHeight = 20.sp, color = if (listening && heardSoFar.isNotBlank()) Blue else Ink, fontFamily = Body)
                    if (!listening && !thinking) Text(
                        "×", color = Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { bubble = null; action = null }
                            .padding(start = 8.dp, end = 2.dp)
                    )
                }
                val go = action
                if (listening) Text(
                    "Done", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.5.dp, Blue, RoundedCornerShape(50))
                        .clickable { TalkActivity.stopNow?.invoke() }.padding(horizontal = 14.dp, vertical = 8.dp)
                )
                if (!listening && !thinking) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (go != null) Text(
                        channelButton(go), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Blue)
                            .clickable { bubble = null; action = null; goTo(svc, go) }.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                    Text(
                        "Reply", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.5.dp, Blue, RoundedCornerShape(50))
                            .clickable { listen() }.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            if (atBottom) Pet()
        }
    }

    @androidx.compose.runtime.Composable
    private fun Pet() {
        PipPet(
            if (listening) Mood.CURIOUS else mood, Store.level(),
            Modifier.size(84.dp)
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { dragEnd() }) { change, d -> change.consume(); dragBy(d.x, d.y) }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (bubble != null && !talking) bubble = null; listen() },
                        onLongPress = { onTuck() }
                    )
                },
            talking = talking
        )
    }

    /** Long-press: Pip steps away until you switch apps. */
    var onTuck: () -> Unit = {}
}

/**
 * A see-through screen that listens once through the microphone and passes the words back to Pip.
 * Listening happens in an activity so Android lets Pip use the mic while another app is showing.
 */
class TalkActivity : androidx.activity.ComponentActivity() {
    private var sr: android.speech.SpeechRecognizer? = null
    private var sent = false
    private var lastPartial = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 7)
        } else start()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (res.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) start() else done(null)
    }

    private fun start() {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            toast(this, "Voice isn't available on this phone.")
            done(null); return
        }
        stopNow = { sr?.stopListening() }
        sr = android.speech.SpeechRecognizer.createSpeechRecognizer(this, Ears.googleService(this)).apply {
            setRecognitionListener(object : android.speech.RecognitionListener {
                override fun onResults(b: Bundle?) {
                    val all = b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    done(all.firstOrNull() ?: lastPartial.ifBlank { null }, all.drop(1))
                }
                override fun onError(error: Int) = done(lastPartial.ifBlank { null })
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {
                    b?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                        lastPartial = it; partial?.invoke(it)
                    }
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(
                Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    .putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            )
        }
    }

    private fun done(text: String?, alts: List<String> = emptyList()) {
        if (sent) return
        sent = true
        stopNow = null; partial = null
        callback?.invoke(text, alts)
        callback = null
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        sr?.destroy()
        if (!sent) { sent = true; callback?.invoke(lastPartial.ifBlank { null }, emptyList()); callback = null }
        stopNow = null; partial = null
        super.onDestroy()
    }

    companion object {
        var callback: ((String?, List<String>) -> Unit)? = null
        /** Live words while you speak. */
        var partial: ((String) -> Unit)? = null
        /** Tapping "Done" on the bubble: stop and use what was heard. */
        var stopNow: (() -> Unit)? = null
    }
}

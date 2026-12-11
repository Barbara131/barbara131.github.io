package com.pippet.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val tab = mutableStateOf("chat")
    private val a11yOn = mutableStateOf(false)
    private val talking = mutableStateOf(false)
    private val stage = mutableStateOf("splash") // splash, setup, app
    private var startStep = 0
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable && intent?.getBooleanExtra("demo", false) == true) Store.seedDemo()
        showDebug(intent)
        intent?.getStringExtra("tab")?.let { tab.value = it }
        if (savedInstanceState != null) stage.value = if (Store.onboarded) "app" else "setup"
        when (intent?.getStringExtra("show")) {
            "setup" -> { Store.onboarded = false; stage.value = "setup"; if (debuggable) startStep = intent.getIntExtra("step", 0) }
            "splash" -> stage.value = "splash"
        }
        if (debuggable && intent?.getBooleanExtra("demo", false) == true && intent?.getStringExtra("show") == null) stage.value = "app"
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) { tts?.language = Locale.getDefault(); tts?.setPitch(1.35f) }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { runOnUiThread { talking.value = true } }
            override fun onDone(id: String?) { runOnUiThread { talking.value = false } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { runOnUiThread { talking.value = false } }
        })
        setContent {
            PipTheme {
                when (stage.value) {
                    "splash" -> Splash { stage.value = if (Store.onboarded) "app" else "setup" }
                    "setup" -> Onboarding(a11yOn.value, { say(it) }, talking.value, startStep) {
                        stage.value = "app"; tab.value = "chat"; PipService.refreshFloat()
                    }
                    else -> PipApp(tab, a11yOn.value, talking.value) { say(it) }
                }
            }
        }
    }

    /** Debug builds only: lets the CI screenshot script open the lock screen and the nudge. */
    private fun showDebug(i: Intent?) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        when (i?.getStringExtra("show")) {
            "lock" -> {
                Store.tries["com.zhiliaoapp.musically"] = 2
                startActivity(Intent(this, LockActivity::class.java).putExtra("pkg", "com.zhiliaoapp.musically"))
            }
            "nudge" -> startActivity(Intent(this, NudgeActivity::class.java).putExtra("why", "You've swiped past 15 videos without stopping."))
            "float", "run" -> {
                // Open another app, then have the floating Pip speak up over it.
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val run = i?.getStringExtra("show") == "run"
                window.decorView.postDelayed({ PipService.instance?.demo(run) }, 2500)
            }
        }
    }

    private fun say(text: String) {
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pip") != TextToSpeech.SUCCESS) {
            // No voice available: still animate the mouth for a moment.
            talking.value = true
            window.decorView.postDelayed({ talking.value = false }, 600L + text.length * 55L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showDebug(intent)
        intent.getStringExtra("tab")?.let { tab.value = it }
    }

    override fun onResume() {
        super.onResume()
        a11yOn.value = PipService.isEnabled(this)
        Store.ensureToday()
        Store.bump()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun PipApp(tab: MutableState<String>, a11yOn: Boolean, talking: Boolean, speak: (String) -> Unit) {
    val v = Store.version.intValue
    Scaffold(
        containerColor = Color.White,
        topBar = { Header(v, compact = tab.value == "chat") },
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                listOf(
                    Triple("chat", "Pip", PipIcons.Chat), Triple("tasks", "Tasks", PipIcons.Check),
                    Triple("insights", "Insights", PipIcons.Chart), Triple("progress", "Progress", PipIcons.Flag),
                    Triple("settings", "Settings", PipIcons.Tune)
                ).forEach { (k, l, ic) ->
                    NavigationBarItem(
                        selected = tab.value == k, onClick = { tab.value = k },
                        icon = { Icon(ic, contentDescription = null) }, label = { Text(l, fontSize = 12.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Blue, selectedTextColor = Blue, indicatorColor = BlueSoft,
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab.value) {
                "tasks" -> TasksScreen(v)
                "insights" -> InsightsScreen(v)
                "progress" -> ProgressScreen(v)
                "settings" -> SettingsScreen(v, a11yOn)
                else -> ChatScreen(v, a11yOn, talking, speak) { tab.value = it }
            }
        }
    }
}

@Composable
private fun Header(v: Int, compact: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = Store.focusKind
    LaunchedEffect(running) { while (running != null) { delay(1000); now = System.currentTimeMillis() } }
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().background(Color.White).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!compact) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(BlueSoft), contentAlignment = Alignment.Center) {
                    PipPet(Store.mood(), Store.level(), Modifier.size(46.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Pip", fontSize = 22.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink)
                Text(Store.moodLine(), fontSize = 13.sp, color = Muted)
            }
            Text("Level ${Store.level()}", fontSize = 13.sp, color = Blue, fontWeight = FontWeight.SemiBold)
        }
        if (running != null) {
            val sec = ((now - Store.focusStart) / 1000).toInt().coerceAtLeast(0)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(RoundedCornerShape(14.dp)).background(Blue)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(if (running == Grow.BOOK) "Reading “${Store.bookName}”" else "Working on “${Store.projectName}”", color = Color.White, fontSize = 13.sp)
                    Text("%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60), color = Color.White, fontSize = 22.sp, fontFamily = Display, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = {
                    val m = Store.endFocus()
                    val ticked = Store.autoTick()
                    Store.addChat(true, "Nice work: ${fmtMin(m)} ${if (running == Grow.BOOK) "of reading" else "on your project"}." +
                        if (ticked.isNotEmpty()) " I ticked off “${ticked.first().text}”." else "")
                    toast(ctx, "+${fmtMin(m)}. Pip is proud of you.")
                }) { Text("I'm done", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(Line))
    }
}

@Composable
fun ChatScreen(v: Int, a11yOn: Boolean, talking: Boolean, speak: (String) -> Unit, goTab: (String) -> Unit) {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    fun send(text: String, voice: Boolean) {
        if (text.isBlank()) return
        Store.addChat(false, text.trim())
        val r = Brain.reply(ctx, text)
        Store.addChat(true, r)
        speak(r)
    }

    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val heard = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) send(heard, voice = true)
    }

    fun mic() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to Pip")
        try { listen.launch(i) } catch (e: ActivityNotFoundException) { toast(ctx, "Voice input isn't available on this phone.") }
    }

    LaunchedEffect(Unit) {
        if (Store.chat.isEmpty()) { val g = Brain.greeting(); Store.addChat(true, g); speak(g) }
    }
    LaunchedEffect(Store.chat.size) { if (Store.chat.isNotEmpty()) list.animateScrollToItem(0) }

    Column(Modifier.fillMaxSize().imePadding()) {
        if (!a11yOn) Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp).clip(RoundedCornerShape(14.dp)).background(BlueSoft)
                .clickable { goTab("settings") }.padding(14.dp)
        ) { Text("Pip isn't switched on yet. Tap here to finish setup.", color = BlueDeep, fontSize = 14.sp) }

        // Pip, big and front and centre. Tap to talk.
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp).clickable(remember { MutableInteractionSource() }, null) { mic() },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(148.dp).clip(CircleShape).background(BlueSoft), contentAlignment = Alignment.Center) {
                PipPet(Store.mood(), Store.level(), Modifier.size(128.dp), talking = talking)
            }
        }

        val msgs = Store.chat.toList().asReversed()
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(msgs) { _, m -> Bubble(m) }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Brain.quickReplies.forEach { q ->
                Text(
                    q, fontSize = 14.sp, color = Blue,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, BlueLine, RoundedCornerShape(50))
                        .clickable { send(q, voice = false) }.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Talk to Pip") }, shape = RoundedCornerShape(26.dp), maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = BlueSoft, unfocusedContainerColor = BlueSoft,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                )
            )
            Spacer(Modifier.width(8.dp))
            if (input.isBlank()) IconButton(
                onClick = { mic() },
                modifier = Modifier.size(52.dp).clip(CircleShape).background(Blue)
            ) { Icon(PipIcons.Mic, "Speak to Pip", tint = Color.White) }
            else IconButton(
                onClick = { send(input, voice = false); input = "" },
                modifier = Modifier.size(52.dp).clip(CircleShape).background(Blue)
            ) { Icon(PipIcons.Send, "Send", tint = Color.White) }
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromPip) Arrangement.Start else Arrangement.End) {
        Text(
            m.text, fontSize = 15.sp, lineHeight = 21.sp,
            color = if (m.fromPip) Ink else Color.White,
            modifier = Modifier.widthIn(max = 290.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (m.fromPip) 4.dp else 18.dp, bottomEnd = if (m.fromPip) 18.dp else 4.dp))
                .background(if (m.fromPip) BlueSoft else Blue)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

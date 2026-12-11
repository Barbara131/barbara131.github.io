@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.pippet.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private val tab = mutableStateOf("today")
    private val a11yOn = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        intent?.getStringExtra("tab")?.let { tab.value = it }
        setContent { PipTheme { PipApp(tab, a11yOn.value) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("tab")?.let { tab.value = it }
    }

    override fun onResume() {
        super.onResume()
        a11yOn.value = PipService.isEnabled(this)
        Store.ensureToday()
        Store.bump()
    }
}

@Composable
fun PipApp(tab: MutableState<String>, a11yOn: Boolean) {
    val v = Store.version.intValue
    Scaffold(
        containerColor = Color.White,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pip", fontSize = 28.sp, fontWeight = FontWeight.Black)
                Text(
                    "Level ${Store.level()} · ${stageNames[stageOf(Store.level())]}",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Ink).padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                listOf(Triple("today", "Today", "☀"), Triple("tasks", "Tasks", "✓"), Triple("grow", "Grow", "❀"), Triple("limits", "Limits", "☾"))
                    .forEach { (k, l, g) ->
                        NavigationBarItem(
                            selected = tab.value == k, onClick = { tab.value = k },
                            icon = { Text(g, fontSize = 20.sp) }, label = { Text(l) }
                        )
                    }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab.value) {
                "tasks" -> TasksScreen(v)
                "grow" -> GrowScreen(v)
                "limits" -> LimitsScreen(v)
                else -> TodayScreen(v, a11yOn) { tab.value = it }
            }
        }
    }
}

@Composable
private fun Screen(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) { content() }
}

// ---------------- Today ----------------

@Composable
fun TodayScreen(v: Int, a11yOn: Boolean, goTab: (String) -> Unit) {
    val ctx = LocalContext.current
    var notifOk by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }
    val ts = Store.taskStat()
    val lvl = Store.level()
    val mood = Store.mood()

    Screen {
        if (!a11yOn) Section("Turn on Pip", bg = Sun) {
            Text("Pip needs Accessibility access to see which app is open, count minutes and swipes, and put apps to bed. Pip doesn't read what's on your screen and sends nothing off your phone.")
            Text("If the switch is greyed out: go to Settings › Apps › Pip, tap ⋮ (top right) and choose “Allow restricted settings”, then try again.", fontSize = 13.sp, color = Soft)
            Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open Accessibility settings") }
        }
        if (!notifOk && Build.VERSION.SDK_INT >= 33) Section("Evening reminders") {
            Text("Let Pip remind you at 8 PM if your tasks aren't done yet.")
            Button(onClick = { askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
        }
        Store.report?.let { r ->
            Section("Good morning! +${Store.reportGain} XP", bg = Night, fg = Color.White) {
                Text(r, color = Color.White, fontSize = 14.sp)
                TextButton(onClick = { Store.report = null; Store.save() }) { Text("Got it", color = Sun) }
            }
        }
        if (!Store.planned) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mint).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Plan your day", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Write down what you want done today.", fontSize = 13.sp, color = Soft)
            }
            Button(onClick = { goTab("tasks") }) { Text("Plan") }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Sun).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PipPet(mood, lvl, Modifier.size(150.dp))
            Text(if (mood == Mood.SLEEP) "Pip is napping" else "Pip", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(Store.moodLine(), fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Bar((Store.xp % 100) / 100f, Ink, Color(0x221F1B2E))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${Store.xp % 100} / 100 XP to level ${lvl + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("${Store.streak}-day streak", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(fmtMin(Store.growTotalMin()), "Growing today: Bible, book, project", Mint, Modifier.weight(1f))
            Stat(fmtMin(Store.scrollTotalMin()), "Scrolling today", Paper, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("${ts.pct}%", "Tasks done" + if (ts.majorsLeft.isNotEmpty()) " · ${ts.majorsLeft.size} major left" else "", if (ts.met) Mint else Paper, Modifier.weight(1f))
            Stat("${Store.streak}", "Days in a row under every limit", Paper, Modifier.weight(1f))
        }

        Section("Apps today") {
            if (Store.limits.isEmpty()) Text("Pick the apps you doom-scroll on in the Limits tab.", color = Soft)
            Store.limits.keys.sortedBy { Store.label(it) }.forEach { p ->
                val l = Store.limits[p] ?: 1
                val f = Store.usedMin(p) / l.toFloat()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Store.label(p), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(if (Store.isLocked(p)) "Asleep till tomorrow" else "${Store.usedMin(p)} of $l min", fontSize = 14.sp)
                }
                Bar(f, if (f >= 1f) Coral else if (f >= .8f) Color(0xFFF2B600) else Ink)
            }
        }

        if (Store.history.isNotEmpty()) Section("Last days") {
            Store.history.forEach { d ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.date.substring(5), Modifier.width(52.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Bar(if (d.limitMin > 0) d.scrollMin / d.limitMin.toFloat() else 0f, if (d.limitHit) Coral else Ink)
                    }
                    Text("${d.scrollMin}m · grew ${d.growMin}m", Modifier.padding(start = 8.dp), fontSize = 12.sp)
                }
            }
            Text("Coral bars are days Pip had to put an app to bed.", fontSize = 12.sp, color = Soft)
        }

        Section("Growing up") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.Bottom) {
                listOf(1, 3, 6).forEachIndexed { i, l ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PipPet(Mood.HAPPY, l, Modifier.size((50 + i * 12).dp))
                        Text("${stageNames[i]} · Lv $l+", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (stageOf(lvl) >= i) Ink else Faded)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(big: String, small: String, bg: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp)) {
        Text(big, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(small, fontSize = 12.sp, color = Soft, fontWeight = FontWeight.Bold)
    }
}

// ---------------- Tasks ----------------

@Composable
fun TasksScreen(v: Int) {
    val ctx = LocalContext.current
    val ts = Store.taskStat()
    var text by remember { mutableStateOf("") }
    var link by remember { mutableStateOf<String?>(null) }
    var goal by remember { mutableIntStateOf(20) }
    var major by remember { mutableStateOf(false) }

    Screen {
        if (!Store.planned) Section("What do you want done today?", bg = Mint) {
            Text("Write today's tasks below and Pip will keep track. Tap a suggestion to add it.", fontSize = 14.sp)
            val have = Store.tasks.map { it.text.lowercase() }.toSet()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Store.suggestions.filter { it.text.lowercase() !in have }.forEach { s ->
                    OutlinedButton(onClick = { Store.addTask(s.text, s.major, s.link, s.goal) }) {
                        Text("+ ${s.text}" + if (s.link != null) " · ${s.goal} min" else "", fontSize = 13.sp)
                    }
                }
            }
            Button(onClick = {
                Store.planned = true; Store.save()
                toast(ctx, "${ts.n} tasks for today. Pip's goal for you: at least ${ts.needed} done, and every major one.")
            }, Modifier.fillMaxWidth()) { Text("That's my plan for today") }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (ts.met) GrowGreen else Night).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("${ts.done} of ${ts.n} done · ${ts.pct}%", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Bar(ts.pct / 100f, Color.White, Color(0x33FFFFFF))
            val msg = when {
                ts.met -> "Goal met! At least 80% done and every major task ticked. +25 XP tonight."
                ts.n == 0 -> "Add a few tasks for today."
                else -> "Goal: 80% and every major task." +
                    (if (ts.majorsLeft.isNotEmpty()) " Still to do: ${ts.majorsLeft.joinToString(", ") { it.text }}." else "") +
                    (if (ts.toEighty > 0) " ${ts.toEighty} more to reach 80%." else "")
            }
            Text(msg, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }

        Section {
            if (Store.tasks.isEmpty()) Text("No tasks yet. Add one below.", color = Soft)
            Store.tasks.sortedWith(compareBy<Task>({ it.done }, { !it.major })).forEach { t -> TaskRow(t) }
        }

        Section("Add a task") {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(80) }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("What do you want done?") }, singleLine = true
            )
            Text("Who ticks it off?", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf<Pair<String?, String>>(null to "I'll tick it myself", Grow.BIBLE to "Pip: Bible time", Grow.BOOK to "Pip: book time", Grow.PROJECT to "Pip: project time")
                    .forEach { (k, l) -> FilterChip(selected = link == k, onClick = { link = k }, label = { Text(l) }) }
            }
            if (link != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 15, 20, 30, 45, 60, 90).forEach { m -> FilterChip(selected = goal == m, onClick = { goal = m }, label = { Text("$m min") }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = major, onCheckedChange = { major = it })
                Spacer(Modifier.width(10.dp))
                Text("Major priority", fontWeight = FontWeight.Bold)
            }
            Button(onClick = {
                val k = link
                if (text.isNotBlank()) {
                    Store.addTask(text.trim(), major, k, goal)
                    toast(ctx, if (k != null) "Added. Pip will tick it off after $goal min ${Grow.doing(k)}." else "Added to today. Pip is watching the list.")
                    text = ""; major = false
                }
            }, Modifier.fillMaxWidth()) { Text("Add task") }
        }
        Text(
            "Tip: in Samsung Notes, open a note, tap Share, choose Text, then pick “Add to Pip tasks”. Each line becomes a task. Unfinished tasks carry over to tomorrow.",
            fontSize = 13.sp, color = Soft
        )
    }
}

@Composable
private fun TaskRow(t: Task) {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = t.done,
            onCheckedChange = {
                t.done = it; Store.save()
                if (it) {
                    val s = Store.taskStat()
                    toast(ctx, when {
                        s.met -> "That's the goal! 80% done and every major task ticked."
                        t.major -> "A major one, done! Pip does a happy wiggle."
                        else -> "Nice. ${s.done} of ${s.n} done."
                    })
                }
            },
            colors = CheckboxDefaults.colors(checkedColor = GrowGreen)
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false),
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    color = if (t.done) Faded else Ink
                )
                if (t.major) {
                    Spacer(Modifier.width(6.dp))
                    Text("Major", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Coral).padding(horizontal = 6.dp))
                }
            }
            t.link?.let { k ->
                Text(
                    if (t.done) "Done" else "Pip is tracking: ${min(Store.growMin(k), t.goal)} of ${t.goal} min ${Grow.doing(k)}",
                    fontSize = 12.sp, color = Color(0xFF2A8F57), fontWeight = FontWeight.Bold
                )
            }
        }
        IconButton(onClick = { t.major = !t.major; Store.save() }) {
            Text(if (t.major) "★" else "☆", color = if (t.major) Coral else Faded, fontSize = 22.sp)
        }
        IconButton(onClick = { Store.tasks.remove(t); Store.save() }) { Text("✕", color = Faded, fontSize = 18.sp) }
    }
}

// ---------------- Grow ----------------

@Composable
fun GrowScreen(v: Int) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = Store.focusKind
    LaunchedEffect(running) {
        while (running != null) { delay(1000); now = System.currentTimeMillis() }
    }
    var picking by remember { mutableStateOf(false) }
    var book by remember { mutableStateOf(Store.bookName) }
    var proj by remember { mutableStateOf(Store.projectName) }

    Screen {
        Text("These are the places Pip sends you when it notices doom-scrolling. Every 2 minutes here earns 1 XP.", fontSize = 13.sp, color = Soft)
        if (running != null) {
            val sec = ((now - Store.focusStart) / 1000).toInt().coerceAtLeast(0)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Mint).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PipPet(Mood.HAPPY, Store.level(), Modifier.size(120.dp))
                Text(
                    if (running == Grow.BOOK) "Reading “${Store.bookName}”" else "Working on “${Store.projectName}”",
                    fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center
                )
                Text("%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60), fontSize = 52.sp, fontWeight = FontWeight.Black)
                Text("Phone down. Pip keeps time.", color = Soft)
                Button(onClick = {
                    val m = Store.endFocus()
                    Store.autoTick()
                    toast(ctx, if (m > 0) "+${fmtMin(m)} ${if (running == Grow.BOOK) "of reading" else "of project work"}. Pip is so proud." else "Okay! Come back when you're ready.")
                }) { Text("I'm done") }
            }
        }

        Section("Bible") {
            Text("${Store.growMin(Grow.BIBLE)} min today", color = Soft, fontSize = 13.sp)
            val p = Store.biblePkg
            Text(if (p == null) "Pick the Bible app on your phone. Pip counts time in it as growing." else "Your Bible app: ${Store.label(p)}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picking = true }) { Text(if (p == null) "Choose Bible app" else "Change") }
                if (p != null) OutlinedButton(onClick = { goTo(ctx, Grow.BIBLE) }) { Text("Open it") }
            }
        }
        Section("My book") {
            Text("${Store.growMin(Grow.BOOK)} min today · it's a paper book, so Pip times it", color = Soft, fontSize = 13.sp)
            OutlinedTextField(book, {
                book = it.take(60)
                if (it.isNotBlank()) { Store.bookName = it.trim(); Store.save() }
            }, Modifier.fillMaxWidth(), label = { Text("Book title") }, singleLine = true)
            Button(enabled = running == null, onClick = { Store.startFocus(Grow.BOOK) }) { Text("Start reading") }
        }
        Section("My project") {
            Text("${Store.growMin(Grow.PROJECT)} min today", color = Soft, fontSize = 13.sp)
            OutlinedTextField(proj, {
                proj = it.take(60)
                if (it.isNotBlank()) { Store.projectName = it.trim(); Store.save() }
            }, Modifier.fillMaxWidth(), label = { Text("Project name") }, singleLine = true)
            Button(enabled = running == null, onClick = { Store.startFocus(Grow.PROJECT) }) { Text("Start working") }
        }
    }
    if (picking) AppPicker(onDismiss = { picking = false }) { pkg ->
        Store.biblePkg = pkg; Store.save(); picking = false
    }
}

// ---------------- Limits ----------------

@Composable
fun LimitsScreen(v: Int) {
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    Screen {
        Text(
            "Lowering a limit works right away. Raising one, or removing an app, only starts tomorrow, so you can't bargain with Pip mid-scroll.",
            fontSize = 13.sp, color = Soft
        )
        if (Store.limits.isEmpty()) Section {
            Text("No apps yet. Add the apps you doom-scroll on, like TikTok or Instagram.")
        }
        Store.limits.keys.sortedBy { Store.label(it) }.forEach { p ->
            val cur = Store.limits[p] ?: 0
            val pend = Store.pending[p]
            Section(Store.label(p)) {
                Text("${Store.usedMin(p)} min used today" + if (Store.isLocked(p)) " · asleep" else "", color = Soft, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { Store.lower(p) }, enabled = cur > 5 || (pend ?: 0) > cur) { Text("−", fontSize = 20.sp) }
                    Text("$cur min", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = {
                        Store.raise(p)
                        toast(ctx, "Okay, but not today. ${Store.label(p)} gets ${Store.pending[p]} min starting tomorrow.")
                    }, enabled = (pend?.takeIf { it > 0 } ?: cur) < 240) { Text("+", fontSize = 20.sp) }
                }
                if (pend != null) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF6CC)).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (pend < 0) "Stops being limited tomorrow" else "Starts tomorrow: $pend min", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { Store.pending.remove(p); Store.save() }) { Text("Cancel") }
                } else TextButton(onClick = { Store.pending[p] = -1; Store.save() }) { Text("Stop limiting from tomorrow", color = Soft) }
            }
        }
        Button(onClick = { picking = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Ink)) {
            Text("Add an app to limit")
        }
    }
    if (picking) AppPicker(onDismiss = { picking = false }, exclude = Store.limits.keys.toSet()) { p ->
        Store.addLimit(p); picking = false
        toast(ctx, "${Store.label(p)} gets 30 minutes a day. You can lower it now.")
    }
}

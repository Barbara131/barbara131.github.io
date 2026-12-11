package com.pippet.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/** The blue opening screen: Pip bounces in while the app gets ready. */
@Composable
fun Splash(onDone: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(500), label = "in")
    LaunchedEffect(Unit) { shown = true; delay(1600); onDone() }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Blue, BlueDeep))).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(210.dp).clip(CircleShape).background(Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) {
            PipPet(Mood.HAPPY, 3, Modifier.size(170.dp).alpha(a))
        }
        Spacer(Modifier.height(22.dp))
        Text("Pip", color = Color.White, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 48.sp, modifier = Modifier.alpha(a))
        Text("Less scrolling. More living.", color = Color(0xCCFFFFFF), fontSize = 17.sp, modifier = Modifier.alpha(a))
    }
}

private val reasons = listOf(
    "Stop doom-scrolling", "Get more done", "Grow in my faith", "Read more",
    "Finish my project", "Sleep better", "Save mobile data", "Be present with people"
)

private val feedApps = listOf(
    "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.instagram.android", "com.google.android.youtube",
    "com.facebook.katana", "com.twitter.android", "com.snapchat.android", "com.reddit.frontpage", "com.pinterest",
    "com.netflix.mediaclient", "com.facebook.orca", "com.whatsapp"
)

/**
 * First-run setup: your name, why you're here, where Pip should send you, which apps pull you in,
 * then switching Pip on. Pip's face changes at each step.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Onboarding(a11yOn: Boolean, speak: (String) -> Unit, talking: Boolean, startStep: Int = 0, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(startStep) }
    var name by remember { mutableStateOf(Store.userName) }
    val why = remember { mutableStateListOf<String>().apply { addAll(Store.why) } }
    val chans = remember { mutableStateListOf<String>().apply { addAll(Store.channels.ifEmpty { listOf(Grow.BIBLE, Grow.BOOK, Grow.PROJECT, Grow.TASKS) }) } }
    var book by remember { mutableStateOf(if (Store.bookName == "My book") "" else Store.bookName) }
    var proj by remember { mutableStateOf(if (Store.projectName == "My project") "" else Store.projectName) }
    var bible by remember { mutableStateOf(Store.biblePkg) }
    var pickBible by remember { mutableStateOf(false) }
    var pickApp by remember { mutableStateOf(false) }
    val limits = remember { mutableStateMapOf<String, Int>().apply { putAll(Store.limits) } }
    val installed = remember { launchableApps(ctx).toMap() }
    val suggested = remember { feedApps.filter { it in installed } }
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    var micOk by remember { mutableStateOf(granted(Manifest.permission.RECORD_AUDIO)) }
    var notifOk by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micOk = it }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }
    var floatOn by remember { mutableStateOf(Store.floatOn) }

    val last = 5
    val hi = if (name.isBlank()) "" else ", ${name.trim()}"
    val (face, line) = when (step) {
        0 -> Mood.HAPPY to "Hi! I'm Pip. I'll help you spend your time on what matters."
        1 -> Mood.CURIOUS to "Why do you want to use Pip$hi?"
        2 -> Mood.HAPPY to "When it's time to put the phone down, where should I send you?"
        3 -> Mood.WORRIED to "Which apps pull you in the most? I'll keep an eye on them."
        4 -> Mood.CURIOUS to "Last bit: let me connect to your phone."
        else -> Mood.HAPPY to "You're all set$hi! I'm connected and I've got your back."
    }
    LaunchedEffect(step) { delay(250); speak(line) }

    fun save() {
        Store.userName = name.trim()
        Store.why.clear(); Store.why.addAll(why)
        Store.channels.clear(); Store.channels.addAll(chans)
        if (book.isNotBlank()) Store.bookName = book.trim()
        if (proj.isNotBlank()) Store.projectName = proj.trim()
        Store.biblePkg = bible
        limits.forEach { (p, m) -> if (!Store.limits.containsKey(p)) Store.limits[p] = m }
        Store.floatOn = floatOn
        Store.save()
    }

    Column(Modifier.fillMaxSize().background(Color.White).systemBarsPadding().imePadding()) {
        // progress dots
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center) {
            for (i in 0..last) Box(
                Modifier.padding(3.dp).height(6.dp).width(if (i == step) 22.dp else 6.dp).clip(CircleShape)
                    .background(if (i <= step) Blue else BlueLine)
            )
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(170.dp).clip(CircleShape).background(BlueSoft), contentAlignment = Alignment.Center) {
                    PipPet(face, 3, Modifier.size(140.dp), talking = talking)
                }
            }
            AnimatedContent(step, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "step") { s ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Heading(line, size = 26, modifier = Modifier.fillMaxWidth())
                    when (s) {
                        0 -> {
                            Text("I sit with you while you use your phone. When an app starts eating your day, I'll speak up and point you somewhere better.", color = Muted)
                            OutlinedTextField(
                                name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("What should I call you?") }, shape = RoundedCornerShape(16.dp)
                            )
                        }
                        1 -> {
                            Text("Pick all that fit. I'll remind you of them when it counts.", color = Muted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                reasons.forEach { r -> Chip(r, r in why) { if (r in why) why.remove(r) else why.add(r) } }
                            }
                        }
                        2 -> {
                            Text("Tap them in the order you like. The first one is where I'll send you first.", color = Muted)
                            Grow.CHANNELS.forEach { k ->
                                val i = chans.indexOf(k)
                                ChoiceRow(channelTitleFor(k, book, proj), if (i >= 0) "${i + 1}" else null) {
                                    if (i >= 0) chans.remove(k) else chans.add(k)
                                }
                            }
                            if (Grow.BIBLE in chans) Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(bible?.let { "Bible app: ${installed[it] ?: Store.label(it)}" } ?: "Which is your Bible app?", Modifier.weight(1f), color = Ink)
                                TextButton(onClick = { pickBible = true }) { Text(if (bible == null) "Choose" else "Change") }
                            }
                            if (Grow.BOOK in chans) OutlinedTextField(book, { book = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("The book you're reading") }, shape = RoundedCornerShape(16.dp))
                            if (Grow.PROJECT in chans) OutlinedTextField(proj, { proj = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("The project you're working on") }, shape = RoundedCornerShape(16.dp))
                        }
                        3 -> {
                            Text("Each one gets 30 minutes a day to start. You can lower it any time; raising it only starts the next day.", color = Muted)
                            (suggested + limits.keys.filter { it !in suggested }).forEach { p ->
                                ChoiceRow(installed[p] ?: Store.label(p), if (p in limits) "${limits[p]} min" else null) {
                                    if (p in limits) limits.remove(p) else limits[p] = 30
                                }
                            }
                            TextButton(onClick = { pickApp = true }) { Text("+ Add another app") }
                        }
                        4 -> {
                            SetupRow("Let Pip see which app is open", "Needed to count time and put apps to bed. On Android 13+, if the switch is greyed out: Settings › Apps › Pip › ⋮ › Allow restricted settings.", a11yOn) {
                                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                            SetupRow("Talk to Pip", "So you can answer Pip out loud.", micOk) { askMic.launch(Manifest.permission.RECORD_AUDIO) }
                            if (Build.VERSION.SDK_INT >= 33) SetupRow("Reminders", "An evening check on your task list.", notifOk) {
                                askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Pip sits on your screen", fontWeight = FontWeight.SemiBold, color = Ink)
                                    Note("Pip waits at the bottom of the app you're in, and speaks up when you've been there a while.")
                                }
                                Switch(floatOn, { floatOn = it })
                            }
                        }
                        else -> {
                            val first = chans.firstOrNull() ?: Grow.TASKS
                            Text(
                                "When an app has had its time, I'll say so and send you to ${channelTitleFor(first, book, proj).replaceFirstChar { it.lowercase() }}. " +
                                    "Tap me any time to talk.", color = Muted
                            )
                            if (!a11yOn) Note("Pip isn't fully connected yet. You can finish that later in Settings.")
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) TextButton(onClick = { step-- }) { Text("Back", color = Muted) }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { if (step < last) { save(); step++ } else { save(); Store.onboarded = true; Store.save(); onFinish() } },
                modifier = Modifier.height(54.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) {
                Text(
                    when (step) { 0 -> "Let's go"; 4 -> if (a11yOn) "Continue" else "I'll finish later"; last -> "Start"; else -> "Next" },
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp)
                )
            }
        }
    }
    if (pickBible) AppPicker(onDismiss = { pickBible = false }) { p -> bible = p; pickBible = false }
    if (pickApp) AppPicker(onDismiss = { pickApp = false }, exclude = limits.keys.toSet()) { p -> limits[p] = 30; pickApp = false }
}

private fun channelTitleFor(k: String, book: String, proj: String) = when (k) {
    Grow.BIBLE -> "Read the Bible"
    Grow.BOOK -> if (book.isBlank()) "Read a book" else "Read “$book”"
    Grow.PROJECT -> if (proj.isBlank()) "Work on a project" else "Work on “$proj”"
    Grow.WALK -> "Go for a walk"
    else -> "Tick off my to-do list"
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else Ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Color.White)
            .border(1.5.dp, if (on) Blue else Line, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun ChoiceRow(text: String, badge: String?, onClick: () -> Unit) {
    val on = badge != null
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) BlueSoft else Color.White)
            .border(1.5.dp, if (on) Blue else Line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Medium)
        if (badge != null) Text(
            badge, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Blue).padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SetupRow(title: String, sub: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (done) BlueSoft else Color.White)
            .border(1.5.dp, if (done) BlueSoft else Line, RoundedCornerShape(16.dp))
            .clickable(enabled = !done, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
            Note(sub)
        }
        Spacer(Modifier.width(10.dp))
        if (done) Box(Modifier.size(30.dp).clip(CircleShape).background(Blue), contentAlignment = Alignment.Center) {
            Icon(PipIcons.Check, "Done", tint = Color.White, modifier = Modifier.size(18.dp))
        } else Text("Allow", color = Blue, fontWeight = FontWeight.Bold)
    }
}

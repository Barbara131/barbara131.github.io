@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.pippet.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@Composable
private fun Chip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BlueSoft, selectedLabelColor = Blue),
    )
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("${ts.done} of ${ts.n} done", size = 30)
            Bar(ts.pct / 100f, height = 10)
            Note(
                when {
                    ts.met -> "Goal met: at least 80% done and every major task ticked."
                    ts.n == 0 -> "Add what you want done today. Pip's goal for you: 80%, and every major task."
                    else -> "Goal: 80% and every major task." +
                        (if (ts.majorsLeft.isNotEmpty()) " Major left: ${ts.majorsLeft.joinToString(", ") { it.text }}." else "") +
                        (if (ts.toEighty > 0) " ${ts.toEighty} more to reach 80%." else "")
                }
            )
        }

        if (!Store.planned) Card("What do you want done today?", tinted = true) {
            val have = Store.tasks.map { it.text.lowercase() }.toSet()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Store.suggestions.filter { it.text.lowercase() !in have }.forEach { s ->
                    Chip(false, "+ ${s.text}") { Store.addTask(s.text, s.major, s.link, s.goal) }
                }
            }
            Button(onClick = {
                Store.planned = true; Store.save()
                toast(ctx, "${ts.n} tasks today. Aim for at least ${ts.needed}, and every major one.")
            }, Modifier.fillMaxWidth()) { Text("That's my plan for today") }
        }

        if (Store.tasks.isNotEmpty()) Card {
            Store.tasks.sortedWith(compareBy<Task>({ it.done }, { !it.major })).forEach { t -> TaskRow(t) }
        }

        Card("Add a task") {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(80) }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("What do you want done?") }, singleLine = true, shape = RoundedCornerShape(14.dp)
            )
            Note("Who ticks it off?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf<Pair<String?, String>>(null to "Me", Grow.BIBLE to "Pip: Bible time", Grow.BOOK to "Pip: book time", Grow.PROJECT to "Pip: project time")
                    .forEach { (k, l) -> Chip(link == k, l) { link = k } }
            }
            if (link != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 15, 20, 30, 45, 60, 90).forEach { m -> Chip(goal == m, "$m min") { goal = m } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = major, onCheckedChange = { major = it })
                Spacer(Modifier.width(10.dp))
                Text("Major priority")
            }
            Button(onClick = {
                val k = link
                if (text.isNotBlank()) {
                    Store.addTask(text.trim(), major, k, goal)
                    toast(ctx, if (k != null) "Added. Pip ticks it off after $goal min ${Grow.doing(k)}." else "Added.")
                    text = ""; major = false
                }
            }, Modifier.fillMaxWidth()) { Text("Add task") }
        }
        Note("You can also tell Pip in the chat, or share a note from Samsung Notes (Share › Text › Add to Pip tasks). Unfinished tasks carry over to tomorrow.")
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
                    toast(ctx, if (s.met) "That's the goal for today!" else "${s.done} of ${s.n} done.")
                }
            },
            colors = CheckboxDefaults.colors(checkedColor = Blue)
        )
        Column(Modifier.weight(1f)) {
            Text(
                t.text, color = if (t.done) Muted else Ink,
                textDecoration = if (t.done) TextDecoration.LineThrough else null
            )
            val sub = listOfNotNull(
                if (t.major) "Major" else null,
                t.link?.let { k -> if (t.done) null else "${min(Store.growMin(k), t.goal)} of ${t.goal} min ${Grow.doing(k)}" }
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = Blue)
        }
        IconButton(onClick = { t.major = !t.major; Store.save() }) {
            Icon(if (t.major) PipIcons.Star else PipIcons.StarOutline, "Major priority", tint = if (t.major) Blue else Muted)
        }
        IconButton(onClick = { Store.tasks.remove(t); Store.save() }) { Icon(PipIcons.Close, "Delete task", tint = Muted) }
    }
}

// ---------------- Insights ----------------

@Composable
fun InsightsScreen(v: Int) {
    var range by remember { mutableStateOf("today") }
    Screen {
        Segmented(listOf("today" to "Today", "week" to "This week"), range) { range = it }

        Card(tinted = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PipPet(Store.mood(), Store.level(), Modifier.size(48.dp))
                Spacer(Modifier.width(8.dp))
                Heading("Pip's summary", color = BlueDeep)
            }
            (if (range == "today") Insights.today() else Insights.week()).forEach { line ->
                Row {
                    Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).background(Blue))
                    Spacer(Modifier.width(10.dp))
                    Text(line, color = Ink, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
        }

        if (range == "today") {
            Row {
                BigStat(fmtMin(Store.screenMinToday()), "Screen time", Modifier.weight(1f))
                BigStat(fmtMin(Store.growTotalMin()), "Growing", Modifier.weight(1f))
                BigStat("${Store.taskStat().pct}%", "Tasks", Modifier.weight(1f))
            }
            CategoryCard(Store.catsToday())
            val apps = Store.topApps(8)
            Card("Apps") {
                if (apps.isEmpty()) Note("No app time yet today.")
                apps.forEach { (n, m) -> UsageRow(n, m, apps.first().second) }
            }
            val sites = Store.topSites(6)
            Card("Websites") {
                when {
                    !Store.trackSites -> Note("Website tracking is off. Turn it on in Settings.")
                    sites.isEmpty() -> Note("No websites yet today. Pip counts sites in Chrome, Samsung Internet, Firefox, Edge and Brave.")
                    else -> sites.forEach { (n, m) -> UsageRow(n, m, sites.first().second, BlueMid) }
                }
            }
            Card("Through the day") {
                val maxH = max(1, Store.hourSec.max())
                Row(Modifier.fillMaxWidth().height(90.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Store.hourSec.forEach { s ->
                        Box(Modifier.weight(1f).fillMaxHeight((s / maxH.toFloat()).coerceAtLeast(0.02f)).clip(RoundedCornerShape(3.dp)).background(if (s > 0) Blue else BlueSoft))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach { Text(it, Modifier.weight(1f), fontSize = 11.sp, color = Muted) }
                }
            }
        } else {
            val days = Store.history.takeLast(6).map { LocalDate.parse(it.date) to it.screenMin } + (LocalDate.now() to Store.screenMinToday())
            Card("Screen time by day") {
                val maxD = max(1, days.maxOf { it.second })
                Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    days.forEach { (d, m) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(fmtMin(m).replace(" min", "m"), fontSize = 10.sp, color = Muted, maxLines = 1)
                            Box(Modifier.fillMaxWidth().height((m * 80 / maxD).coerceAtLeast(3).dp).clip(RoundedCornerShape(5.dp)).background(if (d == LocalDate.now()) Blue else BlueMid))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    days.forEach { (d, _) -> Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.weight(1f), fontSize = 11.sp, color = Muted) }
                }
            }
            val cats = mutableMapOf<String, Int>()
            Store.history.takeLast(6).forEach { d -> d.cats.forEach { (k, m) -> cats[k] = (cats[k] ?: 0) + m } }
            Store.catsToday().forEach { (k, m) -> cats[k] = (cats[k] ?: 0) + m }
            CategoryCard(cats)
            val apps = mutableMapOf<String, Int>()
            Store.history.takeLast(6).forEach { d -> d.apps.forEach { (k, m) -> apps[k] = (apps[k] ?: 0) + m } }
            Store.topApps(8).forEach { (k, m) -> apps[k] = (apps[k] ?: 0) + m }
            val top = apps.entries.sortedByDescending { it.value }.take(8)
            Card("Apps this week") {
                if (top.isEmpty()) Note("Nothing yet.")
                top.forEach { UsageRow(it.key, it.value, top.first().value) }
            }
        }
    }
}

@Composable
private fun CategoryCard(cats: Map<String, Int>) {
    val list = cats.entries.sortedByDescending { it.value }
    val total = max(1, list.sumOf { it.value })
    Card("Where the time went") {
        if (list.isEmpty()) { Note("Nothing yet."); return@Card }
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(50))) {
            list.forEach { (c, m) -> Box(Modifier.weight(max(0.01f, m / total.toFloat())).fillMaxHeight().background(catColors[c] ?: BlueMid)) }
        }
        list.forEach { (c, m) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(catColors[c] ?: BlueMid))
                Spacer(Modifier.width(10.dp))
                Text(c, Modifier.weight(1f), fontSize = 14.sp)
                Text("${fmtMin(m)} · ${m * 100 / total}%", fontSize = 14.sp, color = Muted)
            }
        }
    }
}

// ---------------- Progress ----------------

@Composable
fun ProgressScreen(v: Int) {
    var range by remember { mutableStateOf("30") }
    var search by remember { mutableStateOf("") }
    val days = when (range) { "30" -> 30L; "180" -> 182L; else -> 365L }
    val from = LocalDate.now().minusDays(days)
    val hist = Store.history.filter { LocalDate.parse(it.date) >= from }
    val ts = Store.taskStat()
    val todayDone = Store.tasks.filter { it.done }.map { DoneItem(Store.date, it.text, it.major) }
    val done = Store.doneLog.filter { LocalDate.parse(it.date) >= from } + todayDone
    val goalDays = hist.count { it.goalMet } + if (ts.met) 1 else 0
    val growHours = (hist.sumOf { it.growMin } + Store.growTotalMin()) / 60
    val avgScreen = (hist.map { it.screenMin } + Store.screenMinToday()).average().toInt()

    Screen {
        Segmented(listOf("30" to "30 days", "180" to "6 months", "365" to "1 year"), range) { range = it }
        Row {
            BigStat("${done.size}", "Tasks done", Modifier.weight(1f))
            BigStat("${done.count { it.major }}", "Major tasks", Modifier.weight(1f))
        }
        Row {
            BigStat("$goalDays", "Days goal met", Modifier.weight(1f))
            BigStat("${growHours}h", "Hours growing", Modifier.weight(1f))
        }
        Note("You've averaged ${fmtMin(avgScreen)} of screen time a day in this period.")

        Card("Tasks done each month") {
            val months = (11 downTo 0).map { LocalDate.now().minusMonths(it.toLong()).toString().substring(0, 7) }
            val all = Store.doneLog + todayDone
            val counts = months.map { m -> m to all.count { it.date.startsWith(m) } }
            val maxC = max(1, counts.maxOf { it.second })
            Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                counts.forEach { (_, c) ->
                    Box(Modifier.weight(1f).height((c * 100 / maxC).coerceAtLeast(3).dp).clip(RoundedCornerShape(4.dp)).background(if (c > 0) Blue else BlueSoft))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                months.forEach { m ->
                    Text(LocalDate.parse("$m-01").month.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), fontSize = 11.sp, color = Muted)
                }
            }
        }

        RewardCard()

        Card("Finished tasks") {
            OutlinedTextField(
                search, { search = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search") },
                singleLine = true, shape = RoundedCornerShape(14.dp)
            )
            val shown = done.asReversed().filter { search.isBlank() || it.text.contains(search, ignoreCase = true) }.take(80)
            if (shown.isEmpty()) Note("Finished tasks will collect here, day after day.")
            var lastMonth = ""
            shown.forEach { d ->
                val month = LocalDate.parse(d.date).let { "${it.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${it.year}" }
                if (month != lastMonth) {
                    lastMonth = month
                    Text(month, fontSize = 13.sp, color = Blue, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                }
                Row {
                    Text(d.text + if (d.major) " · major" else "", Modifier.weight(1f), fontSize = 14.sp)
                    Text(d.date.substring(5).replace('-', '/'), fontSize = 13.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun RewardCard() {
    var name by remember { mutableStateOf(Store.rewardName) }
    val year = LocalDate.now().year
    val got = Store.goalDaysThisYear()
    val target = Store.rewardTarget
    Card("Your $year reward", tinted = true) {
        OutlinedTextField(
            name, { name = it.take(60); Store.rewardName = it.trim(); Store.save() }, Modifier.fillMaxWidth(),
            placeholder = { Text("Something to look forward to") }, singleLine = true, shape = RoundedCornerShape(14.dp)
        )
        Note("Earn it with days where you hit your task goal.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(100, 150, 200, 250).forEach { n -> Chip(target == n, "$n days") { Store.rewardTarget = n; Store.save() } }
        }
        Bar(got / target.toFloat(), height = 10, track = Color.White)
        val left = max(0, target - got)
        val dayOfYear = LocalDate.now().dayOfYear
        val pace = if (got > 0) got / dayOfYear.toFloat() else 0f
        Text(
            when {
                Store.rewardClaimed -> "Claimed. Well done this year."
                left == 0 -> "You earned it! Enjoy ${Store.rewardName.ifBlank { "your reward" }}."
                pace > 0 -> {
                    val eta = LocalDate.now().plusDays((left / pace).toLong())
                    "$got of $target goal days. At this pace you'll get there " +
                        if (eta.year == year) "around ${eta.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${eta.dayOfMonth}." else "early next year. Keep going!"
                }
                else -> "$got of $target goal days so far."
            },
            fontSize = 14.sp, color = Ink
        )
        if (left == 0 && !Store.rewardClaimed) Button(onClick = { Store.rewardClaimed = true; Store.save() }) { Text("I claimed my reward") }
    }
}

// ---------------- Settings ----------------

@Composable
fun SettingsScreen(v: Int, a11yOn: Boolean) {
    val ctx = LocalContext.current
    var notifOk by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }
    var micOk by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micOk = it }
    var pickLimit by remember { mutableStateOf(false) }
    var pickBible by remember { mutableStateOf(false) }
    var book by remember { mutableStateOf(Store.bookName) }
    var proj by remember { mutableStateOf(Store.projectName) }

    Screen {
        Card("Setup", tinted = !a11yOn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pip in Accessibility", Modifier.weight(1f))
                Text(if (a11yOn) "On" else "Off", color = if (a11yOn) Blue else Muted, fontWeight = FontWeight.SemiBold)
            }
            if (!a11yOn) {
                Note("Pip needs this to see which app is open, count your time and put apps to bed. If the switch is greyed out: Settings › Apps › Pip › ⋮ › Allow restricted settings.")
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open Accessibility settings") }
            }
            if (Build.VERSION.SDK_INT >= 33) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Evening reminders", Modifier.weight(1f))
                if (notifOk) Text("On", color = Blue, fontWeight = FontWeight.SemiBold)
                else TextButton(onClick = { askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Talk to Pip out loud", Modifier.weight(1f))
                if (micOk) Text("On", color = Blue, fontWeight = FontWeight.SemiBold)
                else TextButton(onClick = { askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pip sits on your screen")
                    Note("Waits at the bottom of the app you're in. Drag it anywhere; long-press to send it away until you switch apps.")
                }
                Switch(Store.floatOn, { Store.floatOn = it; Store.save(); PipService.refreshFloat() })
            }
            if (Store.floatOn) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ask “is this helping?” after")
                    Note("Minutes in one feed app before Pip runs round the screen.")
                }
                OutlinedButton(onClick = { Store.checkInMin = (Store.checkInMin - 5).coerceAtLeast(10); Store.save() }, Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("−") }
                Text("${Store.checkInMin} min", Modifier.width(64.dp), fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                OutlinedButton(onClick = { Store.checkInMin = (Store.checkInMin + 5).coerceAtMost(60); Store.save() }, Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("+") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Track websites")
                    Note("Reads only the address bar in your browser to count time per site.")
                }
                Switch(Store.trackSites, { Store.trackSites = it; Store.save() })
            }
        }

        Card("App limits") {
            Note("Lowering a limit works right away. Raising one, or removing an app, only starts tomorrow.")
            Store.limits.keys.sortedBy { Store.label(it) }.forEach { p ->
                val cur = Store.limits[p] ?: 0
                val pend = Store.pending[p]
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Store.label(p), fontWeight = FontWeight.SemiBold)
                            Text("${Store.usedMin(p)} min used" + if (Store.isLocked(p)) " · asleep" else "", fontSize = 13.sp, color = Muted)
                        }
                        OutlinedButton(onClick = { Store.lower(p) }, enabled = cur > 5 || (pend ?: 0) > cur, modifier = Modifier.size(44.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("−") }
                        Text("$cur min", Modifier.width(64.dp), fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        OutlinedButton(onClick = {
                            Store.raise(p); toast(ctx, "Okay, but not today. ${Store.label(p)} gets ${Store.pending[p]} min from tomorrow.")
                        }, enabled = (pend?.takeIf { it > 0 } ?: cur) < 240, modifier = Modifier.size(44.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("+") }
                    }
                    if (pend != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (pend < 0) "Stops being limited tomorrow" else "From tomorrow: $pend min", Modifier.weight(1f), fontSize = 13.sp, color = Blue)
                        TextButton(onClick = { Store.pending.remove(p); Store.save() }) { Text("Cancel") }
                    } else TextButton(onClick = { Store.pending[p] = -1; Store.save() }) { Text("Stop limiting from tomorrow", color = Muted, fontSize = 13.sp) }
                }
            }
            OutlinedButton(onClick = { pickLimit = true }, Modifier.fillMaxWidth()) { Text("Add an app") }
        }

        Card("Where Pip sends you") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bible app")
                    Text(Store.biblePkg?.let { Store.label(it) } ?: "Not chosen", fontSize = 13.sp, color = Muted)
                }
                TextButton(onClick = { pickBible = true }) { Text(if (Store.biblePkg == null) "Choose" else "Change") }
            }
            OutlinedTextField(book, { book = it.take(60); if (it.isNotBlank()) { Store.bookName = it.trim(); Store.save() } },
                Modifier.fillMaxWidth(), label = { Text("Book you're reading") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            OutlinedTextField(proj, { proj = it.take(60); if (it.isNotBlank()) { Store.projectName = it.trim(); Store.save() } },
                Modifier.fillMaxWidth(), label = { Text("Project you're working on") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = Store.focusKind == null, onClick = { Store.startFocus(Grow.BOOK) }) { Text("Start reading") }
                OutlinedButton(enabled = Store.focusKind == null, onClick = { Store.startFocus(Grow.PROJECT) }) { Text("Start project") }
            }
        }
        TextButton(onClick = {
            Store.onboarded = false; Store.save()
            ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("show", "setup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }) { Text("Redo the setup questions") }
        Note("Everything Pip tracks stays on this phone.")
    }
    if (pickLimit) AppPicker(onDismiss = { pickLimit = false }, exclude = Store.limits.keys.toSet()) { p ->
        Store.addLimit(p); pickLimit = false
        toast(ctx, "${Store.label(p)} gets 30 minutes a day. You can lower it now.")
    }
    if (pickBible) AppPicker(onDismiss = { pickBible = false }) { p -> Store.biblePkg = p; Store.save(); pickBible = false }
}

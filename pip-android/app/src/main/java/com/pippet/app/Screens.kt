@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pippet.app

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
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

fun linkFor(text: String): String? {
    val s = text.lowercase()
    return when {
        s.contains("bible") || s.contains("scripture") || s.contains("devotion") -> Grow.BIBLE
        s.contains("project") || s.contains(Store.projectName.lowercase()) -> Grow.PROJECT
        s.contains("read") || s.contains("book") -> Grow.BOOK
        else -> null
    }
}

fun mmss(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

@Composable
fun TasksScreen(v: Int) {
    watchStore()
    val ctx = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = Store.timerId
    LaunchedEffect(running) {
        while (running != null) {
            delay(1000); now = System.currentTimeMillis()
            Store.checkTimer()?.let { t -> toast(ctx, "Time's up! Pip ticked off “${t.text}”."); PipVoice.speak("Time's up! I ticked off ${t.text}. Well done!") }
        }
    }
    val ts = Store.taskStat()
    val open = Store.tasks.filter { !it.done }.sortedBy { !it.major }
    val done = Store.tasks.filter { it.done }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bar(ts.pct / 100f, height = 8)
                    Store.yesterday()?.let { y -> if (y.tasksTotal > 0) Note("Yesterday: ${y.tasksDone} of ${y.tasksTotal} done. Each day starts with a fresh list.") }
                    Note(
                        when {
                            ts.n == 0 -> "Pip's goal for you: finish 80% of your list, and every starred task."
                            ts.met -> "Goal met for today. Pip is proud of you!"
                            ts.majorsLeft.isNotEmpty() -> "Next: “${ts.majorsLeft.first().text}”. Starred tasks must be done."
                            else -> "${ts.toEighty} more to reach 80%."
                        }
                    )
                }
            }
            if (Store.tasks.isEmpty()) item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PipPet(Mood.CURIOUS, Store.level(), Modifier.size(110.dp))
                    Heading("Nothing on your list yet", size = 20)
                    Text("Tap “Add task” to write down what you want done today.", color = Muted, textAlign = TextAlign.Center)
                }
            }
            items(open, key = { it.id }) { t -> TaskRow(t, now) }
            if (done.isNotEmpty()) {
                item { Text("Done", Modifier.padding(top = 10.dp), color = Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                items(done, key = { it.id }) { t -> TaskRow(t, now) }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = Blue, contentColor = Color.White,
            icon = { Icon(PipIcons.Plus, null) }, text = { Text("Add task", fontWeight = FontWeight.Bold) }
        )
    }
    if (adding) AddTaskSheet { adding = false }
}

@Composable
private fun TaskRow(t: Task, now: Long) {
    watchStore()
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val timing = Store.timerId == t.id
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (timing) BlueSoft else Color.White)
            .border(1.dp, if (timing) Blue else Line, shape)
            .combinedClickable(onClick = { menu = true }, onLongClick = { menu = true })
            .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = {
            t.done = !t.done
            if (t.done && timing) Store.timerId = null
            Store.save()
            if (t.done) {
                val s = Store.taskStat()
                toast(ctx, if (s.met) "That's your goal for today!" else "${s.done} of ${s.n} done.")
            }
        }) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (t.done) Blue else Color.Transparent)
                    .border(2.dp, if (t.done) Blue else BlueLine, CircleShape),
                contentAlignment = Alignment.Center
            ) { if (t.done) Icon(PipIcons.Check, "Done", tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                t.text, color = if (t.done) Muted else Ink, fontSize = 16.sp,
                textDecoration = if (t.done) TextDecoration.LineThrough else null
            )
            val meta = listOfNotNull(
                if (t.major) "★ Must do" else null,
                when {
                    timing -> "${mmss(Store.timerLeftSec())} left"
                    t.goal > 0 && t.link != null && !t.done -> "${min(Store.growMin(t.link!!), t.goal)} of ${t.goal} min"
                    t.goal > 0 -> "${t.goal} min"
                    else -> null
                }
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 13.sp, color = if (timing) Blue else Muted, fontWeight = if (timing) FontWeight.SemiBold else FontWeight.Normal)
        }
        if (!t.done && t.goal > 0) {
            if (timing) TextButton(onClick = { Store.stopTimer() }) { Text("Stop", fontWeight = FontWeight.Bold) }
            else IconButton(onClick = {
                when (t.link) {
                    Grow.BIBLE -> goTo(ctx, Grow.BIBLE)
                    else -> Store.startTimer(t)
                }
            }, modifier = Modifier.size(40.dp).clip(CircleShape).background(BlueSoft)) {
                Icon(PipIcons.Play, "Start timer", tint = Blue)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Color.White) {
            DropdownMenuItem(text = { Text(if (t.major) "Not a must-do" else "Make it a must-do ★") }, onClick = { t.major = !t.major; Store.save(); menu = false })
            if (t.done) DropdownMenuItem(text = { Text("Mark as not done") }, onClick = { t.done = false; Store.save(); menu = false })
            DropdownMenuItem(text = { Text("Delete", color = Color(0xFFDC2626)) }, onClick = {
                if (Store.timerId == t.id) Store.timerId = null
                Store.tasks.remove(t); Store.save(); menu = false
            })
        }
    }
}

@Composable
private fun AddTaskSheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var mins by remember { mutableIntStateOf(0) }
    var major by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(250); focus.requestFocus() }
    fun add() {
        if (text.isBlank()) return
        val t = Store.addTask(text.trim(), major, if (mins > 0) linkFor(text) else null, mins)
        Store.planned = true; Store.save()
        toast(ctx, "Added “${t.text}”.")
        onClose()
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color.White) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Heading("New task", size = 22)
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(80) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("What do you want done?") }, singleLine = true, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
                keyboardActions = KeyboardActions(onDone = { add() })
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Timer (optional)", fontWeight = FontWeight.SemiBold, color = Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 10, 15, 25, 30, 45, 60, 90).forEach { m -> Chip(mins == m, if (m == 0) "No timer" else "$m min") { mins = m } }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { major = !major }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Must do today", fontWeight = FontWeight.SemiBold, color = Ink)
                    Note("Pip won't call the day a win until it's done.")
                }
                Switch(major, { major = it })
            }
            Button(
                onClick = { add() }, enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(50)
            ) { Text("Add task", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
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
            TasksDayCard()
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
            TasksWeekCard()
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

/** Today's list so far, and how yesterday's list ended (tasks don't roll over, so missed ones show here). */
@Composable
private fun TasksDayCard() {
    val ts = Store.taskStat()
    val y = Store.yesterday()
    Card("Tasks") {
        if (ts.n == 0) Note("No tasks yet today.")
        else UsageRowText("Today", "${ts.done} of ${ts.n} done", ts.done / ts.n.toFloat())
        if (y != null && y.tasksTotal > 0) {
            UsageRowText("Yesterday", "${y.tasksDone} of ${y.tasksTotal} done", y.tasksDone / y.tasksTotal.toFloat())
            val missed = Store.doneLog.filter { it.date == y.date && !it.done }
            if (missed.isNotEmpty()) Note("Not done yesterday: " + missed.joinToString(", ") { it.text })
        }
    }
}

/** Done out of planned, for each of the last seven days. */
@Composable
private fun TasksWeekCard() {
    val days = Store.history.takeLast(6).map { Triple(LocalDate.parse(it.date), it.tasksDone, it.tasksTotal) } +
        Triple(LocalDate.now(), Store.taskStat().done, Store.taskStat().n)
    Card("Tasks each day") {
        if (days.all { it.third == 0 }) Note("No tasks yet this week.")
        else days.forEach { (d, dn, n) ->
            val label = if (d == LocalDate.now()) "Today" else d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            UsageRowText(label, if (n == 0) "No list" else "$dn of $n", if (n == 0) 0f else dn / n.toFloat())
        }
        val planned = days.sumOf { it.third }
        if (planned > 0) Note("This week: ${days.sumOf { it.second }} of $planned tasks done.")
    }
}

@Composable
private fun UsageRowText(name: String, value: String, frac: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(name, Modifier.weight(1f), fontSize = 14.sp)
            Text(value, fontSize = 14.sp, color = Muted)
        }
        Bar(frac.coerceIn(0f, 1f), height = 6)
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
    val done = Store.doneLog.filter { it.done && LocalDate.parse(it.date) >= from } + todayDone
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
            val all = Store.doneLog.filter { it.done } + todayDone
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

/** A titled white box of rows with thin lines between them. */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    watchStore()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), Modifier.padding(start = 6.dp), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(18.dp))) {
            content()
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(1.dp).background(Line))

/** One settings row: title, optional line underneath, something on the right. */
@Composable
private fun SRow(title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 16.sp)
            if (sub != null) Text(sub, color = Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

@Composable
private fun Value(text: String, on: Boolean = false) =
    Text(text, color = if (on) Blue else Muted, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)

@Composable
private fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit, minusOk: Boolean = true, plusOk: Boolean = true) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(BlueSoft),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onMinus, enabled = minusOk, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("−", fontSize = 20.sp) }
        Text(value, Modifier.widthIn(min = 54.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, color = Ink)
        TextButton(onClick = onPlus, enabled = plusOk, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("+", fontSize = 20.sp) }
    }
}

@Composable
private fun EditDialog(title: String, start: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color.White,
        title = { Heading(title, size = 20) },
        text = { OutlinedTextField(t, { t = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp)) },
        confirmButton = { TextButton(onClick = { if (t.isNotBlank()) onSave(t.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) } }
    )
}

/** Where the person adds their own Claude API key. It stays on the phone and is only sent to Anthropic. */
@Composable
private fun BrainDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(Store.apiKey) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color.White,
        title = { Heading("Pip's brain", size = 20) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("With a Claude API key, Pip understands what you say (even when the mic mishears), follows what you ask, remembers your conversations and talks about what's actually on your screen.", color = Ink, fontSize = 14.sp, lineHeight = 20.sp)
                Note("1. Go to console.anthropic.com and sign up. It's separate from the Claude app.\n2. Add a little credit under Billing.\n3. Open API keys, create a key, copy it and paste it here.\nWith the quick brain (the default) each message costs a fraction of a US cent; you can switch to the deep thinker after.")
                OutlinedTextField(
                    key, { key = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("sk-ant-…") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                )
                Note("Your key stays on this phone and is only sent to Anthropic.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (key.isNotBlank() && !key.startsWith("sk-ant-")) { toast(ctx, "That doesn't look like a Claude API key. It starts with sk-ant-"); return@TextButton }
                Store.apiKey = key; Store.save(); onDismiss()
                toast(ctx, if (key.isBlank()) "Pip is back to its simple brain." else "Pip's brain is on. Say hi!")
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (Store.apiKey.isNotBlank()) TextButton(onClick = { Store.apiKey = ""; Store.save(); onDismiss(); toast(ctx, "Key removed.") }) { Text("Remove key", color = Muted) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) }
            }
        }
    )
}

@Composable
private fun VoiceDialog(onDismiss: () -> Unit) {
    val voices = remember { PipVoice.voices() }
    var chosen by remember { mutableStateOf(Store.voiceName) }
    var pitch by remember { mutableFloatStateOf(Store.voicePitch) }
    val sample = "Hi${Store.hi()}! It's me, Pip. How is your day going? Shall we do something good with today?"
    var setup by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf(Store.azureKey) }
    var region by remember { mutableStateOf(Store.azureRegion) }
    fun pick(name: String) {
        chosen = name; Store.voiceName = name; Store.save(); PipVoice.applyVoice(); PipVoice.speak(sample)
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color.White,
        title = { Heading("Pip's voice", size = 20) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Nigerian voice (most human)", fontWeight = FontWeight.SemiBold, color = Ink)
                Note("Calm, natural Nigerian English voices from Microsoft. Needs a free Azure Speech key: see the steps below.")
                NaijaVoice.VOICES.forEach { (id, name) ->
                    val on = NaijaVoice.on && Store.azureVoice == id
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) BlueSoft else Color.Transparent)
                            .clickable { Store.azureVoice = id; Store.save(); if (NaijaVoice.on) PipVoice.speak(sample) else setup = true }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(name, Modifier.weight(1f), color = if (on) Blue else Ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        Icon(PipIcons.Play, "Play", tint = if (on) Blue else Muted, modifier = Modifier.size(20.dp))
                    }
                }
                NaijaVoice.problem.value?.let { Text(it, color = Color(0xFFDC2626), fontSize = 13.sp) }
                TextButton(onClick = { setup = !setup }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (NaijaVoice.on) "Change Azure key" else "Set up the Nigerian voice")
                }
                if (setup) {
                    Note("1. Sign up free at portal.azure.com.\n2. Create a resource › search “Speech” › Create. Pick the Free (F0) tier and any region near you.\n3. Open it › Keys and Endpoint. Copy Key 1 and the Location/Region (like “westeurope”).\nThe free tier covers a lot of talking each month. Pip\'s words (not yours) are sent to Microsoft to make the voice.")
                    OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("Key 1") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                    OutlinedTextField(region, { region = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("Region, e.g. westeurope") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            Store.azureKey = key; Store.azureRegion = region; Store.save(); setup = false
                            if (NaijaVoice.on) PipVoice.speak(sample)
                        }) { Text("Save and try it") }
                        if (Store.azureKey.isNotBlank()) TextButton(onClick = {
                            Store.azureKey = ""; Store.azureRegion = ""; key = ""; region = ""; Store.save(); setup = false
                        }) { Text("Use phone voice", color = Muted) }
                    }
                }
                Text("Phone voices", fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(top = 6.dp))
                Note(if (NaijaVoice.on) "Used only if the Nigerian voice can't be reached." else "Tap a voice to hear it. Nigerian (NG) voices are listed first when your phone has them.")
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    if (voices.isEmpty()) item { Text("No voices found. Install “Speech Services by Google” from the Play Store for the best voices.", color = Muted) }
                    items(voices.size) { i ->
                        val v = voices[i]
                        val on = v.name == chosen || (chosen.isEmpty() && i == 0)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) BlueSoft else Color.Transparent)
                                .clickable { pick(v.name) }.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(PipVoice.label(v, i), Modifier.weight(1f), color = if (on) Blue else Ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                            Icon(PipIcons.Play, "Play", tint = if (on) Blue else Muted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Text("Higher or lower", fontWeight = FontWeight.SemiBold, color = Ink)
                Slider(
                    value = pitch, onValueChange = { pitch = it }, valueRange = 0.8f..1.5f,
                    onValueChangeFinished = { Store.voicePitch = pitch; Store.save(); PipVoice.applyVoice(); PipVoice.speak(sample) }
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
fun SettingsScreen(v: Int, a11yOn: Boolean) {
    watchStore()
    val ctx = LocalContext.current
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    var notifOk by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)) }
    var micOk by remember { mutableStateOf(granted(Manifest.permission.RECORD_AUDIO)) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micOk = it }
    var dialog by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Group("You") {
            SRow("Your name", onClick = { dialog = "name" }) { Value(Store.userName.ifBlank { "Add" }) }
            Divider()
            SRow("Pip's voice", "Choose how Pip sounds", onClick = { dialog = "voice" }) { Value("Change", on = true) }
        }

        Group("Pip's brain") {
            SRow(
                "Smart conversations",
                if (Mind.on) "On. Pip understands what you say and talks back like a friend, using Claude."
                else "Add your Claude API key so Pip really understands you, follows instructions and gets specific.",
                onClick = { dialog = "brain" }
            ) { Value(if (Mind.on) "On" else "Set up", on = !Mind.on) }
            if (Mind.on) {
                Divider()
                listOf(
                    Triple("fast", "Quick and cheap", "Claude Haiku. Fast replies, a fraction of a cent each."),
                    Triple("smart", "Deep thinker", "Claude Opus. Understands more, slower, about 1 to 2 cents a message."),
                ).forEach { (k, title, sub) ->
                    SRow(title, sub, onClick = { Store.aiModel = k; Store.save() }) {
                        RadioButton(selected = Store.aiModel == k, onClick = { Store.aiModel = k; Store.save() })
                    }
                }
            }
        }

        Group("Pip on your screen") {
            SRow("Show Pip over other apps", "Drag Pip anywhere. Long-press to send it away until you switch apps.") {
                Switch(Store.floatOn, { Store.floatOn = it; Store.save(); PipService.refreshFloat() })
            }
            if (Store.floatOn) {
                Divider()
                SRow("Ask “is this helping?” after", "Time in one feed app") {
                    Stepper("${Store.checkInMin} min",
                        onMinus = { Store.checkInMin = (Store.checkInMin - 5).coerceAtLeast(10); Store.save() },
                        onPlus = { Store.checkInMin = (Store.checkInMin + 5).coerceAtMost(60); Store.save() })
                }
            }
        }

        Group("App limits") {
            val apps = Store.limits.keys.sortedBy { Store.label(it) }
            apps.forEachIndexed { i, p ->
                val cur = Store.limits[p] ?: 0
                val pend = Store.pending[p]
                if (i > 0) Divider()
                SRow(
                    Store.label(p),
                    "${Store.usedMin(p)} of $cur min used today" + when {
                        pend == null -> ""
                        pend < 0 -> "\nNo limit from tomorrow"
                        else -> "\n$pend min from tomorrow"
                    },
                    onClick = { dialog = "app:$p" }
                ) {
                    Stepper("$cur min",
                        onMinus = { Store.lower(p) },
                        onPlus = { Store.raise(p); toast(ctx, "Okay, but not today. ${Store.label(p)} gets ${Store.pending[p]} min from tomorrow.") },
                        minusOk = cur > 5 || (pend ?: 0) > cur, plusOk = (pend?.takeIf { it > 0 } ?: cur) < 240)
                }
            }
            if (apps.isNotEmpty()) Divider()
            SRow("Add an app", onClick = { dialog = "limit" }) { Icon(PipIcons.Plus, null, tint = Blue) }
        }
        Note("Lowering a limit works right away. Raising or removing one only starts tomorrow. Tap an app for more.")

        Group("Where Pip sends you") {
            SRow("Bible app", onClick = { dialog = "bible" }) { Value(Store.biblePkg?.let { Store.label(it) } ?: "Choose", on = Store.biblePkg == null) }
            Divider()
            SRow("Book you're reading", onClick = { dialog = "book" }) { Value(Store.bookName) }
            Divider()
            SRow("Project you're working on", onClick = { dialog = "project" }) { Value(Store.projectName) }
            Divider()
            SRow("Change your setup answers", onClick = {
                Store.onboarded = false; Store.save()
                ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("show", "setup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }) { Icon(PipIcons.Chevron, null, tint = Muted) }
        }

        Group("Permissions") {
            SRow("See which app is open", "Accessibility") {
                if (a11yOn) Value("On", on = true)
                else TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Turn on") }
            }
            Divider()
            SRow("Microphone", "So you can talk to Pip") {
                if (micOk) Value("On", on = true) else TextButton(onClick = { askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow") }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                Divider()
                SRow("Evening reminder", "A check on your list at 8 PM") {
                    if (notifOk) Value("On", on = true) else TextButton(onClick = { askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow") }
                }
            }
        }

        Group("Privacy") {
            SRow("Track websites", "Reads only the address bar in your browser to count time per site.") {
                Switch(Store.trackSites, { Store.trackSites = it; Store.save() })
            }
            Divider()
            SRow("Let Pip see what you're watching", "In feed apps (social, video, browsers, news, games) Pip reads a few words on screen when it checks in or you talk to it. Never in chats, text boxes or passwords.") {
                Switch(Store.readScreen, { Store.readScreen = it; Store.save() })
            }
        }
        Note(
            if (Mind.on) "Your usage stays on this phone. When you talk to Pip, what you say, your tasks, today's usage and those on-screen words are sent to Claude (Anthropic) to write Pip's reply."
            else "Everything Pip tracks stays on this phone."
        )

        // Deliberately quiet: small and grey at the very bottom.
        Text(
            "Log out", color = Color(0xFFB6BDC8), fontSize = 13.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp))
                .clickable { dialog = "logout" }.padding(horizontal = 12.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(8.dp))
    }

    when (dialog) {
        "name" -> EditDialog("Your name", Store.userName, { Store.userName = it; Store.save() }) { dialog = null }
        "book" -> EditDialog("Book you're reading", Store.bookName, { Store.bookName = it; Store.save() }) { dialog = null }
        "project" -> EditDialog("Project you're working on", Store.projectName, { Store.projectName = it; Store.save() }) { dialog = null }
        "voice" -> VoiceDialog { dialog = null }
        "brain" -> BrainDialog { dialog = null }
        "bible" -> AppPicker(onDismiss = { dialog = null }) { p -> Store.biblePkg = p; Store.save(); dialog = null }
        "limit" -> AppPicker(onDismiss = { dialog = null }, exclude = Store.limits.keys.toSet()) { p ->
            Store.addLimit(p); dialog = null
            toast(ctx, "${Store.label(p)} gets 30 minutes a day. You can lower it now.")
        }
        else -> if (dialog?.startsWith("app:") == true) {
            val p = dialog!!.removePrefix("app:")
            val pend = Store.pending[p]
            AlertDialog(
                onDismissRequest = { dialog = null }, containerColor = Color.White,
                title = { Heading(Store.label(p), size = 20) },
                text = {
                    Text(
                        when {
                            pend == null -> "Stop limiting ${Store.label(p)}? To keep you honest, this starts tomorrow. Today's limit stays."
                            pend < 0 -> "${Store.label(p)} stops being limited tomorrow."
                            else -> "${Store.label(p)} gets $pend min from tomorrow."
                        }, color = Ink
                    )
                },
                confirmButton = {
                    if (pend == null) TextButton(onClick = {
                        Store.pending[p] = -1; Store.save(); dialog = null
                        toast(ctx, "From tomorrow, Pip stops limiting ${Store.label(p)}.")
                    }) { Text("Stop limiting from tomorrow") }
                    else TextButton(onClick = { Store.pending.remove(p); Store.save(); dialog = null; toast(ctx, "Change for tomorrow cancelled.") }) {
                        Text("Cancel this change")
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Close", color = Muted) } }
            )
        }
    }
    when (dialog) {
        "logout" -> AlertDialog(
            onDismissRequest = { dialog = null }, containerColor = Color.White,
            title = { Heading("Log out of Pip?", size = 20) },
            text = { Text("This erases your tasks, progress, limits and chats on this phone, and starts setup again. It can't be undone.", color = Ink) },
            confirmButton = {
                TextButton(onClick = {
                    Store.reset()
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    android.os.Process.killProcess(android.os.Process.myPid())
                }) { Text("Erase and log out", color = Color(0xFFDC2626)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
        )
    }
}

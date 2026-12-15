package com.pippet.app

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Pip's four faces: on track, been here a while, too long, time to go off. */
enum class Mood { HAPPY, CURIOUS, WORRIED, SLEEPY }

class Task(val id: Long, var text: String, var major: Boolean, var done: Boolean, var link: String?, var goal: Int)

/** One finished day, kept for the long-term Progress screen. App and site maps hold minutes, keyed by name. */
class DayRecord(
    val date: String, val screenMin: Int, val scrollMin: Int, val limitMin: Int, val limitHit: Boolean,
    val growMin: Int, val taskPct: Int, val tasksDone: Int, val tasksTotal: Int, val goalMet: Boolean,
    val apps: Map<String, Int>, val sites: Map<String, Int>, val cats: Map<String, Int>,
)

/** A task from a finished day: [done] false means it was left unticked when the day ended. */
class DoneItem(val date: String, val text: String, val major: Boolean, val done: Boolean = true)

class ChatMsg(val fromPip: Boolean, val text: String)

class Sugg(val text: String, val link: String?, val goal: Int, val major: Boolean)

object Grow {
    const val BIBLE = "bible"
    const val BOOK = "book"
    const val PROJECT = "project"
    const val TASKS = "tasks"
    const val WALK = "walk"
    val ALL = listOf(BIBLE, BOOK, PROJECT)
    /** Places Pip can send you, chosen during setup. */
    val CHANNELS = listOf(BIBLE, BOOK, PROJECT, TASKS, WALK)
    fun doing(k: String) = when (k) {
        BIBLE -> "in the Bible"
        BOOK -> "reading"
        else -> "on the project"
    }
}

class TaskStat(val n: Int, val done: Int, val pct: Int, val majorsLeft: List<Task>) {
    val met get() = n > 0 && pct >= 80 && majorsLeft.isEmpty()
    val needed get() = ceil(n * 0.8).toInt()
    val toEighty get() = max(0, needed - done)
}

fun fmtMin(m: Int) = if (m >= 60) "${m / 60}h ${m % 60}m" else "$m min"

fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$n$suffix"
}

fun hourLabel(h: Int): String {
    val x = ((h % 24) + 24) % 24
    return when { x == 0 -> "12 AM"; x < 12 -> "$x AM"; x == 12 -> "12 PM"; else -> "${x - 12} PM" }
}

fun stageOf(level: Int) = when { level < 3 -> 0; level < 6 -> 1; else -> 2 }
val stageNames = listOf("Baby", "Kid", "Grown")

/** Everything Pip remembers. One process; the UI and the accessibility service both use it on the main thread. */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context
    private var loaded = false

    /** Bumped on every save so Compose screens redraw. */
    val version = mutableIntStateOf(0)

    var date = ""
    val limits = mutableMapOf<String, Int>()      // package -> minutes per day
    val pending = mutableMapOf<String, Int>()     // package -> minutes from tomorrow (-1 = stop limiting)
    val usedSec = mutableMapOf<String, Int>()     // limited apps only
    val appSec = mutableMapOf<String, Int>()      // every app, today
    val siteSec = mutableMapOf<String, Int>()     // websites, today
    val hourSec = IntArray(24)
    val opens = mutableMapOf<String, Int>()
    val tries = mutableMapOf<String, Int>()
    val warned = mutableMapOf<String, MutableSet<Int>>()
    val growSec = mutableMapOf<String, Int>()
    var xp = 0
    var streak = 0
    var planned = false
    var eveSent = false
    var trackSites = true
    var bookName = "My book"
    var projectName = "My project"
    var biblePkg: String? = null
    var focusKind: String? = null
    var focusStart = 0L
    val tasks = mutableListOf<Task>()
    val history = mutableListOf<DayRecord>()
    val doneLog = mutableListOf<DoneItem>()
    val chat = mutableListOf<ChatMsg>()
    var report: String? = null
    var reportGain = 0
    var nextId = 1L
    var rewardName = ""
    var rewardTarget = 200
    var rewardYear = LocalDate.now().year
    var rewardClaimed = false
    var onboarded = false
    var userName = ""
    val why = mutableListOf<String>()             // reasons chosen at setup
    val channels = mutableListOf<String>()        // where Pip sends you, in order
    var floatOn = true                            // Pip sits over other apps
    var checkInMin = 20                           // minutes in one app before Pip asks "is this helping?"
    var voiceName = ""                            // chosen text-to-speech voice ("" = Pip picks)
    var voicePitch = 1.1f
    var timerId: Long? = null                     // task whose timer is running
    var timerStart = 0L
    var apiKey = ""                               // the person's own Claude API key ("" = Pip's simple offline brain)
    var azureKey = ""                             // the person's Azure Speech key, for the Nigerian voice
    var azureRegion = ""                          // e.g. "eastus"
    var azureVoice = "en-NG-EzinneNeural"
    var aiModel = "fast"                           // "fast" (Claude Haiku, cheap) or "smart" (Claude Opus)
    var readScreen = true                         // Pip may read the words on screen when it checks in or you talk to it
    val notes = mutableListOf<String>()           // things you asked Pip to remember
    var greetedOn = ""                            // day Pip last said good morning in the chat

    /** Not saved: "I'm resting" quiets nudges for a few minutes. */
    var snoozeUntil = 0L
    private val labelCache = mutableMapOf<String, String>()
    private val catCache = mutableMapOf<String, String>()

    val suggestions = listOf(
        Sugg("Morning Bible reading", Grow.BIBLE, 15, true),
        Sugg("Read my book", Grow.BOOK, 20, false),
        Sugg("Work on my project", Grow.PROJECT, 60, true),
        Sugg("Go for a walk", null, 0, false),
        Sugg("Tidy my room", null, 0, false),
        Sugg("Call family", null, 0, false),
    )

    fun init(ctx: Context) {
        if (loaded) return
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("pip", Context.MODE_PRIVATE)
        loaded = true
        load()
        if (date.isEmpty()) {
            date = today()
            save()
        }
        ensureToday()
    }

    fun today(): String = LocalDate.now().toString()
    fun bump() { version.intValue++ }

    fun label(pkg: String): String = labelCache.getOrPut(pkg) {
        try {
            val pm = app.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    private val known = mapOf(
        "com.zhiliaoapp.musically" to "Social", "com.ss.android.ugc.trill" to "Social", "com.instagram.android" to "Social",
        "com.facebook.katana" to "Social", "com.snapchat.android" to "Social", "com.twitter.android" to "Social",
        "com.instagram.barcelona" to "Social", "com.reddit.frontpage" to "Social", "com.pinterest" to "Social",
        "com.google.android.youtube" to "Video", "com.netflix.mediaclient" to "Video", "com.amazon.avod.thirdpartyclient" to "Video",
        "com.android.chrome" to "Browsing", "com.sec.android.app.sbrowser" to "Browsing", "org.mozilla.firefox" to "Browsing",
        "com.opera.browser" to "Browsing", "com.brave.browser" to "Browsing", "com.microsoft.emmx" to "Browsing",
        "com.whatsapp" to "Messaging", "org.telegram.messenger" to "Messaging", "com.google.android.apps.messaging" to "Messaging",
        "com.samsung.android.messaging" to "Messaging", "com.google.android.gm" to "Messaging",
        "com.samsung.android.app.notes" to "Productive", "com.google.android.keep" to "Productive",
    )

    fun categoryOf(p: String): String {
        if (p == biblePkg) return "Growing"
        known[p]?.let { return it }
        return catCache.getOrPut(p) {
            try {
                when (app.packageManager.getApplicationInfo(p, 0).category) {
                    ApplicationInfo.CATEGORY_SOCIAL -> "Social"
                    ApplicationInfo.CATEGORY_VIDEO -> "Video"
                    ApplicationInfo.CATEGORY_GAME -> "Games"
                    ApplicationInfo.CATEGORY_NEWS -> "News"
                    ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productive"
                    else -> "Other"
                }
            } catch (e: Exception) { "Other" }
        }
    }

    // ---------- numbers ----------
    fun level() = 1 + xp / 100
    fun isLimited(p: String) = limits.containsKey(p)
    fun isLocked(p: String): Boolean {
        val l = limits[p] ?: return false
        return (usedSec[p] ?: 0) >= l * 60
    }
    fun leftMin(p: String): Int {
        val l = limits[p] ?: return 0
        return max(0, l * 60 - (usedSec[p] ?: 0) + 59) / 60
    }
    fun usedMin(p: String) = (usedSec[p] ?: 0) / 60
    fun growMin(k: String): Int {
        var s = growSec[k] ?: 0
        if (focusKind == k) s += ((System.currentTimeMillis() - focusStart) / 1000).toInt().coerceAtLeast(0)
        return s / 60
    }
    fun growTotalMin() = Grow.ALL.sumOf { growMin(it) }
    fun scrollTotalMin() = usedSec.values.sum() / 60
    fun screenMinToday() = appSec.values.sum() / 60
    /** Yesterday's record, if Pip was running then. */
    fun yesterday(): DayRecord? = history.lastOrNull()?.takeIf { it.date == LocalDate.now().minusDays(1).toString() }

    fun topApps(n: Int): List<Pair<String, Int>> =
        appSec.entries.sortedByDescending { it.value }.take(n).map { label(it.key) to it.value / 60 }.filter { it.second > 0 }
    fun topSites(n: Int): List<Pair<String, Int>> =
        siteSec.entries.sortedByDescending { it.value }.take(n).map { it.key to it.value / 60 }.filter { it.second > 0 }
    fun catsToday(): Map<String, Int> =
        appSec.entries.groupBy({ categoryOf(it.key) }, { it.value }).mapValues { it.value.sum() / 60 }.filter { it.value > 0 }

    fun taskStat(): TaskStat {
        val n = tasks.size
        val d = tasks.count { it.done }
        return TaskStat(n, d, if (n == 0) 0 else d * 100 / n, tasks.filter { it.major && !it.done })
    }

    fun goalDaysThisYear(): Int {
        val y = LocalDate.now().year.toString()
        return history.count { it.goalMet && it.date.startsWith(y) } + if (taskStat().met) 1 else 0
    }

    private fun worst(): Pair<String?, Float> {
        var r = 0f
        var p: String? = null
        for ((k, l) in limits) {
            val x = (usedSec[k] ?: 0) / (l * 60f)
            if (x > r) { r = x; p = k }
        }
        return p to r
    }

    fun mood(): Mood {
        val r = worst().second
        return when { r >= 1f -> Mood.SLEEPY; r >= .8f -> Mood.WORRIED; r >= .5f -> Mood.CURIOUS; else -> Mood.HAPPY }
    }

    /** Where Pip sends you, in the order you chose. Everything if you skipped that question. */
    fun myChannels(): List<String> = channels.ifEmpty { Grow.CHANNELS }

    fun hi() = if (userName.isBlank()) "" else ", $userName"

    fun moodLine(): String {
        val (p, r) = worst()
        val n = p?.let { label(it) } ?: ""
        return when {
            p == null || r < .5f -> "Feeling bouncy"
            r < .8f -> "Over halfway through $n"
            r < 1f -> "Yawning… $n is almost done"
            else -> "$n is asleep till tomorrow"
        }
    }

    // ---------- chat ----------
    fun addChat(fromPip: Boolean, text: String) {
        chat.add(ChatMsg(fromPip, text))
        while (chat.size > 80) chat.removeAt(0)
        save()
    }

    // ---------- limits ----------
    fun addLimit(p: String, minutes: Int = 30) { limits[p] = minutes; pending.remove(p); save() }

    /** Lowering is immediate. */
    fun lower(p: String) {
        val cur = limits[p] ?: return
        val pend = pending[p]
        if (pend != null && pend > cur) {
            val next = pend - 5
            if (next <= cur) pending.remove(p) else pending[p] = next
        } else {
            limits[p] = max(5, cur - 5)
            pending.remove(p)
        }
        save()
    }

    /** Raising only starts tomorrow. */
    fun raise(p: String) {
        val cur = limits[p] ?: return
        val base = pending[p]?.takeIf { it > 0 } ?: cur
        pending[p] = min(240, base + 5)
        save()
    }

    // ---------- tasks ----------
    fun addTask(text: String, major: Boolean, link: String?, goal: Int): Task {
        val t = Task(nextId++, text, major, false, link, goal.coerceAtLeast(0))
        tasks.add(t)
        save()
        return t
    }

    fun importLines(text: String): Int {
        val have = tasks.map { it.text.lowercase() }.toMutableSet()
        val bullet = Regex("^(\\[[ xX]?\\]|[-*•·☐☑✓✔]|\\d+[.)])\\s*")
        var n = 0
        text.lines()
            .map { it.trim().replace(bullet, "").trim() }
            .filter { it.isNotEmpty() && it.length <= 120 }
            .forEach { if (have.add(it.lowercase())) { tasks.add(Task(nextId++, it, false, false, null, 0)); n++ } }
        if (n > 0) save()
        return n
    }

    /** Ticks off tasks linked to Bible, book or project time once their goal is reached. */
    fun autoTick(): List<Task> {
        val done = tasks.filter { t -> !t.done && t.link != null && t.goal > 0 && growMin(t.link!!) >= t.goal }
        if (done.isNotEmpty()) { done.forEach { it.done = true }; save() }
        return done
    }

    // ---------- focus timers ----------
    // ---------- task timers ----------
    fun timerTask(): Task? = timerId?.let { id -> tasks.firstOrNull { it.id == id } }
    fun timerLeftSec(): Int {
        val t = timerTask() ?: return 0
        return (t.goal * 60 - ((System.currentTimeMillis() - timerStart) / 1000).toInt()).coerceAtLeast(0)
    }
    fun startTimer(t: Task) { timerId = t.id; timerStart = System.currentTimeMillis(); save() }
    fun stopTimer() { timerId = null; save() }

    /** Ticks off the task whose timer has run out. Returns it once. */
    fun checkTimer(): Task? {
        val t = timerTask() ?: run { if (timerId != null) { timerId = null; save() }; return null }
        if (timerLeftSec() > 0) return null
        t.done = true; timerId = null; save()
        return t
    }

    /** "Log out": forget everything on this phone and start again from setup. */
    fun reset() {
        prefs.edit().clear().commit()
    }

    fun startFocus(k: String) { focusKind = k; focusStart = System.currentTimeMillis(); save() }

    fun endFocus(): Int {
        val k = focusKind ?: return 0
        val sec = ((System.currentTimeMillis() - focusStart) / 1000).toInt().coerceIn(0, 12 * 3600)
        growSec[k] = (growSec[k] ?: 0) + sec
        focusKind = null
        save()
        return sec / 60
    }

    // ---------- day rollover ----------
    fun ensureToday() { if (loaded && date != today()) newDay() }

    private fun newDay() {
        endFocus()
        val before = level()
        val ts = taskStat()
        val gm = growTotalMin()
        val hit = limits.keys.filter { isLocked(it) }
        history.add(
            DayRecord(
                date, screenMinToday(), scrollTotalMin(), limits.values.sum(), hit.isNotEmpty(), gm, ts.pct, ts.done, ts.n, ts.met,
                topApps(8).toMap(), topSites(8).toMap(), catsToday()
            )
        )
        while (history.size > 800) history.removeAt(0)
        // Every task belongs to its own day: done ones and missed ones are both kept for Insights.
        tasks.forEach { doneLog.add(DoneItem(date, it.text, it.major, it.done)) }
        while (doneLog.size > 5000) doneLog.removeAt(0)

        var gain = 0
        val sb = StringBuilder()
        if (limits.isNotEmpty()) {
            gain += (limits.size - hit.size) * 20 + hit.size * 5
            if (hit.isEmpty()) { gain += 15; streak++ } else streak = 0
            sb.append(
                if (hit.isEmpty()) "You stayed under every limit. Streak: $streak days. "
                else "I had to put ${hit.joinToString(" and ") { label(it) }} to bed. The streak starts again today. "
            )
        }
        val gxp = min(40, gm / 2)
        gain += gxp
        sb.append("You spent ${fmtMin(gm)} growing.")
        if (ts.n > 0) {
            if (ts.met) { gain += 25; sb.append(" Tasks: ${ts.done} of ${ts.n}, every major one done!") }
            else {
                val missed = tasks.filter { !it.done }.take(3).joinToString(", ") { "“${it.text}”" }
                sb.append(" Tasks: ${ts.done} of ${ts.n} done. Not done: $missed.")
            }
        }
        xp += gain
        if (level() > before) sb.append(" I reached level ${level()}!")
        for ((p, v) in pending) {
            if (v < 0) { limits.remove(p); sb.append(" ${label(p)} is no longer limited.") }
            else if (limits.containsKey(p) && v != limits[p]) { limits[p] = v; sb.append(" ${label(p)} is now $v min.") }
        }
        pending.clear()
        report = sb.toString()
        reportGain = gain
        tasks.clear()
        timerId = null
        usedSec.clear(); appSec.clear(); siteSec.clear(); hourSec.fill(0)
        opens.clear(); tries.clear(); warned.clear(); growSec.clear()
        planned = false
        eveSent = false
        if (rewardYear != LocalDate.now().year) { rewardYear = LocalDate.now().year; rewardClaimed = false }
        date = today()
        save()
    }

    // ---------- persistence ----------
    private fun Map<String, Int>.toJson() = JSONObject().also { o -> forEach { (k, v) -> o.put(k, v) } }
    private fun JSONObject.intoMap(m: MutableMap<String, Int>) { m.clear(); keys().forEach { m[it] = optInt(it) } }
    private fun JSONObject?.toMap(): Map<String, Int> {
        val m = mutableMapOf<String, Int>(); this?.intoMap(m); return m
    }

    fun save() {
        if (!loaded) return
        val o = JSONObject()
        o.put("date", date); o.put("xp", xp); o.put("streak", streak); o.put("planned", planned); o.put("eveSent", eveSent)
        o.put("trackSites", trackSites)
        o.put("book", bookName); o.put("project", projectName); o.put("bible", biblePkg ?: "")
        o.put("focusKind", focusKind ?: ""); o.put("focusStart", focusStart)
        o.put("report", report ?: ""); o.put("reportGain", reportGain); o.put("nextId", nextId)
        o.put("rewardName", rewardName); o.put("rewardTarget", rewardTarget); o.put("rewardYear", rewardYear); o.put("rewardClaimed", rewardClaimed)
        o.put("onboarded", onboarded); o.put("userName", userName); o.put("floatOn", floatOn); o.put("checkIn", checkInMin)
        o.put("why", JSONArray(why)); o.put("channels", JSONArray(channels))
        o.put("voice", voiceName); o.put("pitch", voicePitch.toDouble()); o.put("timerId", timerId ?: -1L); o.put("timerStart", timerStart)
        o.put("limits", limits.toJson()); o.put("pending", pending.toJson()); o.put("used", usedSec.toJson())
        o.put("apps", appSec.toJson()); o.put("sites", siteSec.toJson()); o.put("hours", JSONArray(hourSec.toList()))
        o.put("opens", opens.toJson()); o.put("tries", tries.toJson()); o.put("grow", growSec.toJson())
        o.put("warned", JSONObject().also { w -> warned.forEach { (k, v) -> w.put(k, JSONArray(v.toList())) } })
        o.put("tasks", JSONArray().also { a ->
            tasks.forEach { t ->
                a.put(JSONObject().put("id", t.id).put("t", t.text).put("major", t.major).put("done", t.done).put("link", t.link ?: "").put("goal", t.goal))
            }
        })
        o.put("hist", JSONArray().also { a ->
            history.forEach { h ->
                a.put(
                    JSONObject().put("date", h.date).put("screen", h.screenMin).put("scroll", h.scrollMin).put("limit", h.limitMin)
                        .put("hit", h.limitHit).put("grow", h.growMin).put("tasks", h.taskPct).put("done", h.tasksDone)
                        .put("total", h.tasksTotal).put("met", h.goalMet)
                        .put("apps", h.apps.toJson()).put("sites", h.sites.toJson()).put("cats", h.cats.toJson())
                )
            }
        })
        o.put("doneLog", JSONArray().also { a -> doneLog.forEach { d -> a.put(JSONObject().put("d", d.date).put("t", d.text).put("m", d.major).put("x", d.done)) } })
        o.put("apiKey", apiKey); o.put("azKey", azureKey); o.put("azRegion", azureRegion); o.put("azVoice", azureVoice); o.put("aiModel", aiModel); o.put("readScreen", readScreen); o.put("greetedOn", greetedOn); o.put("notes", JSONArray(notes))
        o.put("chat", JSONArray().also { a -> chat.forEach { c -> a.put(JSONObject().put("p", c.fromPip).put("t", c.text)) } })
        prefs.edit().putString("state", o.toString()).apply()
        version.intValue++
    }

    private fun load() {
        val s = prefs.getString("state", null) ?: return
        val o = try { JSONObject(s) } catch (e: Exception) { return }
        date = o.optString("date"); xp = o.optInt("xp"); streak = o.optInt("streak")
        planned = o.optBoolean("planned"); eveSent = o.optBoolean("eveSent"); trackSites = o.optBoolean("trackSites", true)
        bookName = o.optString("book", "My book"); projectName = o.optString("project", "My project")
        biblePkg = o.optString("bible").ifEmpty { null }
        focusKind = o.optString("focusKind").ifEmpty { null }; focusStart = o.optLong("focusStart")
        report = o.optString("report").ifEmpty { null }; reportGain = o.optInt("reportGain"); nextId = o.optLong("nextId", 1L)
        rewardName = o.optString("rewardName"); rewardTarget = o.optInt("rewardTarget", 200)
        rewardYear = o.optInt("rewardYear", LocalDate.now().year); rewardClaimed = o.optBoolean("rewardClaimed")
        onboarded = o.optBoolean("onboarded"); userName = o.optString("userName"); floatOn = o.optBoolean("floatOn", true)
        checkInMin = o.optInt("checkIn", 20)
        apiKey = o.optString("apiKey"); azureKey = o.optString("azKey"); azureRegion = o.optString("azRegion"); azureVoice = o.optString("azVoice", "en-NG-EzinneNeural"); aiModel = o.optString("aiModel", "fast"); readScreen = o.optBoolean("readScreen", true); greetedOn = o.optString("greetedOn")
        o.optJSONArray("notes")?.let { a -> notes.clear(); for (i in 0 until a.length()) notes.add(a.optString(i)) }
        voiceName = o.optString("voice"); voicePitch = o.optDouble("pitch", 1.1).toFloat()
        timerId = o.optLong("timerId", -1L).takeIf { it >= 0 }; timerStart = o.optLong("timerStart")
        o.optJSONArray("why")?.let { a -> why.clear(); for (i in 0 until a.length()) why.add(a.optString(i)) }
        o.optJSONArray("channels")?.let { a -> channels.clear(); for (i in 0 until a.length()) channels.add(a.optString(i)) }
        o.optJSONObject("limits")?.intoMap(limits); o.optJSONObject("pending")?.intoMap(pending)
        o.optJSONObject("used")?.intoMap(usedSec); o.optJSONObject("apps")?.intoMap(appSec); o.optJSONObject("sites")?.intoMap(siteSec)
        o.optJSONArray("hours")?.let { a -> for (i in 0 until min(24, a.length())) hourSec[i] = a.optInt(i) }
        o.optJSONObject("opens")?.intoMap(opens); o.optJSONObject("tries")?.intoMap(tries); o.optJSONObject("grow")?.intoMap(growSec)
        warned.clear()
        o.optJSONObject("warned")?.let { w ->
            w.keys().forEach { k -> val a = w.getJSONArray(k); warned[k] = (0 until a.length()).map { a.getInt(it) }.toMutableSet() }
        }
        tasks.clear()
        o.optJSONArray("tasks")?.let { a ->
            for (i in 0 until a.length()) {
                val t = a.getJSONObject(i)
                tasks.add(Task(t.getLong("id"), t.getString("t"), t.optBoolean("major"), t.optBoolean("done"), t.optString("link").ifEmpty { null }, t.optInt("goal")))
            }
        }
        history.clear()
        o.optJSONArray("hist")?.let { a ->
            for (i in 0 until a.length()) {
                val h = a.getJSONObject(i)
                history.add(
                    DayRecord(
                        h.getString("date"), h.optInt("screen"), h.optInt("scroll"), h.optInt("limit"), h.optBoolean("hit"),
                        h.optInt("grow"), h.optInt("tasks"), h.optInt("done"), h.optInt("total"), h.optBoolean("met"),
                        h.optJSONObject("apps").toMap(), h.optJSONObject("sites").toMap(), h.optJSONObject("cats").toMap()
                    )
                )
            }
        }
        doneLog.clear()
        o.optJSONArray("doneLog")?.let { a ->
            for (i in 0 until a.length()) { val d = a.getJSONObject(i); doneLog.add(DoneItem(d.getString("d"), d.getString("t"), d.optBoolean("m"), d.optBoolean("x", true))) }
        }
        chat.clear()
        o.optJSONArray("chat")?.let { a ->
            for (i in 0 until a.length()) { val c = a.getJSONObject(i); chat.add(ChatMsg(c.optBoolean("p"), c.optString("t"))) }
        }
    }

    // ---------- sample data, only used to take screenshots of debug builds ----------
    fun seedDemo() {
        val names = mapOf(
            "com.zhiliaoapp.musically" to "TikTok", "com.google.android.youtube" to "YouTube", "com.android.chrome" to "Chrome",
            "com.instagram.android" to "Instagram", "com.whatsapp" to "WhatsApp", "com.sirma.mobile.bible.android" to "Bible",
            "com.samsung.android.app.notes" to "Samsung Notes"
        )
        labelCache.putAll(names)
        biblePkg = "com.sirma.mobile.bible.android"
        limits.clear(); limits["com.zhiliaoapp.musically"] = 30; limits["com.instagram.android"] = 20
        usedSec.clear(); usedSec["com.zhiliaoapp.musically"] = 24 * 60; usedSec["com.instagram.android"] = 9 * 60
        appSec.clear()
        appSec.putAll(mapOf(
            "com.zhiliaoapp.musically" to 24 * 60, "com.google.android.youtube" to 41 * 60, "com.android.chrome" to 33 * 60,
            "com.instagram.android" to 9 * 60, "com.whatsapp" to 27 * 60, "com.sirma.mobile.bible.android" to 15 * 60,
            "com.samsung.android.app.notes" to 6 * 60
        ))
        siteSec.clear(); siteSec.putAll(mapOf("youtube.com" to 14 * 60, "google.com" to 8 * 60, "medium.com" to 6 * 60, "bbc.com" to 5 * 60))
        hourSec.fill(0)
        listOf(7 to 18, 8 to 9, 12 to 14, 13 to 6, 18 to 12, 19 to 10, 21 to 38, 22 to 48).forEach { (h, m) -> hourSec[h] = m * 60 }
        growSec.clear(); growSec[Grow.BIBLE] = 15 * 60; growSec[Grow.BOOK] = 22 * 60
        onboarded = true; userName = "Sam"; why.clear(); why.add("stop doom-scrolling")
        channels.clear(); channels.addAll(listOf(Grow.BIBLE, Grow.BOOK, Grow.PROJECT, Grow.TASKS))
        xp = 340; streak = 3; planned = true; bookName = "The Pursuit of God"; projectName = "Portfolio site"
        tasks.clear()
        tasks.add(Task(1, "Morning Bible reading", true, true, Grow.BIBLE, 15))
        tasks.add(Task(2, "Work on portfolio site", true, false, Grow.PROJECT, 60))
        tasks.add(Task(3, "Read 20 minutes", false, true, Grow.BOOK, 20))
        tasks.add(Task(4, "Call mum", false, true, null, 0))
        tasks.add(Task(5, "Go for a walk", false, false, null, 0))
        nextId = 6
        history.clear(); doneLog.clear()
        val start = LocalDate.now().minusDays(200)
        val rnd = java.util.Random(7)
        val sample = listOf("Morning Bible reading", "Read 20 minutes", "Work on portfolio site", "Go for a walk", "Call family", "Tidy my room", "Plan the week", "Gym session")
        for (i in 0 until 200) {
            val d = start.plusDays(i.toLong()).toString()
            val total = 4 + rnd.nextInt(3)
            val done = (total * (0.55 + rnd.nextDouble() * 0.45)).toInt().coerceAtMost(total)
            val met = done * 100 / total >= 80 && rnd.nextInt(5) > 0
            val screen = 150 + rnd.nextInt(120) - i / 3
            history.add(DayRecord(d, screen, 30 + rnd.nextInt(25), 50, rnd.nextInt(4) == 0, 20 + rnd.nextInt(40), done * 100 / total, done, total, met,
                mapOf("TikTok" to 30, "YouTube" to 40), mapOf("youtube.com" to 12), mapOf("Social" to 45, "Video" to 40, "Growing" to 25)))
            for (k in 0 until done) doneLog.add(DoneItem(d, sample[(i + k) % sample.size], k == 0))
        }
        rewardName = "A new hardcover book set"; rewardTarget = 200; rewardYear = LocalDate.now().year
        chat.clear()
        chat.add(ChatMsg(true, "Good morning! Yesterday you stayed under every limit. What do you want done today?"))
        chat.add(ChatMsg(false, "Add work on portfolio site for an hour, major"))
        chat.add(ChatMsg(true, "Added “Work on portfolio site” as a major task. I'll tick it off after 60 min on the project."))
        chat.add(ChatMsg(false, "How am I doing?"))
        chat.add(ChatMsg(true, "3 of 5 tasks done (60%). Still to do: “Work on portfolio site”, it's major. You've grown 37 min and scrolled 33 min. Do the project next."))
        report = null
        save()
    }
}

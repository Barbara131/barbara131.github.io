package com.pippet.app

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class Mood { HAPPY, OK, SLEEPY, SLEEP, SAD }

class Task(val id: Long, var text: String, var major: Boolean, var done: Boolean, var link: String?, var goal: Int)

class DayRecord(val date: String, val scrollMin: Int, val limitMin: Int, val limitHit: Boolean, val growMin: Int, val taskPct: Int)

class Sugg(val text: String, val link: String?, val goal: Int, val major: Boolean)

object Grow {
    const val BIBLE = "bible"
    const val BOOK = "book"
    const val PROJECT = "project"
    val ALL = listOf(BIBLE, BOOK, PROJECT)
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

fun stageOf(level: Int) = when { level < 3 -> 0; level < 6 -> 1; else -> 2 }
val stageNames = listOf("Baby", "Kid", "Grown")

/** Everything Pip remembers. Lives in one process; both the UI and the accessibility service use it on the main thread. */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context
    private var loaded = false

    /** Bumped on every save so Compose screens redraw. */
    val version = mutableIntStateOf(0)

    var date = ""
    val limits = mutableMapOf<String, Int>()      // package -> minutes per day
    val pending = mutableMapOf<String, Int>()     // package -> minutes from tomorrow (-1 = stop limiting)
    val usedSec = mutableMapOf<String, Int>()
    val opens = mutableMapOf<String, Int>()
    val tries = mutableMapOf<String, Int>()
    val warned = mutableMapOf<String, MutableSet<Int>>()
    val growSec = mutableMapOf<String, Int>()
    var xp = 0
    var streak = 0
    var planned = false
    var eveSent = false
    var bookName = "My book"
    var projectName = "My project"
    var biblePkg: String? = null
    var focusKind: String? = null
    var focusStart = 0L
    val tasks = mutableListOf<Task>()
    val history = mutableListOf<DayRecord>()
    var report: String? = null
    var reportGain = 0
    var nextId = 1L

    /** Not saved: "I'm resting" quiets nudges for a few minutes. */
    var snoozeUntil = 0L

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

    fun label(pkg: String): String = try {
        val pm = app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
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

    fun taskStat(): TaskStat {
        val n = tasks.size
        val d = tasks.count { it.done }
        return TaskStat(n, d, if (n == 0) 0 else d * 100 / n, tasks.filter { it.major && !it.done })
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
        return when { r >= 1f -> Mood.SLEEP; r >= .8f -> Mood.SLEEPY; r >= .5f -> Mood.OK; else -> Mood.HAPPY }
    }

    fun moodLine(): String {
        val (p, r) = worst()
        val n = p?.let { label(it) } ?: ""
        return when {
            p == null || r < .5f -> "Pip is bouncy. Plenty of time left today."
            r < .8f -> "Pip is content. Over halfway through $n."
            r < 1f -> "Pip is yawning… $n is almost done for today."
            else -> "Shh. Pip tucked $n into bed until tomorrow."
        }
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
    fun addTask(text: String, major: Boolean, link: String?, goal: Int) {
        tasks.add(Task(nextId++, text, major, false, link, if (link == null) 0 else goal))
        save()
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
        history.add(DayRecord(date, scrollTotalMin(), limits.values.sum(), hit.isNotEmpty(), gm, ts.pct))
        while (history.size > 6) history.removeAt(0)

        var gain = 0
        val sb = StringBuilder()
        if (limits.isNotEmpty()) {
            gain += (limits.size - hit.size) * 20 + hit.size * 5
            if (hit.isEmpty()) { gain += 15; streak++ } else streak = 0
            sb.append(
                if (hit.isEmpty()) "You stayed under every limit. Streak: $streak days. "
                else "Pip had to put ${hit.joinToString(" and ") { label(it) }} to bed. The streak starts again today. "
            )
        }
        val gxp = min(40, gm / 2)
        gain += gxp
        sb.append("You spent ${fmtMin(gm)} growing (+$gxp XP).")
        if (ts.n > 0) {
            if (ts.met) { gain += 25; sb.append(" Tasks: ${ts.done} of ${ts.n}, every major one done. +25 XP!") }
            else sb.append(" Tasks: ${ts.done} of ${ts.n} (${ts.pct}%). Unfinished ones carry over to today.")
        }
        xp += gain
        if (level() > before) sb.append(" Pip reached level ${level()}!")
        for ((p, v) in pending) {
            if (v < 0) { limits.remove(p); sb.append(" ${label(p)} is no longer limited.") }
            else if (limits.containsKey(p) && v != limits[p]) { limits[p] = v; sb.append(" ${label(p)} is now $v min.") }
        }
        pending.clear()
        report = sb.toString()
        reportGain = gain
        tasks.removeAll { it.done }
        usedSec.clear(); opens.clear(); tries.clear(); warned.clear(); growSec.clear()
        planned = false
        eveSent = false
        date = today()
        save()
    }

    // ---------- persistence ----------
    private fun Map<String, Int>.toJson() = JSONObject().also { o -> forEach { (k, v) -> o.put(k, v) } }
    private fun JSONObject.intoMap(m: MutableMap<String, Int>) { m.clear(); keys().forEach { m[it] = optInt(it) } }

    fun save() {
        if (!loaded) return
        val o = JSONObject()
        o.put("date", date); o.put("xp", xp); o.put("streak", streak); o.put("planned", planned); o.put("eveSent", eveSent)
        o.put("book", bookName); o.put("project", projectName); o.put("bible", biblePkg ?: "")
        o.put("focusKind", focusKind ?: ""); o.put("focusStart", focusStart)
        o.put("report", report ?: ""); o.put("reportGain", reportGain); o.put("nextId", nextId)
        o.put("limits", limits.toJson()); o.put("pending", pending.toJson()); o.put("used", usedSec.toJson())
        o.put("opens", opens.toJson()); o.put("tries", tries.toJson()); o.put("grow", growSec.toJson())
        o.put("warned", JSONObject().also { w -> warned.forEach { (k, v) -> w.put(k, JSONArray(v.toList())) } })
        o.put("tasks", JSONArray().also { a ->
            tasks.forEach { t ->
                a.put(JSONObject().put("id", t.id).put("t", t.text).put("major", t.major).put("done", t.done).put("link", t.link ?: "").put("goal", t.goal))
            }
        })
        o.put("hist", JSONArray().also { a ->
            history.forEach { h ->
                a.put(JSONObject().put("date", h.date).put("scroll", h.scrollMin).put("limit", h.limitMin).put("hit", h.limitHit).put("grow", h.growMin).put("tasks", h.taskPct))
            }
        })
        prefs.edit().putString("state", o.toString()).apply()
        version.intValue++
    }

    private fun load() {
        val s = prefs.getString("state", null) ?: return
        val o = try { JSONObject(s) } catch (e: Exception) { return }
        date = o.optString("date"); xp = o.optInt("xp"); streak = o.optInt("streak")
        planned = o.optBoolean("planned"); eveSent = o.optBoolean("eveSent")
        bookName = o.optString("book", "My book"); projectName = o.optString("project", "My project")
        biblePkg = o.optString("bible").ifEmpty { null }
        focusKind = o.optString("focusKind").ifEmpty { null }; focusStart = o.optLong("focusStart")
        report = o.optString("report").ifEmpty { null }; reportGain = o.optInt("reportGain"); nextId = o.optLong("nextId", 1L)
        o.optJSONObject("limits")?.intoMap(limits); o.optJSONObject("pending")?.intoMap(pending)
        o.optJSONObject("used")?.intoMap(usedSec); o.optJSONObject("opens")?.intoMap(opens)
        o.optJSONObject("tries")?.intoMap(tries); o.optJSONObject("grow")?.intoMap(growSec)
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
                history.add(DayRecord(h.getString("date"), h.optInt("scroll"), h.optInt("limit"), h.optBoolean("hit"), h.optInt("grow"), h.optInt("tasks")))
            }
        }
    }
}

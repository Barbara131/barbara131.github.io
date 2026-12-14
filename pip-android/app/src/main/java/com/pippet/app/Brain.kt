package com.pippet.app

import android.content.Context
import java.time.LocalTime

/**
 * Pip's conversation. Runs entirely on the phone: it understands a handful of everyday phrasings
 * (add a task, I finished…, how am I doing, summary, start reading…) and answers from Store.
 */
object Brain {
    val quickReplies = listOf("How am I doing?", "Plan my day", "Summary", "Start reading", "Read the Bible")

    fun greeting(): String {
        val h = LocalTime.now().hour
        val hello = when { h < 12 -> "Good morning!"; h < 17 -> "Good afternoon!"; else -> "Good evening!" }
        val ts = Store.taskStat()
        val report = Store.report?.let { " $it" } ?: ""
        Store.report = null
        val ask = if (ts.n == 0) " What do you want done today? Say something like “add call mum, major”."
        else " You have ${ts.n} tasks today. Ask me “plan my day” and I'll put them in order."
        return hello + report + ask
    }

    private val addRx = Regex("^(?:please )?(?:add(?: a)?(?: task)?(?: to)?|remind me to|i (?:need|want|have) to|to ?do:?|new task:?)\\s+(.+)$")
    private val doneRx = Regex("^(?:i )?(?:just )?(?:did|done|finished|completed|ticked off|tick off|tick|check off|mark)\\s+(?:with )?(.+?)(?: as done| done)?$")
    private val minRx = Regex("(\\d+)\\s*(?:min|mins|minutes)")
    private val hourRx = Regex("(?:an|one|1)\\s*hour")

    fun reply(ctx: Context, raw: String): String {
        val s = raw.trim().lowercase().trimEnd('.', '!', '?')
        if (s.isEmpty()) return "I'm listening."

        addRx.find(s)?.let { return addTask(raw.trim(), it.groupValues[1]) }

        if (Store.focusKind != null && Regex("\\b(stop|i'm done|im done|finished reading|done reading|done working|end)\\b").containsMatchIn(s)) {
            val k = Store.focusKind!!
            val m = Store.endFocus()
            val ticked = Store.autoTick()
            return "Nice work: ${fmtMin(m)} ${if (k == Grow.BOOK) "of reading" else "on your project"}." +
                (if (ticked.isNotEmpty()) " I ticked off “${ticked.first().text}” for you." else "")
        }

        doneRx.find(s)?.let { m ->
            val t = match(m.groupValues[1])
            if (t != null) {
                t.done = true; Store.save()
                val st = Store.taskStat()
                return "Ticked off “${t.text}”. ${st.done} of ${st.n} done." +
                    if (st.met) " That's your goal for today!" else st.majorsLeft.firstOrNull()?.let { " Next major one: “${it.text}”." } ?: ""
            }
        }

        return when {
            has(s, "hello", "hi pip", "hey", "good morning", "good evening") || s == "hi" -> greeting()
            has(s, "thank") -> "Anytime. I'm proud of you."
            has(s, "how am i doing", "status", "how's my day", "hows my day", "progress today") -> status()
            has(s, "summary", "insight", "analytics", "what did i do", "report", "screen time", "how long") -> Insights.today().joinToString(" ")
            has(s, "this week", "my week") -> Insights.week().joinToString(" ")
            has(s, "plan", "what should i do", "prioriti", "what next", "what's next") -> plan()
            has(s, "bible", "scripture", "devotion") -> { goTo(ctx, Grow.BIBLE); "Opening your Bible app. I'll count the time." }
            has(s, "read", "book") -> { Store.startFocus(Grow.BOOK); "Timer started for “${Store.bookName}”. Put the phone down; say “I'm done” when you finish." }
            has(s, "project", "work on", "focus") -> { Store.startFocus(Grow.PROJECT); "Timer started for “${Store.projectName}”. I'll keep the feeds quiet." }
            has(s, "reward", "goal for the year", "year") -> reward()
            has(s, "limit", "time left", "how much time") -> limits()
            has(s, "tasks", "my list", "to do", "todo") -> list()
            else -> "I can add tasks (“add read 20 minutes”), tick them off (“I finished the walk”), start a reading or project timer, open your Bible app, or tell you how your day is going."
        }
    }

    private fun has(s: String, vararg words: String) = words.any { s.contains(it) }

    private fun addTask(original: String, body: String): String {
        var text = body
        val major = Regex("\\b(major|important|priority|must do)\\b").containsMatchIn(text)
        text = text.replace(Regex(",?\\s*(it's |its |this is )?(a )?\\b(major|important|priority|must do)\\b"), "").trim().trimEnd(',', '.')
        val link = when {
            text.contains("bible") || text.contains("scripture") || text.contains("devotion") -> Grow.BIBLE
            text.contains("project") -> Grow.PROJECT
            text.contains("read") || text.contains("book") -> Grow.BOOK
            else -> null
        }
        val goal = minRx.find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?: if (hourRx.containsMatchIn(text)) 60 else when (link) { Grow.BIBLE -> 15; Grow.BOOK -> 20; Grow.PROJECT -> 60; else -> 0 }
        text = text.replace(Regex("\\s*(for )?(an|one|1) hour"), "").trim()
        // Keep the person's own capitalisation for the task text.
        val start = original.lowercase().indexOf(text.take(12))
        val nice = if (start >= 0) original.substring(start, (start + text.length).coerceAtMost(original.length)) else text
        val t = Store.addTask(nice.replaceFirstChar { it.uppercase() }, major, link, goal)
        return "Added “${t.text}”" + (if (major) " as a major task" else "") + "." +
            (if (link != null) " I'll tick it off after $goal min ${Grow.doing(link)}." else "")
    }

    /** Finds the task the person most likely meant. */
    private fun match(q: String): Task? {
        val open = Store.tasks.filter { !it.done }
        open.firstOrNull { it.text.lowercase().contains(q) || q.contains(it.text.lowercase()) }?.let { return it }
        val words = q.split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (words.isEmpty()) return null
        return open.maxByOrNull { t -> t.text.lowercase().split(Regex("\\W+")).count { it in words } }
            ?.takeIf { t -> t.text.lowercase().split(Regex("\\W+")).count { it in words } > 0 }
    }

    private fun status(): String {
        val st = Store.taskStat()
        val tasks = if (st.n == 0) "No tasks yet today." else "${st.done} of ${st.n} tasks done (${st.pct}%)."
        val major = st.majorsLeft.firstOrNull()?.let { " Still to do: “${it.text}”, it's major." } ?: ""
        val time = " You've grown ${fmtMin(Store.growTotalMin())} and spent ${fmtMin(Store.screenMinToday())} on your phone."
        val next = when {
            st.met -> " Goal met. Rest well!"
            st.majorsLeft.isNotEmpty() -> " Do that one next."
            st.toEighty > 0 -> " ${st.toEighty} more to reach 80%."
            else -> ""
        }
        return tasks + major + time + next
    }

    private fun plan(): String {
        val open = Store.tasks.filter { !it.done }
        if (open.isEmpty()) return if (Store.tasks.isEmpty()) "Your list is empty. Tell me what you want done today." else "Everything's done. Time to rest!"
        val ordered = open.sortedWith(compareBy({ !it.major }, { it.link == null }))
        val steps = ordered.take(5).mapIndexed { i, t -> "${i + 1}. ${t.text}" + if (t.major) " (major)" else "" }
        return "Here's the order I'd go in: " + steps.joinToString("; ") + ". Start with “${ordered.first().text}”."
    }

    private fun reward(): String {
        if (Store.rewardName.isBlank()) return "You haven't picked a reward for this year yet. Set one in the Progress tab."
        val got = Store.goalDaysThisYear()
        val left = (Store.rewardTarget - got).coerceAtLeast(0)
        return if (left == 0) "You've earned “${Store.rewardName}”! Go enjoy it."
        else "$got of ${Store.rewardTarget} goal days toward “${Store.rewardName}”. $left to go."
    }

    private fun limits(): String {
        if (Store.limits.isEmpty()) return "No apps are limited yet. Add some in Settings."
        return Store.limits.keys.joinToString(" ") { p ->
            if (Store.isLocked(p)) "${Store.label(p)} is asleep till tomorrow." else "${Store.label(p)}: ${Store.leftMin(p)} min left."
        }
    }

    private fun list(): String {
        if (Store.tasks.isEmpty()) return "No tasks yet. Tell me one, like “add go for a walk”."
        return Store.tasks.joinToString("; ") { (if (it.done) "✓ " else "") + it.text + if (it.major) " (major)" else "" }
    }
}

/** Plain-language summaries for the Insights screen and for chat. */
object Insights {
    fun today(): List<String> {
        val out = mutableListOf<String>()
        val screen = Store.screenMinToday()
        val past = Store.history.takeLast(7).map { it.screenMin }.filter { it > 0 }
        val avg = if (past.isNotEmpty()) past.average().toInt() else 0
        if (screen == 0) out += "Nothing tracked yet today. Make sure Pip is switched on in Accessibility settings."
        else out += "You've been on your phone for ${fmtMin(screen)} today" + when {
            avg == 0 -> "."
            screen > avg + 10 -> ", ${fmtMin(screen - avg)} more than usual."
            screen < avg - 10 -> ", ${fmtMin(avg - screen)} less than usual. Nice."
            else -> ", about your usual."
        }
        val cats = Store.catsToday().entries.sortedByDescending { it.value }
        cats.firstOrNull { it.key != "Growing" }?.let { (c, m) ->
            val top = Store.appSec.filter { Store.categoryOf(it.key) == c }.maxByOrNull { it.value }
            out += "Most of it went to ${c.lowercase()} (${fmtMin(m)})" + (top?.let { ", mostly ${Store.label(it.key)}." } ?: ".")
        }
        val peak = Store.hourSec.indices.maxByOrNull { Store.hourSec[it] }
        if (peak != null && Store.hourSec[peak] >= 600) out += "Your busiest hour was ${hourLabel(peak)} to ${hourLabel(peak + 1)}."
        Store.topSites(1).firstOrNull()?.let { (d, m) -> out += "On the web, $d took the most time ($m min)." }
        val grow = Store.growTotalMin()
        out += if (grow == 0) "You haven't spent time growing yet. Even 10 minutes in the Bible counts."
        else "You grew for ${fmtMin(grow)}."
        val st = Store.taskStat()
        if (st.n > 0) out += when {
            st.met -> "Task goal met: ${st.done} of ${st.n}."
            st.majorsLeft.isNotEmpty() -> "${st.done} of ${st.n} tasks done. Do “${st.majorsLeft.first().text}” next, it's major."
            else -> "${st.done} of ${st.n} tasks done, ${st.toEighty} more to reach 80%."
        }
        Store.yesterday()?.takeIf { it.tasksTotal > 0 }?.let { y -> out += "Yesterday you finished ${y.tasksDone} of ${y.tasksTotal} tasks." }
        out += tip(peak, cats.filter { it.key == "Social" || it.key == "Video" }.sumOf { it.value }, grow)
        return out
    }

    private fun tip(peak: Int?, feeds: Int, grow: Int): String {
        val limited = Store.limits.keys.maxByOrNull { Store.usedSec[it] ?: 0 }
        return when {
            peak != null && peak >= 21 && Store.hourSec[peak] >= 900 -> "Tip: put the phone down by ${hourLabel(peak)} tonight. That's when scrolling peaks."
            feeds >= 90 && limited != null -> "Tip: lower ${Store.label(limited)} by 5 minutes a day this week."
            grow == 0 -> "Tip: start tomorrow with the Bible before opening any other app."
            else -> "Tip: keep the big task first. You do best before your busiest hour."
        }
    }

    fun week(): List<String> {
        val days = Store.history.takeLast(6)
        if (days.isEmpty()) return listOf("I'll have a weekly summary after your first full day with me.")
        val screens = days.map { it.screenMin } + Store.screenMinToday()
        val out = mutableListOf<String>()
        out += "This week you averaged ${fmtMin(screens.average().toInt())} a day on your phone."
        val prev = Store.history.dropLast(6).takeLast(7)
        if (prev.size >= 5) {
            val diff = screens.average() - prev.map { it.screenMin }.average()
            out += if (diff < -5) "That's ${fmtMin(-diff.toInt())} a day less than the week before. Keep it up."
            else if (diff > 5) "That's ${fmtMin(diff.toInt())} a day more than the week before."
            else "About the same as the week before."
        }
        val best = days.minByOrNull { it.screenMin }
        best?.let { out += "Your calmest day was ${java.time.LocalDate.parse(it.date).dayOfWeek.name.lowercase().replaceFirstChar { c -> c.uppercase() }} (${fmtMin(it.screenMin)})." }
        val apps = mutableMapOf<String, Int>()
        days.forEach { d -> d.apps.forEach { (k, v) -> apps[k] = (apps[k] ?: 0) + v } }
        apps.maxByOrNull { it.value }?.let { out += "${it.key} took the most time: ${fmtMin(it.value)} over the week." }
        val goal = days.count { it.goalMet } + if (Store.taskStat().met) 1 else 0
        out += "You met your task goal on $goal of ${days.size + 1} days and grew for ${fmtMin(days.sumOf { it.growMin } + Store.growTotalMin())}."
        return out
    }
}

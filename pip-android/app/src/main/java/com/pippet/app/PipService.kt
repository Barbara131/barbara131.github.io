package com.pippet.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.time.LocalTime

/**
 * Watches which app is in front (window changes) and how you scroll in the apps you limit.
 * In browsers it reads the address bar. In feed apps (social, video, browsing, news, games) it can read
 * a few visible words when Pip checks in or you talk to it, so Pip can be specific. Never in messaging
 * apps, password fields or text boxes, and it can be switched off in Settings.
 */
class PipService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var power: PowerManager
    private val ignore = mutableSetOf("com.android.systemui")

    private var current: String? = null
    private val leftAt = mutableMapOf<String, Long>()
    private var sessionPkg: String? = null
    private var sessionSec = 0
    private var nextNudge = NUDGE_EVERY
    private var swipes = 0
    private var backs = 0
    private var swipeNudged = false
    private var backNudged = false
    private var lastSwipe = 0L
    private var lastBack = 0L
    private var lastBlock = 0L
    private var ticks = 0
    private var site: String? = null
    private val launchers = mutableSetOf<String>()
    private var floater: Floater? = null
    private var stayPkg: String? = null
    private var staySec = 0               // seconds in the current app without leaving
    private var nextCheck = 0             // when Pip next checks in, in staySec
    private var tucked: String? = null    // app where you long-pressed Pip away
    private var offered: String? = null   // place Pip last suggested

    private val tick = object : Runnable {
        override fun run() {
            step()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.init(this)
        power = getSystemService(PowerManager::class.java)
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { ignore.add(it.packageName) }
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .forEach { launchers.add(it.activityInfo.packageName) }
        floater = Floater(this).also { f ->
            f.onHeard = { heard, alts -> answer(heard, alts) }
            f.onTuck = { tucked = current; f.hide(); say("Okay, I'll give you space in this app.") }
        }
        instance = this
        Mind.giveSpace = { m -> Store.snoozeUntil = System.currentTimeMillis() + m * 60_000L; nextCheck = staySec + m * 60 }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onDestroy() {
        instance = null
        floater?.destroy()
        handler.removeCallbacks(tick)
        Store.save()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg == packageName) {
                    // Pip's own floating window and listening screen don't count as switching apps.
                    val cls = e.className?.toString() ?: return
                    if (!cls.endsWith("Activity") || cls.endsWith("TalkActivity")) return
                }
                if (pkg !in ignore) onForeground(pkg)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (pkg == current && Store.isLimited(pkg)) onScroll(e)
        }
    }

    private fun onForeground(pkg: String) {
        if (pkg == current) return
        val now = System.currentTimeMillis()
        current?.let { leftAt[it] = now }
        current = pkg
        val awayAny = now - (leftAt[pkg] ?: 0L)
        if (pkg != stayPkg || awayAny > 60_000) { stayPkg = pkg; staySec = 0; nextCheck = 10 * 60 }
        if (pkg != tucked) tucked = null
        updateFloat()
        if (!Store.isLimited(pkg)) return

        val away = now - (leftAt[pkg] ?: 0L)
        if (pkg != sessionPkg || away > 60_000) {
            sessionPkg = pkg; sessionSec = 0; nextNudge = NUDGE_EVERY
            swipes = 0; backs = 0; swipeNudged = false; backNudged = false
        }
        if (Store.isLocked(pkg)) {
            Store.tries[pkg] = (Store.tries[pkg] ?: 0) + 1
            Store.save()
            block(pkg)
            return
        }
        if (away > 30_000) {
            val n = (Store.opens[pkg] ?: 0) + 1
            Store.opens[pkg] = n
            Store.save()
            if (n >= 3) say("That's the ${ordinal(n)} time you've opened ${Store.label(pkg)} today. Pip noticed.")
        }
    }

    private fun onScroll(e: AccessibilityEvent) {
        if (Build.VERSION.SDK_INT < 28) return
        val dy = e.scrollDeltaY
        val now = System.currentTimeMillis()
        if (dy > 0 && now - lastSwipe > 700) {
            swipes++; lastSwipe = now
        } else if (dy < 0 && now - lastBack > 700) {
            backs++; lastBack = now
            if (backs == 2) pip("Watching the same ones again? What are you looking for?", Mood.CURIOUS, ask = true)
        }
        if (swipes >= 15 && !swipeNudged) { swipeNudged = true; nudge("You've swiped past $swipes videos without stopping.") }
        if (backs >= 4 && !backNudged) { backNudged = true; nudge("You keep going back to rewatch the same videos.") }
    }

    private fun step() {
        Store.ensureToday()
        val pkg = current
        if (!power.isInteractive) floater?.hide()
        if (power.isInteractive && pkg != null) {
            if (floater?.visible == false) updateFloat()
            if (pkg !in launchers && pkg != packageName) checkIn(pkg)
            if (pkg !in launchers) {
                Store.appSec[pkg] = (Store.appSec[pkg] ?: 0) + 1
                val h = LocalTime.now().hour
                Store.hourSec[h] = Store.hourSec[h] + 1
            }
            if (Store.trackSites && pkg in BROWSERS) {
                if (ticks % 2 == 0) site = readDomain(pkg) ?: site
                site?.let { Store.siteSec[it] = (Store.siteSec[it] ?: 0) + 1 }
            } else site = null
            if (Store.isLimited(pkg)) {
                if (!Store.isLocked(pkg)) {
                    Store.usedSec[pkg] = (Store.usedSec[pkg] ?: 0) + 1
                    sessionSec++
                    warn(pkg)
                    if (sessionSec >= nextNudge) {
                        nextNudge += NUDGE_EVERY
                        nudge("You've been on ${Store.label(pkg)} for ${sessionSec / 60} minutes straight.")
                    }
                }
                if (Store.isLocked(pkg) && System.currentTimeMillis() - lastBlock > 3000) {
                    Store.save()
                    block(pkg)
                }
            }
            if (pkg == Store.biblePkg) Store.growSec[Grow.BIBLE] = (Store.growSec[Grow.BIBLE] ?: 0) + 1
        }
        Store.autoTick().forEach { pip("I ticked off “${it.text}” for you. Nice!", Mood.HAPPY) }
        Store.checkTimer()?.let { pip("Time's up! I ticked off “${it.text}”. Well done!", Mood.HAPPY) }
        evening()
        if (++ticks % 15 == 0) Store.save()
    }

    private fun warn(p: String) {
        val l = Store.limits[p] ?: return
        val used = Store.usedSec[p] ?: 0
        val r = used / (l * 60f)
        val w = Store.warned.getOrPut(p) { mutableSetOf() }
        val n = Store.label(p)
        if (r >= .5f && w.add(50)) pip("Halfway through your $n time today.", Mood.CURIOUS)
        if (r >= .8f && w.add(80)) pip("Only ${Store.leftMin(p)} minutes of $n left. Getting sleepy…", Mood.WORRIED)
        if (l * 60 - used <= 300 && r < 1f && w.add(95)) pip("5 minutes until $n goes to bed. Start wrapping up.", Mood.WORRIED, run = true)
    }

    private fun evening() {
        if (Store.eveSent || LocalTime.now().hour < 20) return
        Store.eveSent = true
        Store.save()
        val s = Store.taskStat()
        if (s.n == 0 || s.met) return
        val tail = s.majorsLeft.firstOrNull()?.let { " “${it.text}” is a major one." } ?: " ${s.toEighty} more to reach 80%."
        notify("${s.done} of ${s.n} tasks done.$tail")
    }

    private fun block(pkg: String) {
        if (System.currentTimeMillis() - lastBlock > 60_000) pip("Time to go off ${Store.label(pkg)}${Store.hi()}. See you tomorrow!", Mood.SLEEPY)
        lastBlock = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, LockActivity::class.java)
                .putExtra("pkg", pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun nudge(why: String) {
        val p = current ?: return
        if (System.currentTimeMillis() < Store.snoozeUntil || Store.isLocked(p)) return
        if (floater?.visible == true) {
            val go = Store.myChannels().first()
            offered = go
            pip("$why Is this helping you? Or shall we ${channelButton(go).lowercase()}?", Mood.WORRIED, ask = true, go = go, run = true)
            return
        }
        startActivity(
            Intent(this, NudgeActivity::class.java)
                .putExtra("why", why)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Reads only the address bar of a browser and keeps just the site name, like "youtube.com". */
    private fun readDomain(pkg: String): String? {
        val id = BROWSERS[pkg] ?: return null
        val root = rootInActiveWindow ?: return null
        val txt = try { root.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.text?.toString() } catch (e: Exception) { null }
        return txt?.let { domainOf(it) }
    }

    private fun say(msg: String) = Toast.makeText(this, "Pip: $msg", Toast.LENGTH_LONG).show()

    /** Pip speaks through the floating buddy if it's on screen, otherwise a short message. */
    private fun pip(msg: String, face: Mood, ask: Boolean = false, go: String? = null, run: Boolean = false) {
        val f = floater
        if (f != null && f.visible) f.say(msg, face, ask, go, run) else say(msg)
    }

    /** Show the buddy in ordinary apps; hide it on the home screen, in Pip itself and on the lock screen. */
    private fun updateFloat() {
        val f = floater ?: return
        val p = current
        val show = Store.floatOn && Store.onboarded && power.isInteractive && p != null &&
            p !in launchers && p != packageName && p != tucked && !Store.isLocked(p)
        if (show) f.show() else f.hide()
    }

    private val pulls = setOf("Social", "Video", "Games", "Browsing", "News")

    /** What you're doing right now, as specifically as Pip can tell: app, website, kind of content, a few words on screen. */
    fun scene(): Scene? {
        val p = current ?: return null
        val feed = Store.categoryOf(p) in pulls || Store.isLimited(p)
        val s = if (p in BROWSERS) site else null
        val words = if (Store.readScreen && feed && p != packageName) readWords() else ""
        return Scene(p, Store.label(p), s, whatIs(p, s, words), words, staySec / 60)
    }

    private fun whatIs(p: String, s: String?, words: String): String? {
        val w = words.lowercase()
        return when {
            p == "com.google.android.youtube" || s?.contains("youtube") == true -> if ("shorts" in w) "YouTube Shorts" else "YouTube videos"
            p == "com.zhiliaoapp.musically" || p == "com.ss.android.ugc.trill" || s?.contains("tiktok") == true -> "TikTok videos"
            p == "com.instagram.android" || s?.contains("instagram") == true -> if ("reels" in w) "Instagram Reels" else "Instagram posts"
            p == "com.facebook.katana" || s?.contains("facebook") == true -> if ("reels" in w) "Facebook Reels" else "the Facebook feed"
            p == "com.twitter.android" || s?.contains("x.com") == true || s?.contains("twitter") == true -> "posts on X"
            p == "com.netflix.mediaclient" || s?.contains("netflix") == true -> "Netflix"
            s != null -> s
            else -> null
        }
    }

    /** A few visible words from the screen (not text boxes or passwords), so Pip knows roughly what you're looking at. */
    private fun readWords(): String {
        val root = try { rootInActiveWindow } catch (e: Exception) { null } ?: return ""
        val out = LinkedHashSet<String>()
        var chars = 0
        var seen = 0
        val q = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
        q.add(root)
        while (q.isNotEmpty() && seen < 500 && chars < 600) {
            val n = q.removeFirst(); seen++
            if (n.isPassword || n.isEditable || !n.isVisibleToUser) continue
            val t = (n.text ?: n.contentDescription)?.toString()?.replace(Regex("\\s+"), " ")?.trim()
            if (!t.isNullOrBlank() && t.length in 3..160 && out.add(t)) chars += t.length
            for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) }
        }
        return out.joinToString(" · ").take(600)
    }

    /** "watching YouTube videos in Chrome" / "on Instagram", for Pip's own check-in lines when it has no AI brain. */
    private fun doing(sc: Scene): String {
        val what = sc.what
        val verb = if (what != null && Regex("video|shorts|reels|netflix", RegexOption.IGNORE_CASE).containsMatchIn(what)) "watching" else "on"
        val inApp = if (sc.site != null && what != null && !what.contains(sc.app, true)) " in ${sc.app}" else ""
        return "$verb ${what ?: sc.app}$inApp"
    }

    /** The longer you stay in a feed-type app, the more Pip checks in: curious, then running round the corners. */
    private fun checkIn(p: String) {
        if (p != stayPkg) return
        staySec++
        if (staySec < nextCheck) return
        if (!(Store.isLimited(p) || Store.categoryOf(p) in pulls) || p == Store.biblePkg) { nextCheck = Int.MAX_VALUE; return }
        if (System.currentTimeMillis() < Store.snoozeUntil) return
        val min = staySec / 60
        val go = Store.myChannels().first()
        val stage = when { min < Store.checkInMin -> 1; min < Store.checkInMin + 10 -> 2; else -> 3 }
        nextCheck = if (stage == 1) Store.checkInMin * 60 else staySec + 10 * 60
        val sc = scene() ?: return
        offered = go
        val run = stage > 1
        val fallback = when (stage) {
            1 -> Said("You've been ${doing(sc)} for $min minutes${Store.hi()}. What are you looking at?", Mood.CURIOUS, true)
            2 -> Said("$min minutes ${doing(sc)}. Is this something you're benefiting from?", Mood.WORRIED, true, go)
            else -> Said("Still ${doing(sc)} after $min minutes! Let's ${channelButton(go).lowercase()} instead?", Mood.WORRIED, true, go)
        }
        if (!Mind.on) { pip(fallback.text, fallback.face, ask = true, go = fallback.go, run = run); return }
        if (run) floater?.runCorners()
        Mind.checkIn(this, sc, stage) { said ->
            if (current != p) return@checkIn
            val s2 = said ?: fallback
            pip(s2.text, s2.face, ask = s2.listen, go = s2.go ?: fallback.go)
        }
    }

    /** Debug builds only, for CI screenshots: Pip speaks up over whatever app is open. */
    fun demo(run: Boolean) {
        val f = floater ?: return
        f.show()
        if (run) f.say("Still here after 30 minutes! Let's open my Bible instead?", Mood.WORRIED, go = Grow.BIBLE, run = true)
        else f.say("You've been on TikTok for 20 minutes${Store.hi()}. Is this something you're benefiting from?", Mood.WORRIED, go = Grow.BIBLE)
    }

    /** What Pip says back when you answer it out loud. The exchange is also kept in the chat. */
    private fun answer(heard: String, alts: List<String> = emptyList()) {
        if (Mind.on) {
            floater?.thinkingAbout(heard)
            Mind.talk(this, heard, alts, scene(), floating = true) { said ->
                pip(said.text, said.face, ask = said.listen, go = said.go)
            }
            return
        }
        val s = heard.lowercase()
        fun has(vararg w: String) = w.any { Regex("\\b$it\\b").containsMatchIn(s) }
        val go = offered ?: Store.myChannels().first()
        val no = has("no", "not", "nah", "nope", "don't", "dont", "never")
        var face = Mood.HAPPY
        var ask = false
        var offer: String? = null
        val reply = when {
            has("five more", "5 more", "later", "one more", "few more", "give me", "wait") -> {
                Store.snoozeUntil = System.currentTimeMillis() + 5 * 60_000
                face = Mood.CURIOUS
                "Okay, 5 more minutes. I'll be right here watching the clock."
            }
            has("let's go", "lets go", "okay", "ok", "sure", "fine", "alright", "take me", "open it", "go") && !no -> {
                offered = null
                handler.postDelayed({ goTo(this, go) }, 1500)
                "Let's go! Proud of you."
            }
            no || has("nothing", "bored", "boring", "scrolling", "relaxing", "chilling", "killing time", "wasting", "random", "memes", "funny") -> {
                offered = go; offer = go; ask = true; face = Mood.CURIOUS
                "Thanks for being honest${Store.hi()}. A short break is fine, but how about we ${channelButton(go).lowercase()}?"
            }
            has("yes", "yeah", "yep", "learning", "learn", "studying", "study", "work", "research", "tutorial", "course", "lecture",
                "sermon", "helpful", "useful", "important", "news", "recipe", "class") -> {
                nextCheck = staySec + 15 * 60
                "Good, that sounds worth it. I'll check back in 15 minutes."
            }
            else -> Brain.reply(this, heard)
        }
        Store.addChat(false, heard)
        Store.addChat(true, reply)
        pip(reply, face, ask = ask, go = offer)
    }

    private fun notify(msg: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) { say(msg); return }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pip", "Pip reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).putExtra("tab", "tasks").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, "pip")
            .setSmallIcon(R.drawable.ic_stat_pip)
            .setContentTitle("Pip: how's your list?")
            .setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(8, n)
    }

    companion object {
        /** The running service, so Settings can update the buddy right away. */
        var instance: PipService? = null
        fun refreshFloat() { instance?.updateFloat() }

        private const val NUDGE_EVERY = 600 // seconds of non-stop scrolling between nudges

        private val BROWSERS = mapOf(
            "com.android.chrome" to "com.android.chrome:id/url_bar",
            "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "com.brave.browser" to "com.brave.browser:id/url_bar",
            "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        )

        fun domainOf(t: String): String? {
            var s = t.trim().lowercase()
            if (s.isEmpty() || s.contains(' ')) return null
            s = s.removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("m.")
            s = s.substringBefore('/').substringBefore('?').substringBefore(':')
            return if (s.contains('.') && s.length in 4..60) s else null
        }

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(ctx, PipService::class.java)
            return s.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}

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
 * It never reads screen content: canRetrieveWindowContent is off.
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
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        Store.save()
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> if (pkg !in ignore) onForeground(pkg)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (pkg == current && Store.isLimited(pkg)) onScroll(e)
        }
    }

    private fun onForeground(pkg: String) {
        if (pkg == current) return
        val now = System.currentTimeMillis()
        current?.let { leftAt[it] = now }
        current = pkg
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
            if (backs == 2) say("Scrolling back to watch the same ones again? That usually means it's time to switch.")
        }
        if (swipes >= 15 && !swipeNudged) { swipeNudged = true; nudge("You've swiped past $swipes videos without stopping.") }
        if (backs >= 4 && !backNudged) { backNudged = true; nudge("You keep going back to rewatch the same videos.") }
    }

    private fun step() {
        Store.ensureToday()
        val pkg = current
        if (power.isInteractive && pkg != null) {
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
        Store.autoTick().forEach { say("Pip ticked off “${it.text}” for you!") }
        evening()
        if (++ticks % 15 == 0) Store.save()
    }

    private fun warn(p: String) {
        val l = Store.limits[p] ?: return
        val used = Store.usedSec[p] ?: 0
        val r = used / (l * 60f)
        val w = Store.warned.getOrPut(p) { mutableSetOf() }
        val n = Store.label(p)
        if (r >= .5f && w.add(50)) say("Halfway through $n today. I'm still bouncy!")
        if (r >= .8f && w.add(80)) say("*yawn* Only ${Store.leftMin(p)} minutes of $n left.")
        if (l * 60 - used <= 300 && r < 1f && w.add(95)) say("5 minutes until bedtime for $n. Finish this one?")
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

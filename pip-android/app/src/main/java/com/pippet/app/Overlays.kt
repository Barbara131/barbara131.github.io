package com.pippet.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Full-screen bedtime screen shown when a limited app has used up its time. No snooze. */
class LockActivity : ComponentActivity() {
    private val pkg = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        pkg.value = intent.getStringExtra("pkg") ?: ""
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            PipTheme {
                LockScreen(pkg.value, Store.version.intValue, onHome = { goHome() }, onGo = { k -> goTo(this@LockActivity, k); finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("pkg")?.let { pkg.value = it }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

@Composable
fun LockScreen(pkg: String, v: Int, onHome: () -> Unit, onGo: (String) -> Unit) {
    val name = Store.label(pkg)
    val tries = Store.tries[pkg] ?: 0
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Night, Color(0xFF3B2A66))))
            .systemBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PipPet(if (tries > 0) Mood.SAD else Mood.SLEEP, Store.level(), Modifier.size(150.dp))
        Text("$name is tucked in for the night", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            "You used all ${Store.limits[pkg] ?: 0} minutes for today. Pip put $name to bed until midnight.",
            color = Color(0xEEFFFFFF), textAlign = TextAlign.Center
        )
        if (tries > 0) Text(
            "You've tried to open it $tries time${if (tries > 1) "s" else ""} since. Pip stirred, but $name stays asleep.",
            color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x1AFFFFFF)).padding(10.dp)
        )
        Text("No snooze. No “15 more minutes”.", color = Sun, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Where Pip suggests you go instead", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        PlacesList(dark = true, onGo = onGo)
        Button(
            onClick = onHome, modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink)
        ) { Text("Go home", fontWeight = FontWeight.Bold) }
    }
}

/** The "ready to get back on track?" sheet that slides up over a feed. */
class NudgeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val why = intent.getStringExtra("why") ?: "Pip noticed a lot of scrolling."
        setContent {
            PipTheme {
                NudgeSheet(
                    why,
                    onGo = { k -> goTo(this@NudgeActivity, k); finish() },
                    onRest = {
                        Store.snoozeUntil = System.currentTimeMillis() + 5 * 60_000
                        toast(this@NudgeActivity, "Okay, rest well. Pip will check in again soon.")
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }
}

@Composable
fun NudgeSheet(why: String, onGo: (String) -> Unit, onRest: () -> Unit, onDismiss: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x88000000))
            .clickable(remember { MutableInteractionSource() }, null) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Color.White)
                .clickable(remember { MutableInteractionSource() }, null) { }
                .navigationBarsPadding().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PipPet(Mood.OK, Store.level(), Modifier.size(64.dp))
                Spacer(Modifier.width(10.dp))
                Text("Ready to get back on track?", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Text(
                why, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF6CC)).padding(8.dp)
            )
            Text("Resting is good. When you're ready, here's somewhere better to put your energy:", fontSize = 14.sp, color = Ink)
            PlacesList(dark = false, onGo = onGo)
            TextButton(onClick = onRest, modifier = Modifier.fillMaxWidth()) {
                Text("I'm resting. 5 more minutes", color = Soft, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Receives text shared from another app (for example a Samsung Notes checklist) and adds each line as a task. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val n = Store.importLines(text)
        toast(this, if (n > 0) "Pip added $n task${if (n > 1) "s" else ""}. Star the major ones in Pip." else "Pip didn't find any new tasks in that note.")
        openPip(this, "tasks")
        finish()
    }
}

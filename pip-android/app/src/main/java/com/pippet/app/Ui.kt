package com.pippet.app

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Sun = Color(0xFFFFD23F)
val Coral = Color(0xFFFF7657)
val Ink = Color(0xFF1F1B2E)
val Night = Color(0xFF221C45)
val GrowGreen = Color(0xFF2FBF71)
val Paper = Color(0xFFF7F5EE)
val Soft = Color(0xFF4A4460)
val Mint = Color(0xFFE9F9F0)
val Faded = Color(0xFF9A94AD)

@Composable
fun PipTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink, onPrimary = Color.White, secondary = Coral, onSecondary = Color.White,
            background = Color.White, onBackground = Ink, surface = Color.White, onSurface = Ink,
            surfaceVariant = Paper, onSurfaceVariant = Soft
        ),
        content = content
    )
}

@Composable
fun Section(
    title: String? = null,
    bg: Color = Color.White,
    fg: Color = Ink,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(bg)
            .border(2.dp, if (bg == Color.White) Color(0xFFF0ECE0) else Color.Transparent, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (title != null) Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = fg)
        content()
    }
}

@Composable
fun Bar(fraction: Float, color: Color, track: Color = Color(0xFFF3F0E6)) {
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

fun openPip(ctx: Context, tab: String) = ctx.startActivity(
    Intent(ctx, MainActivity::class.java).putExtra("tab", tab)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
)

/** Takes you to one of the "better places": the Bible app, a reading or project timer, or your tasks. */
fun goTo(ctx: Context, kind: String) {
    when (kind) {
        Grow.BIBLE -> {
            val launch = Store.biblePkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else { toast(ctx, "Choose your Bible app in Pip's Grow tab first."); openPip(ctx, "grow") }
        }
        Grow.BOOK, Grow.PROJECT -> {
            if (Store.focusKind == null) Store.startFocus(kind)
            openPip(ctx, "grow")
        }
        else -> openPip(ctx, "tasks")
    }
}

private fun placeColor(k: String) = when (k) {
    Grow.BIBLE -> Color(0xFF8A3B2E); Grow.BOOK -> Color(0xFF4F7CFF); Grow.PROJECT -> GrowGreen; else -> Coral
}
private fun placeGlyph(k: String) = when (k) {
    Grow.BIBLE -> "✝"; Grow.BOOK -> "❧"; Grow.PROJECT -> "◆"; else -> "✓"
}

@Composable
fun PlacesList(dark: Boolean, onGo: (String) -> Unit) {
    val ts = Store.taskStat()
    val top = ts.majorsLeft.firstOrNull() ?: Store.tasks.firstOrNull { !it.done }
    val items = buildList {
        add(Triple(Grow.BIBLE, "Read the Bible", "${Store.growMin(Grow.BIBLE)} min today"))
        add(Triple(Grow.BOOK, "Read “${Store.bookName}”", "Phone down, Pip keeps time"))
        add(Triple(Grow.PROJECT, "Work on “${Store.projectName}”", "${Store.growMin(Grow.PROJECT)} min today"))
        if (top != null) add(Triple("tasks", "Tick off: ${top.text}", "${ts.done} of ${ts.n} tasks done" + if (top.major) " · major" else ""))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (k, title, sub) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (dark) Color(0x22FFFFFF) else Paper)
                    .clickable { onGo(k) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(placeColor(k)), contentAlignment = Alignment.Center) {
                    Text(placeGlyph(k), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, fontWeight = FontWeight.Bold, color = if (dark) Color.White else Ink)
                    Text(sub, fontSize = 13.sp, color = if (dark) Color(0xBBFFFFFF) else Soft)
                }
            }
        }
    }
}

fun launchableApps(ctx: Context): List<Pair<String, String>> {
    val pm = ctx.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .distinctBy { it.first }
        .sortedBy { it.second.lowercase() }
}

@Composable
fun AppPicker(onDismiss: () -> Unit, exclude: Set<String> = emptySet(), onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { launchableApps(ctx).filter { it.first != ctx.packageName && it.first !in exclude } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Choose an app") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(apps) { (pkg, name) ->
                    Text(name, Modifier.fillMaxWidth().clickable { onPick(pkg) }.padding(vertical = 12.dp), fontSize = 16.sp)
                }
            }
        }
    )
}

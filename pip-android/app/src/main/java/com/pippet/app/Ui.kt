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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// One colour family: blue, with ink and greys for text.
val Blue = Color(0xFF2563EB)
val BlueDeep = Color(0xFF1E3A8A)
val BlueMid = Color(0xFF60A5FA)
val BlueSoft = Color(0xFFEFF4FF)
val BlueLine = Color(0xFFDBE6FE)
val Ink = Color(0xFF0F172A)
val Muted = Color(0xFF64748B)
val Line = Color(0xFFE5E7EB)
val Navy = Color(0xFF0B1B3F)

/** Body text: DM Sans. */
val Body = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_bold, FontWeight.SemiBold),
    Font(R.font.dm_sans_bold, FontWeight.Bold),
)

/** Headings and sub-headings: Bricolage Grotesque. */
val Display = FontFamily(
    Font(R.font.grotesk_medium, FontWeight.Normal),
    Font(R.font.grotesk_medium, FontWeight.Medium),
    Font(R.font.grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.grotesk_bold, FontWeight.Bold),
)

/** A sub-heading in the heading font. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: Int = 18, color: Color = Ink) =
    Text(text, modifier, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = size.sp, color = color, lineHeight = (size * 1.2f).sp)

@Composable
fun PipTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue, onPrimary = Color.White, primaryContainer = BlueSoft, onPrimaryContainer = BlueDeep,
            secondary = Blue, onSecondary = Color.White, secondaryContainer = BlueSoft, onSecondaryContainer = BlueDeep,
            background = Color.White, onBackground = Ink, surface = Color.White, onSurface = Ink,
            surfaceVariant = BlueSoft, onSurfaceVariant = Muted, outline = Line, outlineVariant = Line,
            surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceContainerHigh = BlueSoft,
        ),
        typography = Typography().let { t ->
            Typography(
                displayLarge = t.displayLarge.copy(fontFamily = Display), displayMedium = t.displayMedium.copy(fontFamily = Display),
                displaySmall = t.displaySmall.copy(fontFamily = Display), headlineLarge = t.headlineLarge.copy(fontFamily = Display),
                headlineMedium = t.headlineMedium.copy(fontFamily = Display), headlineSmall = t.headlineSmall.copy(fontFamily = Display),
                titleLarge = t.titleLarge.copy(fontFamily = Display), titleMedium = t.titleMedium.copy(fontFamily = Display),
                titleSmall = t.titleSmall.copy(fontFamily = Display),
                bodyLarge = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 23.sp),
                bodyMedium = TextStyle(fontFamily = Body, fontSize = 15.sp, lineHeight = 21.sp),
                bodySmall = t.bodySmall.copy(fontFamily = Body),
                labelLarge = t.labelLarge.copy(fontFamily = Body, fontWeight = FontWeight.SemiBold),
                labelMedium = t.labelMedium.copy(fontFamily = Body), labelSmall = t.labelSmall.copy(fontFamily = Body),
            )
        },
        content = content
    )
}

private fun icon(name: String, d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)).build()

object PipIcons {
    val Chat = icon("chat", "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM20,16H6l-2,2V4h16v12z")
    val Check = icon("check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val Chart = icon("chart", "M5,9.2h3V19H5zM10.6,5h2.8v14h-2.8zM16.2,13H19v6h-2.8z")
    val Flag = icon("flag", "M14.4,6L14,4H5v17h2v-7h5.6l0.4,2h7V6z")
    val Tune = icon("tune", "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z")
    val Mic = icon("mic", "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z")
    val Send = icon("send", "M2.01,21L23,12 2.01,3 2,10l15,2 -15,2z")
    val Star = icon("star", "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z")
    val StarOutline = icon("star_o", "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z")
    val Plus = icon("plus", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val Play = icon("play", "M8,5v14l11,-7z")
    val Chevron = icon("chevron", "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z")
    val Stop = icon("stop", "M6,6h12v12H6z")
    val Close = icon("close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
}

/** Read inside any composable that shows Store data, so it redraws after every change. */
@Composable
fun watchStore() = Store.version.intValue

@Composable
fun Screen(content: @Composable ColumnScope.() -> Unit) {
    watchStore()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        content()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun Card(
    title: String? = null,
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    watchStore()
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (tinted) BlueSoft else Color.White)
            .border(1.dp, if (tinted) BlueSoft else Line, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) Heading(title, size = 17)
        content()
    }
}

@Composable
fun Note(text: String) = Text(text, fontSize = 13.sp, color = Muted, lineHeight = 18.sp)

@Composable
fun Bar(fraction: Float, color: Color = Blue, track: Color = BlueSoft, height: Int = 8) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun BigStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontSize = 26.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink)
        Text(label, fontSize = 13.sp, color = Muted)
    }
}

@Composable
fun Segmented(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(BlueSoft).padding(4.dp)) {
        options.forEach { (k, l) ->
            val on = k == selected
            Box(
                Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                    .clickable { onSelect(k) },
                contentAlignment = Alignment.Center
            ) { Text(l, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) Blue else Muted) }
        }
    }
}

/** Row of minutes with a bar, used for apps, sites and categories. */
@Composable
fun UsageRow(name: String, minutes: Int, max: Int, color: Color = Blue) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, Modifier.weight(1f), fontSize = 14.sp, color = Ink, maxLines = 1)
            Text(fmtMin(minutes), fontSize = 14.sp, color = Muted)
        }
        Bar(if (max > 0) minutes / max.toFloat() else 0f, color)
    }
}

val catColors = mapOf(
    "Social" to Color(0xFF1D4ED8), "Video" to Color(0xFF2563EB), "Browsing" to Color(0xFF3B82F6),
    "Messaging" to Color(0xFF60A5FA), "Games" to Color(0xFF93C5FD), "News" to Color(0xFFBFDBFE),
    "Productive" to Color(0xFF0EA5E9), "Growing" to BlueDeep, "Other" to Color(0xFFCBD5E1),
)

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

fun openPip(ctx: Context, tab: String) = ctx.startActivity(
    Intent(ctx, MainActivity::class.java).putExtra("tab", tab)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
)

/** Short button label and longer title for each place Pip can send you. */
fun channelButton(k: String) = when (k) {
    Grow.BIBLE -> "Open my Bible"
    Grow.BOOK -> "Read my book"
    Grow.PROJECT -> "Work on my project"
    Grow.WALK -> "Take a walk"
    else -> "See my tasks"
}

fun channelTitle(k: String) = when (k) {
    Grow.BIBLE -> "Read the Bible"
    Grow.BOOK -> "Read “${Store.bookName}”"
    Grow.PROJECT -> "Work on “${Store.projectName}”"
    Grow.WALK -> "Go for a walk"
    else -> "Tick off a task"
}

/** Takes you to one of the better places: the Bible app, a reading or project timer, your tasks or a walk. */
fun goTo(ctx: Context, kind: String) {
    when (kind) {
        Grow.BIBLE -> {
            val launch = Store.biblePkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else { toast(ctx, "Choose your Bible app in Pip's Settings first."); openPip(ctx, "settings") }
        }
        Grow.BOOK, Grow.PROJECT -> {
            if (Store.focusKind == null) Store.startFocus(kind)
            openPip(ctx, "chat")
        }
        Grow.WALK -> {
            ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            toast(ctx, "Enjoy your walk${Store.hi()}. Pip will be right here.")
        }
        else -> openPip(ctx, "tasks")
    }
}

@Composable
fun PlacesList(dark: Boolean, onGo: (String) -> Unit) {
    val ts = Store.taskStat()
    val top = ts.majorsLeft.firstOrNull() ?: Store.tasks.firstOrNull { !it.done }
    val items = Store.myChannels().map { k ->
        when (k) {
            Grow.BIBLE -> Triple(k, channelTitle(k), "${Store.growMin(Grow.BIBLE)} min today")
            Grow.BOOK -> Triple(k, channelTitle(k), "Phone down, Pip keeps time")
            Grow.PROJECT -> Triple(k, channelTitle(k), "${Store.growMin(Grow.PROJECT)} min today")
            Grow.WALK -> Triple(k, channelTitle(k), "Fresh air resets your head")
            else -> if (top != null) Triple(k, "Tick off: ${top.text}", "${ts.done} of ${ts.n} tasks done" + if (top.major) " · major" else "")
            else Triple(k, "Plan your tasks", "Write down what you want done")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (k, title, sub) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (dark) Color(0x1FFFFFFF) else BlueSoft)
                    .clickable { onGo(k) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (dark) BlueMid else Blue))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, fontWeight = FontWeight.SemiBold, color = if (dark) Color.White else Ink)
                    Text(sub, fontSize = 13.sp, color = if (dark) Color(0xB3FFFFFF) else Muted)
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
        containerColor = Color.White,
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

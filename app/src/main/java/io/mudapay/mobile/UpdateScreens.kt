package io.mudapay.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

/* ------------------------------------------------------------------ small helpers */

private fun kindLabel(kind: String) = when (kind) {
    "release" -> "Release"
    "patch" -> "Patch"
    "hotfix" -> "Hotfix"
    "security" -> "Security fix"
    else -> "Update"
}

/** The colour of the update: a security fix is red, a hotfix amber, a patch blue, a normal release brand green. */
private fun kindAccent(kind: String): Color = when (kind) {
    "security" -> Danger
    "hotfix" -> Amber
    "patch" -> Blue
    else -> Green
}

/** "3 days left" / "Last day to update: today" */
private fun daysText(i: UpdateInfo): String = when (i.daysLeft) {
    0 -> L("Last day to update: today")
    1 -> L("1 day left to update")
    else -> "${i.daysLeft} " + L("days left to update")
}

private fun sizeText(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    else -> "${bytes / 1024} KB"
}

/** Turns the admin's release notes into clean lines: "- fixed x" / "• fixed x" / plain lines all become one bullet each. */
private fun noteLines(notes: String): List<String> =
    notes.split("\r\n", "\n", "\r")
        .map { it.trim().trimStart('-', '•', '*', '·', '–').trim() }
        .filter { it.isNotEmpty() }
        .take(8)

/** Fades and slides its content in once, so the screen arrives instead of popping. */
@Composable
private fun Reveal(delayMs: Int = 0, content: @Composable () -> Unit) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { on = true }
    AnimatedVisibility(
        visible = on,
        enter = fadeIn(tween(450, delayMs)) + slideInVertically(tween(450, delayMs, FastOutSlowInEasing)) { it / 6 }
    ) { content() }
}

/* ------------------------------------------------------------------ pieces */

/**
 * The hero: pulsing rings and a floating icon while idle. While downloading, the same circle becomes a live progress ring
 * with the percentage inside, and a check mark once the file is ready to install. Always drawn on a dark surface.
 */
@Composable
private fun UpdateHero(accent: Color, dim: Dp, kind: String) {
    val phase = AppUpdate.phase
    val working = phase == "downloading" || phase == "ready"
    val prog by animateFloatAsState(if (phase == "ready") 1f else AppUpdate.progress, tween(300), label = "heroProgress")
    val inf = rememberInfiniteTransition(label = "hero")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
    val bob by inf.animateFloat(-3f, 3f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")

    Box(Modifier.size(dim), contentAlignment = Alignment.Center) {
        if (!working) {
            for (k in 0..1) {
                val t = (pulse + k * .5f) % 1f
                Box(
                    Modifier.size(dim * .62f)
                        .graphicsLayer { scaleX = 1f + t * .6f; scaleY = 1f + t * .6f; alpha = (1f - t) * .38f }
                        .border(2.dp, accent, CircleShape)
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (working) {
                val sw = 6.dp.toPx()
                val d = this.size.minDimension - sw
                val tl = Offset(sw / 2f, sw / 2f)
                drawArc(Color.White.copy(alpha = .14f), 0f, 360f, false, tl, Size(d, d), style = Stroke(sw))
                drawArc(accent, -90f, 360f * prog, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Box(
            Modifier.size(dim * .62f).background(Brush.linearGradient(listOf(accent, accent.copy(alpha = .72f))), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when {
                phase == "downloading" -> Text("${(prog * 100).toInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = (dim.value * .15f).sp)
                phase == "ready" -> Icon(MudaIcons.Check, null, tint = Color.White, modifier = Modifier.size(dim * .3f))
                else -> Icon(
                    if (kind == "security") MudaIcons.Security else MudaIcons.SystemUpdate, null, tint = Color.White,
                    modifier = Modifier.size(dim * .3f).offset(y = bob.dp)
                )
            }
        }
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Text(
        text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** "v3.17.0  →  v3.18.0" followed by the kind of update and the download size. Always on a dark surface. */
@Composable
private fun VersionRow(i: UpdateInfo, accent: Color) {
    val ctx = LocalContext.current
    val cur = AppUpdate.currentName(ctx).removePrefix("v")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cur.isNotBlank()) {
                Pill("v$cur", Color.White.copy(alpha = .10f), Color.White.copy(alpha = .72f))
                Text("→", color = Color.White.copy(alpha = .55f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Pill("v${i.versionName.removePrefix("v")}", accent, Color.White)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(L(kindLabel(i.kind)), accent.copy(alpha = .22f), Color.White)
            val s = sizeText(i.size)
            if (s.isNotEmpty() && i.isFile) Pill(s, Color.White.copy(alpha = .10f), Color.White.copy(alpha = .8f))
        }
    }
}

/** Release notes as a tidy checklist. */
@Composable
private fun WhatsNew(notes: String, onDark: Boolean) {
    val lines = noteLines(notes).ifEmpty { listOf(L("Improvements and fixes.")) }
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        lines.forEach { line ->
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 1.dp).size(20.dp).background(Green.copy(alpha = .2f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(MudaIcons.Check, null, tint = Green, modifier = Modifier.size(12.dp))
                }
                Spacer(Modifier.width(11.dp))
                Text(line, color = if (onDark) Color.White.copy(alpha = .94f) else Ink, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
    }
}

/** Countdown card for a required update that still has days left: a big number that turns amber, then red. */
@Composable
private fun DeadlineBanner(i: UpdateInfo) {
    val tone = when { i.daysLeft <= 1 -> Danger; i.daysLeft <= 3 -> Amber; else -> Blue }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(tone.copy(alpha = .10f)).border(1.dp, tone.copy(alpha = .28f), shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).background(tone, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Text(if (i.daysLeft == 0) "!" else i.daysLeft.toString(), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(daysText(i), color = tone, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                L("After the last day the app cannot be used until it is updated.") + (i.deadline?.let { " ($it)" } ?: ""),
                color = Muted, fontSize = 12.sp, lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun DownloadBar(i: UpdateInfo, onDark: Boolean) {
    val p by animateFloatAsState(AppUpdate.progress, tween(250), label = "dl")
    val sub = if (onDark) Color.White.copy(alpha = .8f) else Muted
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(if (onDark) Color.White.copy(alpha = .16f) else Soft)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(.03f, 1f)).clip(RoundedCornerShape(6.dp)).background(Gradient))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(L("Downloading…"), color = sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val done = if (i.size > 0) "  ·  " + sizeText((i.size * p).toLong()) + " / " + sizeText(i.size) else ""
            Text("${(p * 100).toInt()}%$done", color = sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Button / progress / hint for the download + install, shared by the full screen and the dialog. */
@Composable
private fun UpdateActions(i: UpdateInfo, onDark: Boolean) {
    val ctx = LocalContext.current
    val sub = if (onDark) Color.White.copy(alpha = .8f) else Muted
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (AppUpdate.phase) {
            "downloading" -> DownloadBar(i, onDark)
            "ready" -> PrimaryButton(L("Install now"), { AppUpdate.install(ctx) }, icon = MudaIcons.SystemUpdate)
            "error" -> PrimaryButton(L("Try again"), { AppUpdate.start(ctx) }, icon = MudaIcons.Refresh)
            else -> PrimaryButton(
                L(if (i.isFile) "Update now" else "Open download page"), { AppUpdate.start(ctx) },
                icon = if (i.isFile) MudaIcons.Download else MudaIcons.SystemUpdate
            )
        }
        AppUpdate.message?.let {
            Text(
                it, color = if (AppUpdate.phase == "error") (if (onDark) Color(0xFFFCA5A5) else Danger) else sub,
                fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun TrustRow(onDark: Boolean) {
    val c = if (onDark) Color.White.copy(alpha = .62f) else Muted
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(MudaIcons.Lock, null, tint = c, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(L("Secure download · verified before install"), color = c, fontSize = 12.sp)
    }
}

/* ------------------------------------------------------------------ the two screens */

/**
 * Replaces the whole app once the last day has passed. Nothing else can be used until the new version is installed.
 * (If the admin makes the update optional or unpublishes it, the next check removes this screen.)
 */
@Composable
fun ForceUpdateScreen(i: UpdateInfo) {
    SystemBars(darkIcons = false)
    val accent = kindAccent(i.kind)
    Box(Modifier.fillMaxSize().background(NavyGradient)) {
        // soft ambient light behind the content
        Box(Modifier.size(340.dp).offset(x = (-120).dp, y = (-110).dp).background(Brush.radialGradient(listOf(accent.copy(alpha = .38f), Color.Transparent)), CircleShape))
        Box(Modifier.size(300.dp).align(Alignment.BottomEnd).offset(x = 110.dp, y = 100.dp).background(Brush.radialGradient(listOf(Green.copy(alpha = .22f), Color.Transparent)), CircleShape))

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Reveal {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(6.dp))
                    UpdateHero(accent, 150.dp, i.kind)
                    Spacer(Modifier.height(14.dp))
                    Text(L("Update required"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L("To keep using MudaPay, please install the new version."), color = Color.White.copy(alpha = .82f),
                        fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    VersionRow(i, accent)
                }
            }
            Spacer(Modifier.height(18.dp))
            val glass = RoundedCornerShape(24.dp)
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().clip(glass).background(Color.White.copy(alpha = .08f))
                    .border(1.dp, Color.White.copy(alpha = .14f), glass).verticalScroll(rememberScrollState()).padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(MudaIcons.AutoAwesome, null, tint = Gold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(softCase(L("WHAT'S NEW")), color = Color.White.copy(alpha = .75f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                WhatsNew(i.notes, onDark = true)
            }
            Spacer(Modifier.height(18.dp))
            Reveal(delayMs = 200) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateActions(i, onDark = true)
                    Text(
                        L("Your balance and your data are safe. Updating takes about a minute."),
                        color = Color.White.copy(alpha = .65f), fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                    TrustRow(onDark = true)
                }
            }
        }
    }
}

/** Optional update, or a required one whose last day has not come yet: the app keeps working, this card can be closed with "Later". */
@Composable
fun UpdatePromptDialog() {
    val ctx = LocalContext.current
    val i = AppUpdate.info ?: return
    if (!AppUpdate.shouldPrompt(ctx)) return
    val required = i.mode == "required"
    val busy = AppUpdate.phase == "downloading"
    val accent = kindAccent(i.kind)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Dialog(
        onDismissRequest = { if (!busy) AppUpdate.dismissPrompt(ctx) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !busy, dismissOnClickOutside = !busy)
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(220)) + scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = .9f)
        ) {
            val card = RoundedCornerShape(30.dp)
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 24.dp).widthIn(max = 400.dp).fillMaxWidth()
                    .clip(card).background(Panel)
            ) {
                // header on the brand navy
                Box(Modifier.fillMaxWidth().background(NavyGradient)) {
                    Box(Modifier.size(240.dp).align(Alignment.TopCenter).offset(y = (-110).dp).background(Brush.radialGradient(listOf(accent.copy(alpha = .4f), Color.Transparent)), CircleShape))
                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        UpdateHero(accent, 108.dp, i.kind)
                        Spacer(Modifier.height(8.dp))
                        Text(L(if (required) "Update required" else "Update available"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(12.dp))
                        VersionRow(i, accent)
                    }
                    if (!busy) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(12.dp).size(34.dp).clip(CircleShape)
                                .background(Color.White.copy(alpha = .12f)).clickable { AppUpdate.dismissPrompt(ctx) },
                            contentAlignment = Alignment.Center
                        ) { Icon(MudaIcons.Close, null, tint = Color.White, modifier = Modifier.size(17.dp)) }
                    }
                }
                // body
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (required) DeadlineBanner(i)
                    Text(softCase(L("WHAT'S NEW")), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    WhatsNew(i.notes, onDark = false)
                }
                // actions
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    UpdateActions(i, onDark = false)
                    if (!busy) TextButton(onClick = { AppUpdate.dismissPrompt(ctx) }) { Text(L("Later"), color = Muted, fontWeight = FontWeight.SemiBold) }
                    else Spacer(Modifier.height(6.dp))
                    TrustRow(onDark = false)
                }
            }
        }
    }
}

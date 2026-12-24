package io.mudapay.mobile

import android.graphics.Bitmap
import java.io.File
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

/* ------------------------------------------------ design tokens (same palette as mudapay.css :root) */
// The palette follows MudaTheme (light = the previous theme, dark = Settings > Appearance): never copy these into a top-level val.
val Green: Color get() = MudaTheme.green             // brand green (or the accent chosen in Settings): buttons, active states
val GreenDark: Color get() = MudaTheme.greenDark     // links, icons and text on the surface
val Blue: Color get() = MudaTheme.blue               // information only
val Gold = Color(0xFFE9B949)                         // used sparingly (rank 1, warnings)
val Navy = Color(0xFF0A1226)                         // balance cards (same in light and dark)
val NavySoft = Color(0xFF16213F)
val Dark: Color get() = MudaTheme.title              // headings
val DarkFill: Color get() = MudaTheme.darkFill       // dark buttons / blocks that keep white text
val Ink: Color get() = MudaTheme.ink
val Muted: Color get() = MudaTheme.muted
val Line: Color get() = MudaTheme.line
val Page: Color get() = MudaTheme.page               // screen background
val Panel: Color get() = MudaTheme.panel             // cards, sheets, dialogs, headers (white in light mode)
val Danger: Color get() = MudaTheme.danger
val Amber: Color get() = MudaTheme.amber
// SOLID fills that carry white text keep a deep tone in dark mode too (Blue / Danger / GreenDark become light there, for text on a dark surface)
val GreenFill: Color get() = MudaTheme.greenFill
val BlueFill: Color get() = MudaTheme.blueFill
val DangerFill: Color get() = MudaTheme.dangerFill
val OnTone: Color get() = MudaTheme.onTone
val Slate: Color get() = MudaTheme.slate
val Soft: Color get() = MudaTheme.soft               // quiet fill for chips, inputs and secondary buttons
val Hairline: Color get() = MudaTheme.hairline       // 1 dp borders and dividers
val Gradient: Brush get() = Brush.linearGradient(listOf(MudaTheme.greenFill, MudaTheme.green))
val NavyGradient: Brush get() = Brush.linearGradient(listOf(Navy, NavySoft))
val CardShape = RoundedCornerShape(24.dp)
val BtnShape = RoundedCornerShape(18.dp)

/* ------------------------------------------------ text helper */
private val KEEP_UPPER = setOf("QR", "ID", "AI", "APK", "PIN", "SMS", "OTP", "USD", "KYC", "FX", "BTC", "ETH", "USDT", "SOL", "URL", "FAQ", "VIP", "UI", "FCM")
private val BRAND_WORDS = mapOf("MUDAPAY" to "MudaPay", "MUDA" to "Muda", "WHATSAPP" to "WhatsApp", "LUMICASH" to "Lumicash", "AIRTEL" to "Airtel", "GOOGLE" to "Google", "TELEGRAM" to "Telegram")

/** Turns an ALL-CAPS label into a calm sentence-case one ("COPY WALLET ID" -> "Copy wallet ID"). Mixed-case text and text with numbers is returned unchanged. */
fun softCase(s: String): String {
    if (s.length < 3 || s.any { it.isDigit() }) return s
    val letters = s.filter { it.isLetter() }
    if (letters.length < 3 || letters.any { it.isLowerCase() }) return s
    var first = true
    return s.split(" ").joinToString(" ") { w ->
        val core = w.filter { it.isLetter() }
        if (core.isEmpty()) return@joinToString w
        var out = when {
            BRAND_WORDS.containsKey(core) -> w.replace(core, BRAND_WORDS[core] ?: core)
            core in KEEP_UPPER -> w
            else -> w.lowercase()
        }
        if (first) {
            val i = out.indexOfFirst { it.isLetter() }
            if (i >= 0) out = out.substring(0, i) + out[i].uppercaseChar() + out.substring(i + 1)
            first = false
        }
        out
    }
}

/* ------------------------------------------------ surfaces */
fun Modifier.card(shape: RoundedCornerShape = CardShape, color: Color = Panel): Modifier =
    if (MudaTheme.dark) this.background(color, shape) else this.background(color, shape).border(1.dp, Hairline, shape)

fun Modifier.heroCard(shape: RoundedCornerShape = RoundedCornerShape(24.dp)): Modifier =
    this.clip(shape).background(if (MudaTheme.dark) Panel else Navy)

@Composable
fun mudaChipColors() = FilterChipDefaults.filterChipColors(containerColor = Soft, labelColor = Ink, selectedContainerColor = Green, selectedLabelColor = Color.White)

@Composable
fun softButtonColors() = ButtonDefaults.outlinedButtonColors(containerColor = Soft)

val SoftBorder = androidx.compose.foundation.BorderStroke(1.dp, Color.Transparent)

@Composable
fun ActionTile(label: String, icon: ImageVector, modifier: Modifier = Modifier, accent: Boolean = false, onClick: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(22.dp)).background(if (accent) GreenFill else Panel).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = if (accent) Color.White else Dark, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Dark, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun IconChip(icon: ImageVector, tint: Color = GreenDark, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val neutral = tint == GreenDark
    Box(modifier.size(size).background(if (neutral) Soft else tint.copy(alpha = .14f), RoundedCornerShape(size * .36f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (neutral) Ink else tint, modifier = Modifier.size(size * .5f))
    }
}

/* ------------------------------------------------ brand + headers */
@Composable
fun Brand(light: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(36.dp).background(if (light) Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x33FFFFFF))) else Gradient, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) { Icon(MudaIcons.AccountBalanceWallet, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Column {
            Text(L("MudaPay"), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = if (light) Color.White else Ink, letterSpacing = (-.4).sp)
            Text(L("Simple, secure payments"), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = if (light) Color.White.copy(alpha = .8f) else Muted)
        }
    }
}

/** Full-width green-to-blue banner. Tabs use [TabHeader] + [BalanceHero]. */
@Composable
fun GradientHeader(modifier: Modifier = Modifier, bottomPadding: Dp = 56.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Gradient)
            .drawBehind {
                drawCircle(Color.White.copy(alpha = .05f), radius = size.width * .42f, center = Offset(size.width * .98f, size.height * .05f))
            }
            .statusBarsPadding().padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = bottomPadding),
        content = content
    )
}

/** Large title at the top of a main tab (Home, Videos, Tasks, Withdraw, Profile). */
@Composable
fun TabHeader(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Dark, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

/** Round icon button used in headers. [badge] shows a small gold counter. */
@Composable
fun HeaderIcon(icon: ImageVector, description: String, onClick: () -> Unit, badge: Int = 0) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(Soft).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        BadgedBox(badge = { if (badge > 0) Badge(containerColor = DangerFill, contentColor = Color.White) { Text(if (badge > 99) "99+" else badge.toString()) } }) {
            Icon(icon, description, tint = Ink, modifier = Modifier.size(21.dp))
        }
    }
}

/** Balance card: label, big amount, optional caption and extra content. */
/** Remembers (on this phone only) whether the member chose to hide the balance with the eye icon. */
object BalancePrivacy {
    var hidden by mutableStateOf(false)
    private var loaded = false
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("mudapay_ui", Context.MODE_PRIVATE)
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        hidden = prefs(ctx).getBoolean("hide_balance", false)
    }
    fun toggle(ctx: Context) {
        load(ctx)
        hidden = !hidden
        prefs(ctx).edit().putBoolean("hide_balance", hidden).apply()
        WidgetSync.refresh(ctx)   // the home-screen widget follows the same switch
    }
}

/** Number that rolls from its previous value (0 the first time) to [target]. Only the display changes, never the real balance. */
@Composable
fun rememberCountUp(target: Double, durationMs: Int = 900): Double {
    val progress = remember { Animatable(0f) }
    var from by remember { mutableStateOf(0.0) }
    var to by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        from = from + (to - from) * progress.value
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    return from + (to - from) * progress.value
}

@Composable
fun BalanceHero(label: String, amount: String, caption: String? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, value: Double? = null, symbol: String = "", content: @Composable ColumnScope.() -> Unit = {}) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { BalancePrivacy.load(ctx) }
    val hidden = BalancePrivacy.hidden
    val shown = if (value != null) money(symbol, rememberCountUp(value)) else amount
    Column(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.tappable(RoundedCornerShape(24.dp), onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(30.dp).clip(CircleShape).clickable { BalancePrivacy.toggle(ctx) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (hidden) MudaIcons.VisibilityOff else MudaIcons.Visibility,
                    if (hidden) L("Show balance") else L("Hide balance"),
                    tint = Muted, modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(
            if (hidden) (if (symbol.isNotEmpty()) "$symbol ••••••" else "••••••") else shown,
            color = Dark, fontSize = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp, maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.padding(top = 4.dp)
        )
        if (caption != null) Text(caption, color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        content()
    }
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxWidth().background(Page).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 48.dp)) {
        Box(Modifier.align(Alignment.CenterStart).size(44.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Icon(MudaIcons.ArrowBack, "Back", tint = Ink, modifier = Modifier.size(24.dp))
        }
        Text(
            title, color = Dark, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp)
        )
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable
fun PageIntro(title: String, subtitle: String, icon: ImageVector) {
    Text(L(subtitle), color = Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null) {
    Column {
        Text(title, color = Dark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 1.dp))
    }
}

/** Section label with an optional action on the right ("See all"). */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Dark, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = GreenDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 6.dp, vertical = 4.dp))
    }
}

/* ------------------------------------------------ buttons + inputs */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false,
                  color: Color = Green, contentColor: Color = Color.White, icon: ImageVector? = null) {
    val label = softCase(text)
    if (color == Green) {
        val active = enabled && !loading
        Box(
            modifier.fillMaxWidth().height(52.dp).clip(BtnShape)
                .background(if (enabled) Green else Green.copy(alpha = .40f))
                .clickable(enabled = active, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = contentColor, strokeWidth = 2.5.dp)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) { Icon(icon, null, tint = contentColor, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)) }
                Text(label, color = contentColor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
        return
    }
    // a solid button with white text keeps a deep tone in dark mode (Blue / Danger / GreenDark turn light there, for text)
    val fill = when (color) { Blue -> BlueFill; Danger -> DangerFill; GreenDark -> GreenFill; Dark -> DarkFill; else -> color }
    Button(
        onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().height(54.dp), shape = BtnShape,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = contentColor, disabledContainerColor = fill.copy(alpha = .45f), disabledContentColor = contentColor.copy(alpha = .8f))
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = contentColor, strokeWidth = 2.5.dp)
        else {
            if (icon != null) { Icon(icon, null, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)) }
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

/** Compact secondary button. Use two side by side with Modifier.weight(1f). [onDark] for buttons that sit on a dark card. */
@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, onDark: Boolean = false) {
    val shape = RoundedCornerShape(14.dp)
    val fg = if (onDark) Color.White else Ink
    val bg = if (onDark) Color.White.copy(alpha = .12f) else Soft
    Row(
        modifier.height(46.dp).clip(shape).background(bg).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)) }
        Text(softCase(text), color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun InputField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text,
               password: Boolean = false, singleLine: Boolean = true, minLines: Int = 1, trailing: @Composable (() -> Unit)? = null) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(label) }, modifier = modifier.fillMaxWidth(), shape = BtnShape,
        singleLine = singleLine, minLines = minLines, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None, trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Green, focusedLabelColor = GreenDark, cursorColor = Green, unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = Soft, unfocusedContainerColor = Soft, unfocusedLabelColor = Muted,
            focusedTextColor = Ink, unfocusedTextColor = Ink
        )
    )
}

@Composable
fun Dropdown(label: String, value: String, options: List<Pair<String, String>>, logo: (String) -> String? = { null }, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Box {
            OutlinedButton(
                onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = BtnShape,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.Transparent), colors = ButtonDefaults.outlinedButtonColors(containerColor = Soft)
            ) {
                val cur = logo(value)
                if (cur != null) { PayLogoImage(cur, 26.dp); Spacer(Modifier.width(10.dp)) }
                Text(options.firstOrNull { it.first == value }?.second ?: value.ifEmpty { "Select" }, color = Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                Icon(MudaIcons.ExpandMore, null, tint = Muted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Panel)) {
                options.forEach { (k, v) ->
                    val lg = logo(k)
                    DropdownMenuItem(
                        text = { Row(verticalAlignment = Alignment.CenterVertically) { if (lg != null) { PayLogoImage(lg, 24.dp); Spacer(Modifier.width(10.dp)) }; Text(v, color = Ink) } },
                        onClick = { onSelect(k); open = false }
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------ cards + rows */
@Composable
fun InfoBanner(text: String, tone: Color = Blue, icon: ImageVector = MudaIcons.Info) {
    Row(Modifier.fillMaxWidth().background(tone.copy(alpha = .08f), RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = tone, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Ink, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
fun EmptyState(title: String, icon: ImageVector, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().card().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(icon, GreenDark, 56.dp)
        Spacer(Modifier.height(12.dp))
        Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Tile with an icon, a headline value and a caption. Two per row, with Modifier.weight(1f). */
@Composable
fun StatBox(title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.card().clip(CardShape).clickable(onClick = onClick).padding(16.dp)) {
        IconChip(icon, GreenDark, 38.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, color = Dark, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(softCase(subtitle), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
fun ContentRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit, tint: Color = GreenDark, trailing: String? = null) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().card(shape).clip(shape).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconChip(icon, tint, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (subtitle.isNotEmpty()) Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 1.dp))
        }
        if (trailing != null) Text(trailing, color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        else Icon(MudaIcons.ChevronRight, null, tint = Slate)
    }
}

@Composable
fun MenuCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().card().clip(CardShape).padding(vertical = 4.dp), content = content)
}

@Composable
fun MenuRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit, tint: Color = GreenDark, last: Boolean = false, trailing: String? = null) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(icon, tint, 42.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Dark, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (subtitle.isNotEmpty()) Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (trailing != null) Text(trailing, color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            else Icon(MudaIcons.ChevronRight, null, tint = Slate, modifier = Modifier.size(20.dp))
        }
        if (!last) Box(Modifier.padding(start = 70.dp, end = 14.dp).fillMaxWidth().height(1.dp).background(Hairline))
    }
}

@Composable
fun ListRow(title: String, icon: ImageVector, onClick: () -> Unit, subtitle: String = "", tint: Color = Ink, trailing: String? = null, showChevron: Boolean = false) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (tint == Ink) Dark else tint, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
        }
        if (trailing != null) Text(trailing, color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        else if (showChevron) Icon(MudaIcons.ChevronRight, null, tint = Slate, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun ListDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
}

@Composable
fun Pill(text: String, color: Color) {
    Text(softCase(text), color = color, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.background(color.copy(alpha = .12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
}

/* ------------------------------------------------ loading / error / remote data */
@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { SpinKit(color = Green) }
}

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit, offline: Boolean = false) {
    if (offline) { OfflineState(onRetry); return }
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(MudaIcons.CloudOff, null, tint = Slate, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(10.dp))
        Text(message, color = Ink, textAlign = TextAlign.Center, fontSize = 14.sp)
        Spacer(Modifier.height(14.dp))
        PrimaryButton("TRY AGAIN", onRetry, Modifier.width(200.dp), icon = MudaIcons.Refresh)
    }
}

/** Pulsing placeholder cards shown while a screen loads for the first time. */
@Composable
fun SkeletonCards(count: Int = 3) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(.35f, .85f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(count) {
            Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(.45f).height(14.dp).background(Line.copy(alpha = a), RoundedCornerShape(7.dp)))
                Box(Modifier.fillMaxWidth().height(12.dp).background(Line.copy(alpha = a), RoundedCornerShape(6.dp)))
                Box(Modifier.fillMaxWidth(.7f).height(12.dp).background(Line.copy(alpha = a), RoundedCornerShape(6.dp)))
            }
        }
    }
}

/** Loads once (and again when [refreshKey] changes, on pull-to-refresh, or when the content asks for a reload). */
@Composable
fun Remote(refreshKey: Any? = null, call: suspend () -> ApiResult, content: @Composable (JSONObject, () -> Unit) -> Unit) {
    var result by remember { mutableStateOf<ApiResult?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshKey, tick, Ui.refreshTick) {
        val fresh = call()
        val old = result
        // a failed refresh keeps what is already on screen instead of replacing it with an error
        result = if (!fresh.ok && old != null && old.ok) old else fresh
    }
    val up = Offline.networkUp
    LaunchedEffect(up) {
        val c = result
        if (up && c != null && (c.code == "network" || c.cached)) tick++
    }
    val r = result
    when {
        r == null -> SkeletonCards()
        r.ok -> {
            if (r.cached) StaleNote(r.cachedAt)
            content(r.data) { tick++ }
        }
        else -> ErrorBox(r.message, { result = null; tick++ }, offline = r.code == "network")
    }
}

/* ------------------------------------------------ images */
object ImageCache {
    // bounded by BYTES, not by count: an eighth of the app's heap, so a weak phone keeps less
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
    }
    private const val DISK_MAX = 12L * 1024 * 1024

    private fun diskFile(url: String): File? {
        val dir = File((Push.appOrNull() ?: return null).cacheDir, "img").apply { mkdirs() }
        val h = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, h.take(32))
    }

    private fun trim(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { total += it.length(); if (total > DISK_MAX) it.delete() }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        // decode smaller than the screen needs: far less memory and no stalls on low-end phones (Lite mode: even smaller)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = if (Offline.lowData) 360 else 720
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    suspend fun load(url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            try {
                val f = diskFile(url)
                val saved = if (f != null && f.exists()) decode(f.readBytes()) else null
                if (saved != null) saved.asImageBitmap() else {
                    val u = if (url.startsWith(Config.SITE)) url + (if (url.contains("?")) "&i=1" else "?i=1") else url
                    val conn = URL(u).openConnection().apply { connectTimeout = 10000; readTimeout = 20000 }
                    val bytes = conn.getInputStream().use { it.readBytes() }
                    val b = decode(bytes)
                    if (b != null && f != null) { f.writeBytes(bytes); f.parentFile?.let { trim(it) } }
                    b?.asImageBitmap()
                }
            } catch (e: Exception) { null }
        }
        if (bmp != null) cache.put(url, bmp)
        return bmp
    }
}

@Composable
fun RemoteImage(url: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, tapToLoad: Boolean = true, essential: Boolean = false) {
    var forced by remember(url) { mutableStateOf(false) }
    if (Offline.lowData && !essential && !forced) {
        Box(
            modifier.background(Line).then(if (tapToLoad) Modifier.clickable { forced = true } else Modifier),
            contentAlignment = Alignment.Center
        ) {
            if (tapToLoad) Icon(MudaIcons.Image, null, tint = Slate)
        }
    } else {
        val bmp by produceState<ImageBitmap?>(null, url) { value = ImageCache.load(url) }
        val b = bmp
        if (b != null) Image(b, null, modifier, contentScale = contentScale) else Box(modifier.background(Line))
    }
}

@Composable
fun Flag(code: String, size: Dp = 22.dp, ring: Color = Panel) {
    RemoteImage(flagUrl(code), Modifier.size(size).clip(CircleShape).border(1.5.dp, ring, CircleShape), ContentScale.Crop, essential = true)
}

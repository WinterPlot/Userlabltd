package io.mudapay.mobile

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private val ringColors = listOf(Color(0xFF22C55E), Color(0xFF06B6D4), Color(0xFF8B5CF6), Color(0xFF22C55E))

/** Avatar in a gradient ring; the ring turns while there is something new. */
@Composable
fun RingAvatar(name: String, photo: String, size: Int, spinning: Boolean = false, onClick: (() -> Unit)? = null) {
    val angle = if (spinning) {
        val t = rememberInfiniteTransition(label = "ring")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "angle").value
    } else 0f
    Box(Modifier.size((size + 10).dp).then(if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().rotate(angle).border(2.5.dp, Brush.sweepGradient(ringColors), CircleShape))
        MemberAvatar(name, size = size.dp, url = photo.takeIf { it.startsWith("http") })
    }
}

/** Pill switch between Friends and People. */
@Composable
fun PillTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(CircleShape).background(Soft).padding(4.dp)) {
        tabs.forEachIndexed { i, t ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) Green else Color.Transparent).clickable { onSelect(i) }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) { Text(t, color = if (on) Color.White else Muted, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun FriendRow(p: JSONObject, action: String, onClick: () -> Unit) {
    val name = p.optString("username")
    val unread = p.optInt("unread")
    var profile by remember { mutableStateOf(false) }
    if (profile) ProfileDialog(p.optInt("id")) { profile = false }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(22.dp))
            .background(if (unread > 0) Green.copy(alpha = 0.12f) else Soft).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RingAvatar(name, p.optString("photo"), 46, spinning = unread > 0) { profile = true }
        Column(Modifier.weight(1f)) {
            Text("@$name", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (unread > 0) "New messages" else "Tap to open", color = if (unread > 0) Green else Muted, fontSize = 12.sp)
        }
        Box(Modifier.clip(CircleShape).background(Green).padding(horizontal = 14.dp, vertical = 7.dp)) {
            Text(if (unread > 0) "$unread" else action, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
fun ChatHeader(name: String, photo: String, onBack: () -> Unit, menu: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Soft).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("‹", fontSize = 30.sp, color = Ink) }
        RingAvatar(name, photo, 38)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text("@$name", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Your MudaPay friend", color = Muted, fontSize = 12.sp)
        }
        menu()
    }
}

/** Soft dotted wallpaper behind the messages. */
fun Modifier.chatWallpaper(tint: Color): Modifier = drawBehind {
    val gap = 26.dp.toPx()
    var y = gap / 2
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) gap / 2 else gap
        while (x < size.width) {
            drawCircle(tint.copy(alpha = 0.10f), 1.6.dp.toPx(), Offset(x, y))
            x += gap
        }
        y += gap
        row++
    }
}

@Composable
fun DayChip(day: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(day, Modifier.clip(CircleShape).background(Soft).padding(horizontal = 12.dp, vertical = 4.dp), color = Muted, fontSize = 11.sp)
    }
}

/** Shown in an empty chat: one tap says hello. */
@Composable
fun SayHello(name: String, enabled: Boolean, send: (String) -> Unit) {
    val t = rememberInfiniteTransition(label = "wave")
    val tilt by t.animateFloat(-18f, 18f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "tilt")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("👋", Modifier.rotate(tilt), fontSize = 64.sp)
        Text("Say hello to @$name", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("👋 Hello!", "Amakuru?", "😊").forEach { s ->
                AssistChip(onClick = { send(s) }, label = { Text(s) }, enabled = enabled, shape = CircleShape)
            }
        }
    }
}

package io.mudapay.mobile

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Rose gift card. status: pending | accepted | declined | expired (missing = old rose, already paid). */
@Composable
fun RoseGiftCard(friendId: Int, m: JSONObject, onDone: (String) -> Unit) {
    val id = m.optInt("id")
    val mine = m.optBoolean("mine")
    val status = m.optString("status", "accepted")
    val roses = m.optInt("roses", 1).coerceIn(1, 100)
    val box = m.optString("gift") == "box"
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pulse by rememberInfiniteTransition(label = "rose").animateFloat(
        0.85f, 1.15f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )
    // One full spin and pop when the gift becomes accepted.
    val opened by animateFloatAsState(
        if (status == "accepted") 1f else 0f, spring(dampingRatio = 0.35f, stiffness = 60f), label = "open"
    )
    val shape = RoundedCornerShape(24.dp)

    fun answer(action: String) = scope.launch {
        busy = true
        val r = Api.call("POST", "/friends/$friendId/rose/$id/$action", JSONObject(), idem = "rose-$action-$id-gift-0001")
        busy = false
        onDone(if (!r.ok) r.error?.optString("message") ?: "Please try again."
               else if (action == "accept") (if (box) "Gift box accepted 🎁" else "Rose accepted 🌹")
               else (if (box) "Gift box declined" else "Rose declined"))
    }

    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.fillMaxWidth(0.88f)
                .background(Brush.linearGradient(listOf(Color(0xFF4A0A24), Color(0xFF9D174D), Color(0xFF3B0764))), shape)
                .border(1.dp, Color(0x66FDA4AF), shape).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(m.optString("label").ifEmpty { if (mine) "You sent a rose" else "A rose for you" }, color = Color.White, fontWeight = FontWeight.Bold)
            val rows = if (roses > 6) 2 else 1
            LazyHorizontalGrid(
                GridCells.Fixed(rows), Modifier.fillMaxWidth().height((rows * 56).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                items(roses) { i ->
                    val look = Modifier.graphicsLayer {
                        val s = if (status == "pending") { if (i % 2 == 0) pulse else 2f - pulse } else 1f
                        scaleX = s; scaleY = s
                        rotationZ = if (status == "accepted") opened * 360f else 0f
                        alpha = if (status == "declined" || status == "expired") 0.35f else 1f
                    }
                    if (box) Image(painterResource(R.drawable.gift_box), "Gift box", look.size(48.dp))
                    else Text("🌹", fontSize = 36.sp, modifier = look)
                }
            }
            val amount = m.optDouble("amount", 0.0)
            if (amount > 0) Text("${m.optString("symbol")} ${"%,.2f".format(amount)}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
            when {
                status == "pending" && !mine -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ answer("accept") }, enabled = !busy) { Text(if (busy) "Please wait…" else if (box) "Accept gift box" else "Accept rose") }
                    TextButton({ answer("decline") }, enabled = !busy) { Text("Decline", color = Color.White) }
                }
                else -> Text(when (status) {
                    "pending" -> "Waiting for them to accept"
                    "declined" -> "Declined, money returned to sender"
                    "expired" -> "Expired, money returned to sender"
                    else -> "Accepted ✓"
                }, color = Color(0xFFFECDD3))
            }
        }
    }
}

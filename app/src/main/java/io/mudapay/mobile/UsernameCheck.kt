package io.mudapay.mobile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class NameState { IDLE, SHORT, LETTER, CHECKING, FREE, TAKEN, BLOCKED, UNKNOWN }

/** Live availability of [name]; waits for a pause in typing. A result only ever belongs to the current name. */
@Composable
fun rememberNameState(name: String): NameState {
    var checked by remember { mutableStateOf("" to NameState.IDLE) }
    val local = when {
        name.isEmpty() -> NameState.IDLE
        !name.first().let { it in 'a'..'z' } -> NameState.LETTER
        name.length < 3 -> NameState.SHORT
        else -> null
    }
    LaunchedEffect(name) {
        if (local != null) return@LaunchedEffect
        delay(450)
        val r = Api.call("GET", "/friends/username-check", query = mapOf("u" to name), timeoutMs = 8000)
        checked = name to when {
            !r.ok -> NameState.UNKNOWN
            r.data.optBoolean("available") -> NameState.FREE
            r.data.optString("reason") == "taken" -> NameState.TAKEN
            else -> NameState.BLOCKED
        }
    }
    return local ?: if (checked.first == name) checked.second else NameState.CHECKING
}

private val NameOk = Color(0xFF22C55E)
private val NameBad = Color(0xFFEF4444)

/** Animated badge: breathing ring, spinning comet while checking, drawn tick with sparks, or a shaking cross. */
@Composable
fun NameBadge(name: String, state: NameState) {
    val main = MaterialTheme.colorScheme.primary
    val bad = state == NameState.TAKEN || state == NameState.BLOCKED
    val color by animateColorAsState(if (state == NameState.FREE) NameOk else if (bad) NameBad else main, tween(350), label = "color")
    val loop = rememberInfiniteTransition(label = "loop")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin")
    val breathe by loop.animateFloat(0.92f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
    val draw = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(state, name) {
        draw.snapTo(0f); burst.snapTo(0f); shake.snapTo(0f)
        if (state == NameState.FREE) {
            draw.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            burst.animateTo(1f, tween(650, easing = LinearOutSlowInEasing))
        } else if (bad) {
            draw.animateTo(1f, tween(250))
            for (x in floatArrayOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, tween(55))
        }
    }
    Box(Modifier.size(140.dp).graphicsLayer { translationX = shake.value * density }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 6.dp.toPx()
            val r = size.minDimension * 0.34f
            val line = Stroke(w, cap = StrokeCap.Round)
            val box = Offset(center.x - r, center.y - r)
            val oval = Size(r * 2, r * 2)
            drawCircle(color.copy(alpha = 0.12f), r * if (state == NameState.IDLE) breathe else 1f)
            drawCircle(color.copy(alpha = 0.25f), r, style = line)
            if (state == NameState.CHECKING) {
                for (i in 0..5) drawArc(color.copy(alpha = 1f - i * 0.15f), spin - i * 24f, 22f, false, box, oval, style = line)
            } else if (state == NameState.FREE || bad) {
                drawArc(color, -90f, 360f * draw.value, false, box, oval, style = line)
            }
            if (burst.value > 0f && burst.value < 1f) {
                for (i in 0 until 12) {
                    val a = i * PI.toFloat() / 6f
                    val d = r * (1.1f + 0.75f * burst.value)
                    drawCircle(
                        (if (i % 2 == 0) NameOk else main).copy(alpha = 1f - burst.value),
                        4.dp.toPx() * (1f - burst.value * 0.6f),
                        Offset(center.x + cos(a) * d, center.y + sin(a) * d)
                    )
                }
            }
            // small status disc with a tick or a cross
            if (state == NameState.FREE || bad) {
                val c = Offset(center.x + r * 0.72f, center.y + r * 0.72f)
                val s = 15.dp.toPx()
                drawCircle(color, s * draw.value, c)
                val t = 3.dp.toPx()
                if (bad) {
                    drawLine(Color.White, c + Offset(-s * .38f, -s * .38f), c + Offset(s * .38f, s * .38f), t, StrokeCap.Round)
                    drawLine(Color.White, c + Offset(s * .38f, -s * .38f), c + Offset(-s * .38f, s * .38f), t, StrokeCap.Round)
                } else {
                    val a = c + Offset(-s * .45f, 0f)
                    val b = c + Offset(-s * .12f, s * .34f)
                    val e = c + Offset(s * .48f, -s * .32f)
                    val p = draw.value
                    drawLine(Color.White, a, a + (b - a) * (p * 2).coerceAtMost(1f), t, StrokeCap.Round)
                    if (p > .5f) drawLine(Color.White, b, b + (e - b) * ((p - .5f) * 2), t, StrokeCap.Round)
                }
            }
        }
        AnimatedContent(
            targetState = name.firstOrNull()?.uppercase() ?: "@",
            transitionSpec = { slideInVertically { it } + fadeIn() togetherWith slideOutVertically { -it } + fadeOut() },
            label = "letter"
        ) { Text(it, color = color, fontSize = 38.sp, fontWeight = FontWeight.Bold) }
    }
}

/** One line under the field, sliding in when the state changes. */
@Composable
fun NameStatus(state: NameState) {
    val color = when (state) {
        NameState.FREE -> NameOk
        NameState.TAKEN, NameState.BLOCKED, NameState.LETTER -> NameBad
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AnimatedContent(
        targetState = state,
        transitionSpec = { slideInVertically { it / 2 } + fadeIn() togetherWith fadeOut() },
        label = "status"
    ) {
        val text = when (it) {
            NameState.IDLE -> ""
            NameState.SHORT -> "At least 3 characters"
            NameState.LETTER -> "Start with a letter"
            NameState.CHECKING -> "Checking…"
            NameState.FREE -> "Available"
            NameState.TAKEN -> "Already taken"
            NameState.BLOCKED -> "This name is not allowed"
            NameState.UNKNOWN -> "Could not check. You can still continue."
        }
        Text(if (text.isEmpty()) "" else L(text), color = color)
    }
}

package io.mudapay.mobile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Format milliseconds as m:ss (WhatsApp style). */
fun formatVoiceDuration(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

/**
 * WhatsApp-style voice note bubble: circular play/pause, animated waveform bars,
 * duration, timestamp. Uses MudaPay green for "mine" and Panel for received.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VoiceNoteBubble(
    audioUrl: String,
    durationMs: Int,
    mine: Boolean,
    createdAt: String,
    senderLabel: String,
    read: Boolean = false,
    onLongPress: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    var playing by remember(audioUrl) { mutableStateOf(false) }
    var loading by remember(audioUrl) { mutableStateOf(false) }
    var progress by remember(audioUrl) { mutableFloatStateOf(0f) }
    var error by remember(audioUrl) { mutableStateOf(false) }
    val player = remember(audioUrl) { MediaPlayer() }

    // Saved copy in the app's private storage, so the message plays without a connection.
    val offline = remember(audioUrl) {
        val id = java.security.MessageDigest.getInstance("SHA-256").digest(audioUrl.toByteArray()).joinToString("") { "%02x".format(it) }
        File(File(ctx.filesDir, "voice_offline"), "$id.m4a")
    }
    var saved by remember(audioUrl) { mutableStateOf(offline.exists()) }
    var saving by remember(audioUrl) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun download() {
        if (saving || saved) return
        saving = true
        scope.launch {
            saved = withContext(Dispatchers.IO) {
                val part = File(offline.path + ".part")
                try {
                    offline.parentFile?.mkdirs()
                    val c = java.net.URL(audioUrl).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    try {
                        check(c.responseCode == 200)
                        c.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                    } finally { c.disconnect() }
                    part.renameTo(offline)
                } catch (e: Exception) {
                    part.delete()
                    false
                }
            }
            saving = false
            if (!saved) Ui.notify(L("Voice note"), L("Download failed"))
        }
    }

    DisposableEffect(audioUrl) {
        onDispose {
            try { player.stop() } catch (_: Exception) {}
            try { player.release() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (isActive && playing) {
            try {
                val dur = player.duration.coerceAtLeast(1)
                progress = player.currentPosition.toFloat() / dur
                if (!player.isPlaying) {
                    playing = false
                    progress = 0f
                }
            } catch (_: Exception) { playing = false }
            delay(80)
        }
    }

    fun toggle() {
        if (loading) return
        if (playing) {
            try { player.pause() } catch (_: Exception) {}
            playing = false
            return
        }
        loading = true
        error = false
        try {
            player.reset()
            player.setDataSource(if (saved) offline.absolutePath else audioUrl)
            player.setOnPreparedListener {
                loading = false
                it.start()
                playing = true
            }
            player.setOnCompletionListener {
                playing = false
                progress = 0f
            }
            player.setOnErrorListener { _, _, _ ->
                loading = false
                playing = false
                error = true
                true
            }
            player.prepareAsync()
        } catch (_: Exception) {
            loading = false
            error = true
        }
    }

    val bubbleBg = if (mine) Green else Panel
    val barColor = if (mine) Color.White.copy(alpha = 0.85f) else GreenDark.copy(alpha = 0.75f)
    val barDim = if (mine) Color.White.copy(alpha = 0.35f) else GreenDark.copy(alpha = 0.28f)
    val textColor = if (mine) Color.White else Ink
    val playBg = if (mine) Color.White.copy(alpha = 0.22f) else Soft
    val playIcon = if (mine) Color.White else GreenDark

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(senderLabel, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp))
                .background(bubbleBg)
                .combinedClickable(onClick = { toggle() }, onLongClick = onLongPress)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(playBg)
                    .clickable { toggle() },
                contentAlignment = Alignment.Center
            ) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(20.dp), color = playIcon, strokeWidth = 2.dp)
                    playing -> Icon(MudaIcons.Stop, L("Pause"), tint = playIcon, modifier = Modifier.size(22.dp))
                    else -> Icon(MudaIcons.PlayArrow, L("Play"), tint = playIcon, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                WaveformBars(
                    progress = progress,
                    playing = playing,
                    barColor = barColor,
                    dimColor = barDim,
                    modifier = Modifier.fillMaxWidth().height(28.dp)
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (error) L("Unavailable") else formatVoiceDuration(
                            if (playing) ((durationMs.coerceAtLeast(0)) * progress).toInt() else durationMs
                        ),
                        color = textColor.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (createdAt.isNotEmpty()) {
                        Text(createdAt.drop(11).take(5) + if (mine && onLongPress != null) (if (read) " ✓✓" else " ✓") else "", color = textColor.copy(alpha = 0.65f), fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(32.dp).clip(CircleShape).background(playBg).clickable { download() }, contentAlignment = Alignment.Center) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), color = playIcon, strokeWidth = 2.dp)
                else Icon(if (saved) MudaIcons.Check else MudaIcons.Download, L(if (saved) "Saved" else "Download"), tint = playIcon, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun WaveformBars(
    progress: Float,
    playing: Boolean,
    barColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
) {
    val bars = 28
    val anim = rememberInfiniteTransition(label = "wave")
    val pulse by anim.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    // Fixed pseudo-random heights so the bubble looks like WhatsApp
    val heights = remember {
        floatArrayOf(
            0.35f, 0.55f, 0.8f, 0.45f, 0.7f, 0.95f, 0.5f, 0.65f, 0.4f, 0.85f,
            0.6f, 0.3f, 0.75f, 0.9f, 0.5f, 0.55f, 0.7f, 0.4f, 0.85f, 0.6f,
            0.45f, 0.75f, 0.5f, 0.95f, 0.35f, 0.65f, 0.8f, 0.45f
        )
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val gap = 2.5f
        val barW = ((w - gap * (bars - 1)) / bars).coerceAtLeast(2f)
        val playedUpTo = (progress * bars).toInt()
        for (i in 0 until bars) {
            var frac = heights[i % heights.size]
            if (playing && i == playedUpTo) frac = (frac + 0.15f * pulse).coerceAtMost(1f)
            val barH = (h * frac).coerceAtLeast(4f)
            val x = i * (barW + gap)
            val y = (h - barH) / 2f
            drawRoundRect(
                color = if (i <= playedUpTo) barColor else dimColor,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Hold-to-record mic control for the support composer (WhatsApp style).
 * On successful release (>= 700 ms), [onRecorded] is called with the file path and duration.
 */
@Composable
fun VoiceNoteRecorderButton(
    enabled: Boolean,
    busy: Boolean,
    onRecorded: (file: File, durationMs: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasMic = ok
        if (!ok) Ui.notify(L("Microphone"), L("Allow the microphone to send voice notes."))
    }

    var recording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var outFile by remember { mutableStateOf<File?>(null) }
    var startedAt by remember { mutableStateOf(0L) }

    fun stopRecorder(cancel: Boolean) {
        val rec = recorder
        recorder = null
        recording = false
        val file = outFile
        outFile = null
        val dur = elapsedMs
        elapsedMs = 0
        try { rec?.stop() } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        if (cancel || file == null || !file.exists() || dur < 700) {
            file?.delete()
            if (!cancel && dur < 700) Ui.notify(L("Voice note"), L("Hold a little longer to record."))
            return
        }
        onRecorded(file, dur)
    }

    fun startRecorder() {
        if (!enabled || busy || recording) return
        if (!hasMic) {
            perm.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val dir = File(ctx.cacheDir, "voice_notes").also { it.mkdirs() }
        val file = File(dir, "vn_${System.currentTimeMillis()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(64000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            outFile = file
            recorder = rec
            startedAt = SystemClock.elapsedRealtime()
            elapsedMs = 0
            recording = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } catch (e: Exception) {
            try { rec.release() } catch (_: Exception) {}
            file.delete()
            Ui.notify(L("Voice note"), L("Could not start recording."))
        }
    }

    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        while (isActive && recording) {
            elapsedMs = (SystemClock.elapsedRealtime() - startedAt).toInt()
            if (elapsedMs >= 180_000) { // 3 min hard stop
                stopRecorder(cancel = false)
                break
            }
            delay(100)
        }
    }

    DisposableEffect(Unit) {
        onDispose { if (recording) stopRecorder(cancel = true) }
    }

    val bg = when {
        recording -> Danger
        enabled && !busy -> Green
        else -> Green.copy(alpha = 0.4f)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        if (recording) {
            Text(formatVoiceDuration(elapsedMs), color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
        }
        Box(
            Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(bg)
                .pointerInput(enabled, busy, hasMic) {
                    detectTapGestures(
                        onPress = {
                            if (!enabled || busy) return@detectTapGestures
                            startRecorder()
                            val released = tryAwaitRelease()
                            if (recording) stopRecorder(cancel = !released)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(MudaIcons.Mic, L("Hold to record"), tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

/** Upload a recorded voice note to a support ticket. Returns true on success. */
suspend fun uploadSupportVoiceNote(ticketId: Int, file: File, durationMs: Int): Boolean {
    val bytes = withContext(Dispatchers.IO) { file.readBytes() }
    file.delete()
    // Api.upload only takes path + Upload; duration is sent as query param.
    val path = "/support/tickets/$ticketId/audio"
    // duration_ms is passed as an extra multipart form field (see Net.kt)
    val r = Api.upload(path, Upload("file", "voice.m4a||duration_ms=$durationMs", "audio/mp4", bytes))
    return r.ok
}

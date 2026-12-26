package io.mudapay.mobile

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File

/**
 * Chat voice recorder: hold the mic (right side) to record and release to send.
 * Slide up to lock (then delete / pause / send), slide left to cancel.
 */
@Composable
fun VoiceComposer(enabled: Boolean, busy: Boolean, onText: (String, () -> Unit) -> Unit, onRecorded: (File, Int) -> Unit) {
    var draft by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val ctx = LocalContext.current
    val view = LocalView.current
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var locked by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var elapsed by remember { mutableIntStateOf(0) }
    var levels by remember { mutableStateOf(listOf<Float>()) }
    var doneMs by remember { mutableStateOf(0L) }     // recorded before the last pause
    var since by remember { mutableStateOf(0L) }
    val recording = recorder != null
    val canRecord by rememberUpdatedState(enabled && !busy)
    val send by rememberUpdatedState(onRecorded)

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Ui.notify(L("Microphone"), L("Allow the microphone to send voice notes."))
    }

    fun length() = (doneMs + if (paused) 0L else SystemClock.elapsedRealtime() - since).toInt()

    fun finish(sendIt: Boolean) {
        val rec = recorder ?: return
        val ms = length()
        recorder = null
        val out = file
        file = null
        locked = false
        paused = false
        val stopped = try { rec.stop(); true } catch (_: Exception) { false }
        rec.release()
        if (sendIt && stopped && out != null && ms >= 700) { send(out, ms); return }
        out?.delete()
        if (sendIt && ms < 700) Ui.notify(L("Voice note"), L("Hold a little longer to record."))
    }

    fun start() {
        if (!canRecord || recorder != null) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val out = File(File(ctx.cacheDir, "voice_notes").also { it.mkdirs() }, "vn_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(64000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(out.absolutePath)
            rec.prepare()
            rec.start()
            file = out; doneMs = 0L; since = SystemClock.elapsedRealtime()
            elapsed = 0; levels = emptyList(); paused = false; locked = false
            recorder = rec
        } catch (e: Exception) {
            rec.release()
            out.delete()
            Ui.notify(L("Voice note"), L("Could not start recording."))
        }
    }

    fun togglePause() {
        val rec = recorder ?: return
        if (Build.VERSION.SDK_INT < 24) return
        try {
            if (paused) { rec.resume(); since = SystemClock.elapsedRealtime(); paused = false }
            else { rec.pause(); doneMs += SystemClock.elapsedRealtime() - since; paused = true }
        } catch (_: Exception) {}
    }

    LaunchedEffect(recording) {
        while (recorder != null) {
            if (!paused) {
                elapsed = length()
                val amp = try { recorder?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
                levels = (levels + (amp / 12000f).coerceIn(0.05f, 1f)).takeLast(40)
                if (elapsed >= 180_000) finish(true)     // 3 minute limit
            }
            delay(100)
        }
    }
    DisposableEffect(recording) {
        view.keepScreenOn = recording
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(Unit) { onDispose { finish(false) } }

    if (locked) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Soft).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatVoiceDuration(elapsed), color = Ink, fontWeight = FontWeight.Bold)
                val bar = Muted
                Canvas(Modifier.weight(1f).height(32.dp)) {
                    val step = size.width / 40
                    levels.forEachIndexed { i, v ->
                        val x = size.width - (levels.size - i) * step + step / 2
                        val h = size.height * v / 2
                        drawLine(bar, Offset(x, center.y - h), Offset(x, center.y + h), step * 0.5f, StrokeCap.Round)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton({ finish(false) }) { Icon(MudaIcons.DeleteOutline, L("Delete"), tint = Danger) }
                if (Build.VERSION.SDK_INT >= 24) TextButton({ togglePause() }) { Text(if (paused) L("Resume") else L("Pause"), color = Ink) }
                Box(Modifier.size(50.dp).clip(CircleShape).background(Green).clickable { finish(true) }, contentAlignment = Alignment.Center) {
                    Icon(MudaIcons.Send, L("Send"), tint = Color.White)
                }
            }
        }
        return
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (recording) {
            Text(formatVoiceDuration(elapsed) + "   ‹ " + L("Slide to cancel"), Modifier.weight(1f).padding(bottom = 16.dp), color = Danger)
        } else {
            OutlinedTextField(draft, { draft = it.take(1000) }, Modifier.weight(1f), placeholder = { Text(L("Message")) }, maxLines = 4, shape = RoundedCornerShape(28.dp))
        }
        if (!recording && draft.isNotBlank()) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(if (canRecord) Green else Green.copy(alpha = 0.4f))
                    .clickable(enabled = canRecord) { val sent = draft; onText(sent.trim()) { if (draft == sent) draft = "" } },
                contentAlignment = Alignment.Center
            ) { Icon(MudaIcons.Send, L("Send"), tint = Color.White) }
        } else
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (recording) {
                Icon(MudaIcons.Lock, null, tint = Muted)
                Text("↑", color = Muted)
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .background(if (recording) Danger else if (canRecord) Green else Green.copy(alpha = 0.4f))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            start()
                            while (recorder != null && !locked) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                if (change == null) { finish(false); break }
                                val moved = change.position - down.position
                                val released = !change.pressed
                                change.consume()
                                if (moved.y < -70.dp.toPx()) locked = true
                                else if (moved.x < -100.dp.toPx()) finish(false)
                                else if (released) finish(true)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(MudaIcons.Mic, L("Hold to record"), tint = Color.White)
            }
        }
    }
}

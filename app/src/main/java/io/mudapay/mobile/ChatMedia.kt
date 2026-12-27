package io.mudapay.mobile

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/** Asked once, on first start, after saying why. Location is still asked only when tracking is switched on. */
@Composable
fun FirstRunPermissions() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("mudapay_first_run", Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(!prefs.getBoolean("asked", false)) }
    fun done() { prefs.edit().putBoolean("asked", true).apply(); show = false }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { done() }
    if (show) AlertDialog(
        onDismissRequest = {},
        title = { Text(L("Allow access")) },
        text = { Text(L("Notifications for payments and messages, camera for QR codes, microphone for voice notes, and photos and videos to send them in chat.")) },
        confirmButton = {
            Button({
                val list = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
                list.addAll(mediaPermissions())
                ask.launch(list.toTypedArray())
            }) { Text(L("Continue")) }
        },
        dismissButton = { TextButton({ done() }) { Text(L("Not now")) } }
    )
}

private data class Item(val uri: Uri, val id: Long, val video: Boolean, val size: Long)

private fun loadItems(ctx: Context): List<Item> {
    val out = mutableListOf<Item>()
    listOf(false, true).forEach { video ->
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        try {
            ctx.contentResolver.query(base, arrayOf("_id", "_size", "date_added"), null, null, "date_added DESC")?.use { c ->
                var n = 0
                while (c.moveToNext() && n++ < 200) out.add(Item(ContentUris.withAppendedId(base, c.getLong(0)), c.getLong(0), video, c.getLong(1)))
            }
        } catch (_: Exception) {}
    }
    return out.sortedByDescending { it.id }
}

@Suppress("DEPRECATION")
private fun thumb(ctx: Context, i: Item): Bitmap? = try {
    val r = ctx.contentResolver
    if (Build.VERSION.SDK_INT >= 29) r.loadThumbnail(i.uri, android.util.Size(300, 300), null)
    else if (i.video) MediaStore.Video.Thumbnails.getThumbnail(r, i.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
    else MediaStore.Images.Thumbnails.getThumbnail(r, i.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
} catch (_: Exception) { null }

/** Photo resized to 1600 px JPEG; video as it is, up to 10 MB. */
private fun prepare(ctx: Context, i: Item): Upload? = try {
    if (i.video) {
        if (i.size > 10L * 1048576) null
        else Upload("file", "video.mp4", "video/mp4", ctx.contentResolver.openInputStream(i.uri)!!.use { it.readBytes() })
    } else {
        val bmp = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, i.uri)) { d, info, _ ->
            val big = maxOf(info.size.width, info.size.height)
            if (big > 1600) d.setTargetSize(info.size.width * 1600 / big, info.size.height * 1600 / big)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        } else ctx.contentResolver.openInputStream(i.uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 3 })!! }
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        Upload("file", "photo.jpg", "image/jpeg", bytes)
    }
} catch (_: Throwable) { null }

@Composable
fun AttachButton(friendId: Int, onNote: (String) -> Unit, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) open = true else onNote(L("Allow photos in the phone settings."))
    }
    OutlinedButton({ if (mediaPermissions().any { granted(ctx, it) }) open = true else ask.launch(mediaPermissions()) }, Modifier.fillMaxWidth(), enabled = !sending) {
        Text(if (sending) L("Sending…") else "📷 " + L("Photo or video"))
    }
    if (open) Gallery({ open = false }) { picked ->
        open = false
        sending = true
        scope.launch {
            var error = ""
            for (item in picked) {
                val file = withContext(Dispatchers.IO) { prepare(ctx, item) }
                if (file == null) { error = L("Videos must be under 10 MB."); continue }
                val r = Api.upload("/friends/$friendId/media", file)
                if (!r.ok) error = r.message.ifEmpty { L("Message not sent") }
            }
            sending = false
            onNote(error)
            onSent()
        }
    }
}

/** Full-screen grid of the phone's photos and videos; pick up to 5. */
@Composable
private fun Gallery(onClose: () -> Unit, onSend: (List<Item>) -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var picked by remember { mutableStateOf(listOf<Item>()) }
    LaunchedEffect(Unit) { items = withContext(Dispatchers.IO) { loadItems(ctx) } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClose) { Text(L("Cancel")) }
                    Spacer(Modifier.weight(1f))
                    Button({ onSend(picked) }, enabled = picked.isNotEmpty()) { Text(L("Send") + " (${picked.size})") }
                }
                val list = items
                if (list == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                else if (list.isEmpty()) Text(L("No photos or videos found."), Modifier.padding(24.dp))
                else LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(list, key = { it.uri.toString() }) { i ->
                        val image by produceState<Bitmap?>(null, i.uri) { value = withContext(Dispatchers.IO) { thumb(ctx, i) } }
                        val n = picked.indexOf(i) + 1
                        Box(Modifier.aspectRatio(1f).background(Color.DarkGray).clickable { picked = if (n > 0) picked - i else if (picked.size < 5) picked + i else picked }) {
                            image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            if (i.video) Text("▶", Modifier.align(Alignment.BottomStart).padding(6.dp), color = Color.White)
                            if (n > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFF15803D)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                                Text("$n", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Photos load by themselves; a video downloads and plays when tapped. Long press for delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaBubble(m: JSONObject, onLongPress: () -> Unit) {
    val ctx = LocalContext.current
    val video = m.optString("type") == "video"
    val url = m.optString("url")
    val file = remember(url) { File(ctx.cacheDir, "chat_" + url.substringAfterLast('/') + if (video) ".mp4" else ".jpg") }
    var ready by remember(url) { mutableStateOf(file.exists()) }
    var wanted by remember(url) { mutableStateOf(!video) }
    var viewing by remember { mutableStateOf(false) }
    LaunchedEffect(url, wanted) {
        if (wanted && !ready) ready = withContext(Dispatchers.IO) {
            val part = File(file.path + ".part")
            try {
                java.net.URL(url).openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(file)
            } catch (_: Exception) { part.delete(); false }
        }
        if (video && wanted && ready) viewing = true
    }
    val bmp = remember(ready) { if (ready && !video) BitmapFactory.decodeFile(file.path) else null }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = if (m.optBoolean("mine")) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(220.dp).clip(RoundedCornerShape(20.dp)).background(Color.DarkGray)
            .combinedClickable(onClick = { if (video) { wanted = true; if (ready) viewing = true } else if (ready) viewing = true }, onLongClick = onLongPress),
            contentAlignment = Alignment.Center) {
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (wanted && !ready) CircularProgressIndicator(color = Color.White)
            else if (video) Text("▶ " + L("Video"), color = Color.White)
        }
    }
    if (viewing) Dialog({ viewing = false; if (video) wanted = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (video) AndroidView({ c -> VideoView(c).apply { setVideoPath(file.path); setMediaController(MediaController(c)); start() } })
            else bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            TextButton({ viewing = false; if (video) wanted = false }, Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Text("✕", color = Color.White) }
        }
    }
}

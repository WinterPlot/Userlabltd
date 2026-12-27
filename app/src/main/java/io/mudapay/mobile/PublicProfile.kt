package io.mudapay.mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Cover picture, or the gradient while there is none. */
@Composable
fun CoverImage(url: String, modifier: Modifier) {
    val image by produceState<Bitmap?>(null, url) {
        value = if (url.startsWith("http")) withContext(Dispatchers.IO) {
            try { java.net.URL(url).openStream().use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
        } else null
    }
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF047857), Color(0xFF10B981))))) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Counts(p: JSONObject) {
    Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        listOf("subscribers" to "Subscribers", "subscriptions" to "Subscriptions").forEach { (key, label) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${p.optInt(key)}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(L(label), fontSize = 12.sp)
            }
        }
    }
}

/** Another member's profile with Subscribe / Unsubscribe. */
@Composable
fun ProfileDialog(userId: Int, onClose: () -> Unit) {
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(userId) {
        val r = Api.call("GET", "/social/profile/$userId")
        if (r.ok) profile = r.data else error = r.message
    }
    Dialog(onClose) {
        Surface(shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val p = profile
                if (p == null) { if (error.isEmpty()) CircularProgressIndicator() else Text(error) }
                else {
                    CoverImage(p.optString("cover"), Modifier.fillMaxWidth().height(130.dp))
                    RingAvatar(p.optString("username"), p.optString("photo"), 90)
                    Text("@" + p.optString("username"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Counts(p)
                    if (!p.optBoolean("me")) {
                        val on = p.optBoolean("subscribed")
                        val toggle: () -> Unit = {
                            scope.launch {
                                busy = true
                                val r = Api.call("POST", "/social/subscribe/$userId", JSONObject().put("on", !on))
                                if (r.ok) { profile = r.data; error = "" } else error = r.message
                                busy = false
                            }
                        }
                        if (on) OutlinedButton(toggle, Modifier.fillMaxWidth(), enabled = !busy) { Text(L("Unsubscribe")) }
                        else Button(toggle, Modifier.fillMaxWidth(), enabled = !busy) { Text(L("Subscribe")) }
                    }
                    if (error.isNotEmpty()) Text(error, color = Danger)
                }
                TextButton(onClose) { Text(L("Close")) }
            }
        }
    }
}

/** My cover, counts and the button to change the cover (Android's own photo picker). */
@Composable
fun MyCover() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(tick) {
        val r = Api.call("GET", "/social/profile/0")
        if (r.ok) profile = r.data
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            note = L("Sending…")
            val bytes = withContext(Dispatchers.IO) {
                try {
                    val bmp = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                        val w = info.size.width
                        if (w > 1280) d.setTargetSize(1280, info.size.height * 1280 / w)
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    } else ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 3 })!! }
                    ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
                } catch (_: Throwable) { null }
            }
            val r = bytes?.let { Api.upload("/social/cover", Upload("file", "cover.jpg", "image/jpeg", it)) }
            note = if (r?.ok == true) "" else r?.message ?: L("Could not send. Try again.")
            tick++
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        profile?.let { Counts(it) }
        CoverImage(profile?.optString("cover").orEmpty(), Modifier.fillMaxWidth().height(130.dp))
        OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text(L("Change cover picture")) }
        if (note.isNotEmpty()) Text(note)
    }
}

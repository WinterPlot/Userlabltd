package io.mudapay.mobile

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.json.JSONObject

private val COVERS = listOf(
    listOf(Color(0xFF047857), Color(0xFF10B981)),
    listOf(Color(0xFF9D174D), Color(0xFFF43F5E)),
    listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6)),
    listOf(Color(0xFF4C1D95), Color(0xFFA855F7)),
    listOf(Color(0xFF92400E), Color(0xFFF59E0B))
)

/** See the profile large, change the photo and pick a cover colour (the colour is saved on this phone only). */
@Composable
fun ProfilePreviewScreen() {
    val prefs = LocalContext.current.getSharedPreferences("profile_style", Context.MODE_PRIVATE)
    var cover by remember { mutableIntStateOf(prefs.getInt("cover", 0).coerceIn(0, COVERS.lastIndex)) }
    var username by remember { mutableStateOf("") }
    var editPhoto by remember { mutableStateOf(false) }
    var fullPhoto by remember { mutableStateOf(false) }
    val name = Session.user?.optString("full_name").orEmpty()

    LaunchedEffect(Unit) {
        val r = Api.call("GET", "/friends/me")
        if (r.ok) username = r.data.optString("username")
    }
    if (editPhoto) ProfilePhotoDialog { editPhoto = false }
    if (fullPhoto) Dialog({ fullPhoto = false }) {
        Box(Modifier.fillMaxWidth().clickable { fullPhoto = false }, contentAlignment = Alignment.Center) {
            MemberAvatar(name, size = 300.dp, url = Avatars.mine, filled = true)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().height(230.dp)) {
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(COVERS[cover])))
            Box(Modifier.align(Alignment.BottomCenter).clip(CircleShape).background(Color.White).padding(5.dp).clip(CircleShape).clickable { fullPhoto = true }) {
                MemberAvatar(name, size = 150.dp, url = Avatars.mine, filled = true)
            }
        }
        Text(name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (username.isNotEmpty()) Text("@$username", color = MaterialTheme.colorScheme.primary)
        Text("Tap the photo to see it full size")
        Button({ editPhoto = true }, Modifier.fillMaxWidth()) { Text("Change profile photo") }

        Text("Cover colour (only on this phone)", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            COVERS.forEachIndexed { i, c ->
                Box(Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(c))
                    .clickable { cover = i; prefs.edit().putInt("cover", i).apply() }, contentAlignment = Alignment.Center) {
                    if (i == cover) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        Text("How friends see you", fontWeight = FontWeight.SemiBold)
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MemberAvatar(name, size = 48.dp, url = Avatars.mine, filled = true)
                Text(if (username.isEmpty()) "No username yet" else "@$username")
            }
        }
    }
}

package io.mudapay.mobile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

/** Full-screen setup (birth date, username, optional photo) shown while the member has no username. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSetupGate(content: @Composable () -> Unit) {
    var step by remember { mutableIntStateOf(-1) }   // -1 checking, 0 done
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val date = rememberDatePickerState()

    LaunchedEffect(Unit) {
        val r = Api.call("GET", "/friends/me", timeoutMs = 8000)
        step = if (r.ok && r.data.optString("username").isEmpty()) { if (savedBirthDate().isEmpty()) 1 else 2 } else 0
    }
    fun post(path: String, body: JSONObject, next: Int) = scope.launch {
        busy = true; error = ""
        val r = Api.call("POST", path, body)
        if (r.ok) step = next else if (r.code == "demo_mode") step = 0 else error = "Could not save (${r.code}). Please try again."
        busy = false
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true; error = ""
            val bytes = withContext(Dispatchers.IO) { readAvatarForUpload(ctx, uri) }
            val ok = bytes != null && Api.upload("/account/avatar", Upload("file", "avatar.jpg", "image/jpeg", bytes)).ok
            if (ok) step = 0 else error = "Photo not uploaded. Try again or skip."
            busy = false
        }
    }
    if (step == 0) { content(); return }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (step) {
                1 -> {
                    Text("Your date of birth", style = MaterialTheme.typography.headlineMedium)
                    Text("You must be 18 or older.")
                    DatePicker(state = date, title = null)
                    Button({
                        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                        post("/account/birthday", JSONObject().put("birth_date", f.format(Date(date.selectedDateMillis!!))), 2)
                    }, Modifier.fillMaxWidth(), enabled = !busy && date.selectedDateMillis != null) { Text("Continue") }
                }
                2 -> {
                    Text("Choose a username", style = MaterialTheme.typography.headlineMedium)
                    Text("Friends find you with it. 3 to 20 letters, numbers or _.")
                    OutlinedTextField(name, { name = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(20) }, Modifier.fillMaxWidth(), prefix = { Text("@") }, singleLine = true)
                    Button({ post("/friends/username", JSONObject().put("username", name), 3) }, Modifier.fillMaxWidth(), enabled = !busy && name.length >= 3) { Text("Continue") }
                }
                3 -> {
                    Text("Add a profile picture", style = MaterialTheme.typography.headlineMedium)
                    Text("Members can see it under Find friends › People. You can hide yourself from that list there.")
                    Button({ pick.launch("image/*") }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Choose photo") }
                    TextButton({ step = 0 }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Skip") }
                }
                else -> CircularProgressIndicator()
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun JSONObject.list(key: String): List<JSONObject> = optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()

@Composable
private fun PersonRow(p: JSONObject, action: String?, onClick: () -> Unit) {
    val n = p.optString("username")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MemberAvatar(n, size = 44.dp, url = p.optString("photo").takeIf { it.startsWith("http") })
        Text("@$n", Modifier.weight(1f))
        if (action != null) Text(action, color = MaterialTheme.colorScheme.primary)
    }
}

/** Two tabs: my friends, and everyone on MudaPay who is listed. */
@Composable
fun FriendsScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(tab) {
            listOf("Friends", "People").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        if (tab == 0) MyFriends() else PeopleDirectory()
    }
}

/** Members who use MudaPay: photo, username, add. The switch at the top hides me from this list. */
@Composable
private fun PeopleDirectory() {
    var people by remember { mutableStateOf(listOf<JSONObject>()) }
    var visible by remember { mutableStateOf<Boolean?>(null) }
    var next by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val sent = remember { mutableStateMapOf<Int, String>() }
    val scope = rememberCoroutineScope()

    fun load(after: String) = scope.launch {
        busy = true; note = ""
        val r = Api.call("GET", "/friends/directory", query = mapOf("after" to after))
        if (r.ok) {
            visible = r.data.optBoolean("visible")
            people = if (after.isEmpty()) r.data.list("items") else people + r.data.list("items")
            next = r.data.optString("next")
        } else note = "Could not load people. Please try again."
        busy = false
    }
    LaunchedEffect(Unit) { load("") }

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Show me in this list", style = MaterialTheme.typography.titleMedium)
                        Text("Members see your username and profile photo. When off, friends and people who search your username can still find you.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(visible == true, { on ->
                        scope.launch {
                            busy = true
                            val r = Api.call("POST", "/friends/visibility", JSONObject().put("visible", on))
                            if (r.ok) { visible = on; note = "" } else note = "Could not change this setting."
                            busy = false
                        }
                    }, enabled = visible != null && !busy)
                }
                if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.error)
            }
        }
        items(people, key = { it.optInt("id") }) { p ->
            val id = p.optInt("id")
            val n = p.optString("username")
            val state = sent[id] ?: p.optString("state")
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MemberAvatar(n, size = 96.dp, url = p.optString("photo").takeIf { it.startsWith("http") })
                    Text("@$n", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Button({
                        scope.launch {
                            val r = Api.call("POST", "/friends/request", JSONObject().put("user_id", id))
                            if (r.ok) { sent[id] = if (state == "request") "friend" else "sent"; note = "" } else note = "Could not send the request."
                        }
                    }, Modifier.fillMaxWidth(), enabled = state == "" || state == "request") {
                        Text(when (state) { "friend" -> "Friends"; "sent" -> "Sent"; "request" -> "Accept"; else -> "Add friend" }, maxLines = 1)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator()
                else if (visible == null) TextButton({ load("") }) { Text("Retry") }
                else if (next.isNotEmpty()) TextButton({ load(next) }) { Text("Show more") }
                else if (people.isEmpty()) Text("Nobody else is listed yet.")
            }
        }
    }
}

/** Find friends, answer requests, and chat by voice. */
@Composable
private fun MyFriends() {
    var data by remember { mutableStateOf(JSONObject()) }
    var found by remember { mutableStateOf(listOf<JSONObject>()) }
    var messages by remember { mutableStateOf(listOf<JSONObject>()) }
    var chat by remember { mutableStateOf<JSONObject?>(null) }
    var q by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(chat, tick) {
        do {
            val c = chat
            val r = Api.call("GET", if (c == null) "/friends" else "/friends/${c.optInt("id")}/voice")
            if (r.ok) { if (c == null) data = r.data else messages = r.data.list("items") }
            delay(8000)
        } while (true)
    }
    LaunchedEffect(q) {
        delay(400)
        found = if (q.length < 3) emptyList() else Api.call("GET", "/friends/search", query = mapOf("q" to q)).data.list("items")
    }
    fun add(p: JSONObject) = scope.launch {
        val r = Api.call("POST", "/friends/request", JSONObject().put("user_id", p.optInt("id")))
        note = if (r.ok) "Request sent to @${p.optString("username")}" else "Could not send the request."
        tick++
    }
    Column(Modifier.fillMaxSize().padding(16.dp).imePadding()) {
        val c = chat
        if (c == null) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(q, { q = it.lowercase().trim() }, Modifier.fillMaxWidth(), label = { Text("Find by username") }, singleLine = true)
                if (note.isNotEmpty()) Text(note)
                found.forEach { p -> PersonRow(p, "Add") { add(p) } }
                data.list("requests").let { req ->
                    if (req.isNotEmpty()) Text("Friend requests", style = MaterialTheme.typography.titleMedium)
                    req.forEach { p -> PersonRow(p, "Accept") { add(p) } }
                }
                Text("Your friends", style = MaterialTheme.typography.titleMedium)
                data.list("friends").forEach { p -> PersonRow(p, "Chat") { messages = emptyList(); chat = p } }
            }
        } else {
            TextButton({ chat = null }) { Text("‹ @${c.optString("username")}") }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                messages.forEach { m ->
                    key("${m.optString("kind")}-${m.optInt("id")}") {
                        when (m.optString("kind", "voice")) {
                            "rose" -> RoseChatBubble(
                                label = m.optString("label").ifEmpty {
                                    if (m.optBoolean("mine")) "You sent a rose"
                                    else "You received a rose from @${c.optString("username")}"
                                },
                                roses = m.optInt("roses", 1),
                                amount = m.optDouble("amount"),
                                symbol = m.optString("symbol"),
                                mine = m.optBoolean("mine"),
                                createdAt = m.optString("created_at")
                            )
                            else -> VoiceNoteBubble(
                                m.optString("url"), m.optInt("duration_ms"), m.optBoolean("mine"),
                                m.optString("created_at"),
                                if (m.optBoolean("mine")) "You" else "@${c.optString("username")}"
                            )
                        }
                    }
                }
            }
            if (note.isNotEmpty()) Text(note)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SendRoseButton(c.optInt("id"), c.optString("username"), enabled = !busy) { note = it; tick++ }
            }
            VoiceNoteRecorderButton(enabled = !busy, busy = busy, onRecorded = { file, ms ->
                scope.launch {
                    busy = true
                    val bytes = withContext(Dispatchers.IO) { file.readBytes().also { file.delete() } }
                    // "name||field=value" adds a form field (see Net.kt)
                    val r = Api.upload("/friends/${c.optInt("id")}/voice", Upload("file", "voice.m4a||duration_ms=$ms", "audio/mp4", bytes))
                    note = if (r.ok) "" else "Voice message not sent."
                    busy = false; tick++
                }
            })
        }
    }
}

/** Send 1–100 roses to a friend (1 rose = 1 USD in local currency). */
@Composable
private fun SendRoseButton(friendId: Int, friendName: String, enabled: Boolean, onDone: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    var quote by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(onClick = {
        open = true
        scope.launch {
            val r = Api.call("GET", "/friends/$friendId/rose", query = mapOf("count" to "1"))
            if (r.ok) quote = r.data
        }
    }, enabled = enabled) { Text("🌹 Send rose") }
    if (open) {
        AlertDialog(
            onDismissRequest = { if (!busy) open = false },
            title = { Text("Send rose to @$friendName") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1 rose = $1 (converted to your currency).")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton({ count = (count - 1).coerceAtLeast(1) }, enabled = !busy && count > 1) { Text("−") }
                        Text("$count", style = MaterialTheme.typography.titleLarge)
                        TextButton({ count = (count + 1).coerceAtMost(100) }, enabled = !busy && count < 100) { Text("+") }
                    }
                    LaunchedEffect(count) {
                        val r = Api.call("GET", "/friends/$friendId/rose", query = mapOf("count" to "$count"))
                        if (r.ok) quote = r.data
                    }
                    val q = quote
                    if (q != null) {
                        val cost = q.optDouble("cost")
                        val sym = q.optString("send_symbol")
                        Text("You pay: $sym ${"%,.0f".format(cost)}")
                        Text("They receive: ${q.optString("receive_symbol")} ${"%,.2f".format(q.optDouble("credit"))}")
                    }
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        busy = true
                        val r = Api.call("POST", "/friends/$friendId/rose", JSONObject().put("count", count))
                        busy = false
                        if (r.ok) {
                            open = false
                            onDone("Sent $count rose${if (count == 1) "" else "s"} 🌹")
                        } else onDone(r.error?.optString("message") ?: "Could not send rose.")
                    }
                }, enabled = !busy && quote != null) { Text(if (busy) "Sending…" else "Send") }
            },
            dismissButton = { TextButton({ if (!busy) open = false }) { Text("Cancel") } }
        )
    }
}


/** Rose gift bubble in friend chat — custom rose image + "You sent / You received … from @username". */
@Composable
private fun RoseChatBubble(label: String, roses: Int, amount: Double, symbol: String, mine: Boolean, createdAt: String) {
    val align = if (mine) Alignment.CenterEnd else Alignment.CenterStart
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = align) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (mine) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.secondaryContainer
            ),
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Column(
                Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.rose_gift),
                    contentDescription = "Rose",
                    modifier = Modifier.size(72.dp),
                    contentScale = ContentScale.Fit
                )
                Text(
                    label,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                if (roses > 1) {
                    Text("× $roses", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                if (amount > 0 && symbol.isNotEmpty()) {
                    Text(
                        "$symbol ${if (amount == amount.toLong().toDouble()) "%,.0f".format(amount) else "%,.2f".format(amount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (createdAt.isNotEmpty()) {
                    Text(
                        createdAt.take(16).replace('T', ' '),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

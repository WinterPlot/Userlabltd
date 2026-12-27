package io.mudapay.mobile

import androidx.compose.foundation.background
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
                    val state = rememberNameState(name)
                    Text("Choose a username", style = MaterialTheme.typography.headlineMedium)
                    Text("Friends find you with it. 3 to 20 letters, numbers or _.")
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { NameBadge(name, state) }
                    OutlinedTextField(name, { name = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(20); error = "" }, Modifier.fillMaxWidth(),
                        prefix = { Text("@") }, singleLine = true, isError = state == NameState.TAKEN || state == NameState.BLOCKED || state == NameState.LETTER,
                        supportingText = { NameStatus(state) })
                    Button({ post("/friends/username", JSONObject().put("username", name), 3) }, Modifier.fillMaxWidth(),
                        enabled = !busy && (state == NameState.FREE || state == NameState.UNKNOWN)) { Text("Continue") }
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
    var open by remember { mutableStateOf<JSONObject?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PillTabs(listOf("Friends", "People"), tab) { tab = it }
        if (tab == 0) MyFriends(open) { open = null }
        else PeopleDirectory { open = it; tab = 0 }
    }
}

/** Members who use MudaPay: photo, username, add. The switch at the top hides me from this list. */
@Composable
private fun PeopleDirectory(openChat: (JSONObject) -> Unit) {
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
            Card(shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) {
                Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Green.copy(alpha = 0.22f), androidx.compose.ui.graphics.Color.Transparent))).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RingAvatar(n, p.optString("photo"), 90)
                    Text("@$n", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state == "friend") Button({ openChat(p) }, Modifier.fillMaxWidth()) { Text("Chat") }
                    else Button({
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
private fun MyFriends(start: JSONObject?, onStarted: () -> Unit) {
    var data by remember { mutableStateOf(JSONObject()) }
    var found by remember { mutableStateOf(listOf<JSONObject>()) }
    var messages by remember { mutableStateOf(listOf<JSONObject>()) }
    var chat by remember { mutableStateOf(start) }
    LaunchedEffect(Unit) { onStarted() }
    var q by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current

    LaunchedEffect(chat, tick) {
        do {
            val c = chat
            val r = Api.call("GET", if (c == null) "/friends" else "/friends/${c.optInt("id")}/voice", query = if (c == null) emptyMap() else mapOf("text" to "1", "money" to "1", "media" to "1", "seen" to if (owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) "1" else "0"))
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
                    req.forEach { p -> FriendRow(p, "Accept") { add(p) } }
                }
                Text("Your friends", style = MaterialTheme.typography.titleMedium)
                data.list("friends").forEach { p -> FriendRow(p, "Chat") { messages = emptyList(); chat = p } }
            }
        } else {
            ChatHeader(c.optString("username"), c.optString("photo"), { chat = null }) {
                ChatMenu(c.optInt("id"), c.optString("username"), onBlocked = { chat = null; tick++ }) { note = it }
            }
            selected?.let { m -> MessageActions(c.optInt("id"), m, { selected = null }) { note = it; tick++ } }
            Box(Modifier.weight(1f).fillMaxWidth().chatWallpaper(Muted)) {
            if (messages.isEmpty()) SayHello(c.optString("username"), !busy) { hello ->
                scope.launch {
                    busy = true
                    val r = Api.call("POST", "/friends/${c.optInt("id")}/text", JSONObject().put("text", hello))
                    if (!r.ok) note = L("Message not sent")
                    busy = false; tick++
                }
            }
            val shown = messages.asReversed()
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true) {
                items(shown.size, key = { "${shown[it].optString("kind")}-${shown[it].optInt("id")}" }) { i ->
                    val m = shown[i]
                    val day = m.optString("created_at").take(10)
                    Column {
                    if (i == shown.lastIndex || shown[i + 1].optString("created_at").take(10) != day) DayChip(day)
                    if (m.optString("kind") == "media") MediaBubble(m) { selected = m }
                    else if (m.optString("kind") == "transfer" || m.optString("kind") == "request") MoneyCard(m) { tick++ }
                    else if (m.optString("kind") == "rose") RoseGiftCard(c.optInt("id"), m) { note = it; tick++ }
                    else if (m.optString("kind") == "text") TextBubble(m.optString("text"), m.optBoolean("mine"), m.optString("created_at"), m.optBoolean("read")) { selected = m }
                    else VoiceNoteBubble(
                        m.optString("url"), m.optInt("duration_ms"), m.optBoolean("mine"), m.optString("created_at"),
                        if (m.optBoolean("mine")) "You" else "@${c.optString("username")}",
                        read = m.optBoolean("read"), onLongPress = { selected = m }
                    )
                    }
                }
            }
            }
            if (note.isNotEmpty()) Text(note)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SendGiftButton(false, c.optInt("id"), c.optString("username"), enabled = !busy) { note = it; tick++ }
                SendGiftButton(true, c.optInt("id"), c.optString("username"), enabled = !busy) { note = it; tick++ }
            }
            MoneyButtons(c.optInt("id"), c.optString("username")) { tick++ }
            AttachButton(c.optInt("id"), { note = it }) { tick++ }
            VoiceComposer(enabled = !busy, busy = busy, onText = { text, clear ->
                scope.launch {
                    busy = true
                    val r = Api.call("POST", "/friends/${c.optInt("id")}/text", JSONObject().put("text", text))
                    if (r.ok) { clear(); note = "" } else note = L("Message not sent")
                    busy = false; tick++
                }
            }, onRecorded = { file, ms ->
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

/** Send roses (1 USD each, up to 100) or gift boxes (10 USD each, up to 10). The transaction PIN approves every gift. */
@Composable
private fun SendGiftButton(box: Boolean, friendId: Int, friendName: String, enabled: Boolean, onDone: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    var quote by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var idem by remember { mutableStateOf(newIdemKey()) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val kind = if (box) "box" else "rose"
    val name = if (box) "Gift box" else "Rose"
    val icon = if (box) "🎁" else "🌹"
    val max = if (box) 10 else 100
    val presets = if (box) listOf(1, 2, 5, 10) else listOf(1, 3, 10, 25)

    fun send(pin: String) {
        scope.launch {
            busy = true
            val body = JSONObject().put("count", count).put("kind", kind)
            if (pin.isNotEmpty()) body.put("pin", pin)
            val r = Api.call("POST", "/friends/$friendId/rose", body, idem = idem)
            busy = false
            // keep the same key if the answer was lost, so a retry cannot charge twice
            if (r.http != 0) idem = newIdemKey()
            if (r.ok) {
                open = false
                onDone("$name sent $icon")
            } else onDone(r.error?.optString("message") ?: "Could not send the gift.")
        }
    }

    TextButton(onClick = {
        count = 1
        quote = null
        open = true
        idem = newIdemKey()
    }, enabled = enabled) {
        if (box) androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(R.drawable.gift_box), null, Modifier.size(40.dp))
        else Text("🌹")
        Text("  $name")
    }
    if (askPin) PinPromptDialog("Confirm payment", onDismiss = { askPin = false }) { pin -> askPin = false; send(pin) }
    if (open && !askPin) {
        AlertDialog(
            onDismissRequest = { if (!busy) open = false },
            title = { Text("$name for @$friendName") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (box) "1 gift box = $10 (converted to your currency)." else "1 rose = $1 (converted to your currency).")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        presets.forEach { n ->
                            TextButton({ count = n; idem = newIdemKey() }, enabled = !busy) { Text("$icon$n") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton({ count = (count - 1).coerceAtLeast(1); idem = newIdemKey() }, enabled = !busy && count > 1) { Text("−") }
                        Text("$count", style = MaterialTheme.typography.titleLarge)
                        TextButton({ count = (count + 1).coerceAtMost(max); idem = newIdemKey() }, enabled = !busy && count < max) { Text("+") }
                    }
                    LaunchedEffect(count) {
                        quote = null
                        val r = Api.call("GET", "/friends/$friendId/rose", query = mapOf("count" to "$count", "kind" to kind))
                        if (r.ok) quote = r.data
                        else onDone(r.error?.optString("message") ?: "Could not get the price.")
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
                    val pinRequired = quote?.optBoolean("pin_required") == true
                    AppLock.requireForPayment(ctx.findActivity(), "Confirm payment", "Confirm it's you to send this gift") {
                        if (pinRequired) askPin = true else send("")
                    }
                }, enabled = !busy && quote != null) { Text(if (busy) "Sending…" else "Send") }
            },
            dismissButton = { TextButton({ if (!busy) open = false }) { Text("Cancel") } }
        )
    }
}

package io.mudapay.mobile

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TextBubble(text: String, mine: Boolean, createdAt: String, read: Boolean, onLongPress: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp) else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
        val fill = if (mine) androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF15803D), androidx.compose.ui.graphics.Color(0xFF0E7490)))
        else androidx.compose.ui.graphics.SolidColor(Soft)
        val ink = if (mine) androidx.compose.ui.graphics.Color.White else Ink
        Column(
            Modifier.widthIn(max = 290.dp).clip(shape).background(fill).combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 15.dp, vertical = 9.dp)
        ) {
            androidx.compose.material3.Text(text, color = ink)
            Text(createdAt.drop(11).take(5) + if (mine) (if (read) "  ✓✓" else "  ✓") else "",
                color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End))
        }
    }
}

/** Long press on a message: copy, delete for me, delete for everyone (own messages only). */
@Composable
fun MessageActions(friendId: Int, message: JSONObject, onClose: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    fun delete(everyone: Boolean) = scope.launch {
        val r = Api.call("POST", "/friends/$friendId/messages/delete",
            JSONObject().put("kind", message.optString("kind")).put("id", message.optInt("id")).put("everyone", everyone))
        onDone(if (r.ok) "" else L("Could not delete"))
        onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(L("Message")) },
        text = {
            Column {
                if (message.optString("kind") == "text") TextButton({ clipboard.setText(AnnotatedString(message.optString("text"))); onClose() }) { Text(L("Copy")) }
                TextButton({ delete(false) }) { Text(L("Delete for me")) }
                if (message.optBoolean("mine")) TextButton({ delete(true) }) { Text(L("Delete for everyone")) }
            }
        },
        confirmButton = { TextButton(onClose) { Text(L("Cancel")) } }
    )
}

/** The ⋮ menu of a chat: report (optionally block) or block. */
@Composable
fun ChatMenu(friendId: Int, friendName: String, onBlocked: () -> Unit, onNote: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("scam") }
    var alsoBlock by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun send() = scope.launch {
        busy = true
        val report = dialog == "report"
        val r = Api.call("POST", "/friends/$friendId/" + if (report) "report" else "block",
            JSONObject().put("reason", reason).put("block", alsoBlock))
        busy = false
        dialog = ""
        if (!r.ok) onNote(L("Could not send. Try again."))
        else {
            if (report) onNote(L("Report sent"))
            if (!report || alsoBlock) onBlocked()
        }
    }
    Box {
        TextButton({ menu = true }) { Text("⋮") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(L("Report")) }, { menu = false; dialog = "report" })
            DropdownMenuItem({ Text(L("Block")) }, { menu = false; dialog = "block" })
        }
    }
    if (dialog.isNotEmpty()) AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text(L(if (dialog == "report") "Report" else "Block") + " @$friendName") },
        text = {
            Column {
                if (dialog == "report") {
                    listOf("scam" to "Scam or fraud", "harassment" to "Harassment or threats", "spam" to "Spam", "other" to "Something else").forEach { (code, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(reason == code, { reason = code }); Text(L(label)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(alsoBlock, { alsoBlock = it }); Text(L("Also block")) }
                    Text(L("Their last messages to you are sent to MudaPay support."))
                } else Text(L("They can no longer message you or send you money. Unblock in Settings."))
            }
        },
        confirmButton = { TextButton({ send() }, enabled = !busy) { Text(L(if (dialog == "report") "Report" else "Block")) } },
        dismissButton = { TextButton({ dialog = "" }) { Text(L("Cancel")) } }
    )
}

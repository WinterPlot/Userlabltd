package io.mudapay.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

/** One dialog for send, request and pay. [send] gets the body and a key that stays the same while the body does. */
@Composable
private fun MoneyDialog(title: String, askAmount: Boolean, askPin: Boolean, onClose: () -> Unit, path: String, base: JSONObject, onDone: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var risk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // same key on a retry, so a lost connection can never pay twice
    val key = remember(amount, note, risk) { UUID.randomUUID().toString() }
    val scope = rememberCoroutineScope()
    val needPin = askPin && Session.user?.bool("pin_enabled") == true
    fun go() = scope.launch {
        busy = true; error = ""
        val body = JSONObject(base.toString())
        if (askAmount) body.put("amount", amount.toLong()).put("note", note.trim())
        if (needPin) body.put("pin", pin)
        if (risk) body.put("risk_ack", true)
        val r = Api.call("POST", path, body, idem = key)
        busy = false
        if (r.ok) { onDone(); onClose() }
        else {
            val code = r.code
            if (code.contains("risk")) { risk = true; error = L("This payment looks unusual. Check the person, then press again.") }
            else error = r.message.ifEmpty { code }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (askAmount) {
                    OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(9) }, label = { Text(L("Amount") + " " + (Session.user?.str("symbol") ?: "")) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(note, { note = it.take(100) }, label = { Text(L("Note")) }, singleLine = true)
                }
                if (needPin) OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (error.isNotEmpty()) Text(error, color = Danger)
            }
        },
        confirmButton = {
            Button({ go() }, enabled = !busy && (!askAmount || (amount.toLongOrNull() ?: 0) > 0) && (!needPin || pin.length >= 4)) { Text(L("Confirm")) }
        },
        dismissButton = { TextButton(onClose, enabled = !busy) { Text(L("Cancel")) } }
    )
}

@Composable
fun MoneyButtons(friendId: Int, friendName: String, onDone: () -> Unit) {
    var mode by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ mode = "pay" }, Modifier.weight(1f)) { Text("💸 " + L("Send money")) }
        FilledTonalButton({ mode = "request-money" }, Modifier.weight(1f)) { Text("🤲 " + L("Request")) }
    }
    if (mode.isNotEmpty()) {
        val pay = mode == "pay"
        MoneyDialog((if (pay) L("Send money") else L("Request")) + " @$friendName", true, pay, { mode = "" }, "/friends/$friendId/$mode", JSONObject(), onDone)
    }
}

/** Receipt of a transfer, or a money request with its buttons. */
@Composable
fun MoneyCard(m: JSONObject, onDone: () -> Unit) {
    val request = m.optString("kind") == "request"
    val mine = m.optBoolean("mine")
    val status = m.optString("status")
    var paying by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun close(action: String) = scope.launch {
        busy = true
        Api.call("POST", "/requests/${m.optInt("id")}/$action")
        busy = false
        onDone()
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(Modifier.width(250.dp).clip(RoundedCornerShape(22.dp)).background(Soft).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(L(if (!request) (if (mine) "Money sent" else "Money received") else (if (mine) "You asked for" else "Asks you for")), color = Muted, fontSize = 12.sp)
            Text(m.optString("money"), color = if (request) Ink else Green, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            if (!m.isNull("pay_money")) Text(L("You pay") + " " + m.optString("pay_money"), color = Ink)
            val note = m.optString("note")
            if (note.isNotEmpty() && note != "null") Text(note, color = Ink)
            Text(m.optString("reference") + "  " + m.optString("created_at").drop(11).take(5), color = Muted, fontSize = 11.sp)
            if (request && status != "pending") Text(L(status.replaceFirstChar { it.uppercase() }), color = if (status == "paid") Green else Danger, fontWeight = FontWeight.Bold)
            if (request && status == "pending") {
                if (mine) TextButton({ close("cancel") }, enabled = !busy) { Text(L("Cancel request")) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ paying = true }, enabled = !busy) { Text(L("Pay")) }
                    OutlinedButton({ close("decline") }, enabled = !busy) { Text(L("Decline")) }
                }
            }
        }
    }
    if (paying) {
        val body = JSONObject()
        if (!m.isNull("pay_amount")) body.put("expected_pay", m.optInt("pay_amount"))
        val shown = if (m.isNull("pay_money")) m.optString("money") else m.optString("pay_money")
        MoneyDialog(L("Pay") + " " + shown, false, true, { paying = false }, "/requests/${m.optInt("id")}/pay", body, onDone)
    }
}

package io.mudapay.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Settings > Security: freeze with one tap, unfreeze with the password. */
@Composable
fun FreezeCard() {
    val scope = rememberCoroutineScope()
    var frozen by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val r = Api.call("GET", "/account/freeze")
        if (r.ok) frozen = r.data.optBoolean("frozen")
    }
    fun send(path: String, body: JSONObject) {
        busy = true
        scope.launch {
            val r = Api.call("POST", path, body)
            busy = false
            if (r.ok) frozen = r.data.optBoolean("frozen") else Ui.notify("Security", r.message)
        }
    }
    PrimaryButton(if (frozen) "Unfreeze account" else "Freeze account", { if (frozen) ask = true else send("/account/freeze", JSONObject()) },
        Modifier.fillMaxWidth(), loading = busy, color = if (frozen) Green else Danger)
    Text(L(if (frozen) "Your account is frozen. No money can leave it." else "Phone lost or stolen? Freeze to stop money leaving."), color = Muted, fontSize = 12.sp)
    if (ask) PasswordDialog("Unfreeze account", { ask = false }) { pw -> ask = false; send("/account/unfreeze", JSONObject().put("password", pw)) }
}

/** Log in screen: freeze from another phone with number + password. */
@Composable
fun RemoteFreezeLink(phone: String) {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    TextButton(onClick = {
        if (phone.isBlank()) Ui.notify("Freeze account", "Enter your phone number first.") else ask = true
    }) { Text(L("Phone stolen? Freeze my account"), color = Danger, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    if (ask) PasswordDialog("Freeze account", { ask = false }) { pw ->
        ask = false
        scope.launch {
            val r = Api.call("POST", "/auth/freeze", JSONObject().put("phone", phone.trim()).put("password", pw), auth = false)
            Ui.notify("Freeze account", if (r.ok) "Account frozen and all devices signed out." else r.message)
        }
    }
}

@Composable
private fun PasswordDialog(title: String, onClose: () -> Unit, onOk: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Panel,
        title = { Text(L(title), fontWeight = FontWeight.Bold) },
        text = { OutlinedTextField(pw, { pw = it }, label = { Text(L("Password")) }, visualTransformation = PasswordVisualTransformation(), singleLine = true) },
        confirmButton = { TextButton(onClick = { if (pw.isNotEmpty()) onOk(pw) }) { Text(L("Confirm")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(L("Cancel")) } }
    )
}

package io.mudapay.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Mandatory Transaction PIN (4–6 digits). The PIN lives on the server (table user_pins, stored hashed); the app never keeps it.
 * The server refuses to send money or withdraw until a PIN exists and the right PIN comes with the request; it cannot be turned off, only changed.
 *   - PinPromptDialog: asked right before a transfer / withdrawal is sent.
 *   - PinSetupHost: forces the "create your PIN" dialog (needs the account password) until the member has one.
 *   - TransactionPinSettings: the card in Settings to create or change the PIN.
 */
private fun digitsOnly(s: String) = s.filter { it.isDigit() }.take(6)

/**
 * Asks for the PIN and hands it back. The server decides whether it is right (and counts wrong tries).
 * With fingerprint approval on (see BioPin), the fingerprint comes first and releases the saved PIN; "Use PIN instead" is always there.
 */
@Composable
fun PinPromptDialog(title: String, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    val ctx = LocalContext.current
    val act = ctx.findActivity()
    var pin by remember { mutableStateOf("") }
    var useBio by remember { mutableStateOf(BioPin.enrolled && act != null && BioPin.available(ctx)) }
    var note by remember { mutableStateOf<String?>(null) }
    val canBio = BioPin.enrolled && act != null && BioPin.available(ctx)
    val submit by rememberUpdatedState(onSubmit)
    val promptTitle = L(title)

    LaunchedEffect(useBio) {
        if (useBio && act != null) {
            BioPin.unlock(act, promptTitle, { p -> submit(p) }, { msg -> note = msg.ifEmpty { null }; useBio = false })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(L(title), fontWeight = FontWeight.Bold) },
        text = {
            if (useBio) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(MudaIcons.Fingerprint, null, tint = GreenDark, modifier = Modifier.size(44.dp))
                    Text(L("Touch the fingerprint sensor to approve."), color = Ink, fontSize = 13.sp)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(L("Enter your transaction PIN to continue."), color = Ink, fontSize = 13.sp)
                    note?.let { Text(it, color = Muted, fontSize = 12.sp) }
                    InputField("Transaction PIN", pin, { pin = digitsOnly(it) }, keyboard = KeyboardType.NumberPassword, password = true)
                    if (canBio) TextButton(onClick = { note = null; useBio = true }) {
                        Icon(MudaIcons.Fingerprint, null, tint = GreenDark, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Use fingerprint"), color = GreenDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            if (!useBio) TextButton(enabled = pin.length >= 4, onClick = { onSubmit(pin) }) { Text(L("Confirm"), color = GreenDark, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            if (useBio) TextButton(onClick = { note = null; useBio = false }) { Text(L("Use PIN instead"), color = Muted) }
            else TextButton(onClick = onDismiss) { Text(L("Cancel"), color = Muted) }
        }
    )
}

private enum class PinMode { Enable, Change }

@Composable
private fun PinManageDialog(mode: PinMode, canUsePassword: Boolean, onClose: (changed: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var usePassword by remember { mutableStateOf(mode == PinMode.Enable) }   // creating the first PIN is proven with the account password
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val needsProof = mode != PinMode.Enable || canUsePassword
    val needsNew = true
    val proofOk = !needsProof || (if (usePassword) password.isNotEmpty() else current.length >= 4)
    val newOk = !needsNew || (pin.length in 4..6 && pin == again)
    val title = when (mode) { PinMode.Enable -> "Set a transaction PIN"; PinMode.Change -> "Change your PIN" }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose(false) },
        containerColor = Panel,
        title = { Text(L(title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mode == PinMode.Enable) Text(L("A transaction PIN is required to send money or withdraw. Choose 4 to 6 digits. You will need it every time. Do not share it with anyone."), color = Ink, fontSize = 13.sp)
                if (needsProof) {
                    if (usePassword) InputField("Account password", password, { password = it; error = null }, password = true)
                    else InputField("Current PIN", current, { current = digitsOnly(it); error = null }, keyboard = KeyboardType.NumberPassword, password = true)
                    if (canUsePassword && mode != PinMode.Enable) TextButton(onClick = { usePassword = !usePassword; error = null }) {
                        Text(L(if (usePassword) "Use my PIN instead" else "Forgot my PIN: use my password"), color = GreenDark, fontSize = 12.sp)
                    }
                }
                if (needsNew) {
                    InputField(if (mode == PinMode.Change) "New PIN (4–6 digits)" else "PIN (4–6 digits)", pin, { pin = digitsOnly(it); error = null }, keyboard = KeyboardType.NumberPassword, password = true)
                    InputField("Repeat the PIN", again, { again = digitsOnly(it); error = null }, keyboard = KeyboardType.NumberPassword, password = true)
                    if (again.isNotEmpty() && pin != again) Text(L("The two PINs are not the same."), color = Danger, fontSize = 12.sp)
                }
                error?.let { Text(it, color = Danger, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && proofOk && newOk, onClick = {
                busy = true; error = null
                scope.launch {
                    val body = JSONObject()
                    if (needsProof) { if (usePassword) body.put("password", password) else body.put("current_pin", current) }
                    if (needsNew) body.put("pin", pin)
                    val path = when (mode) { PinMode.Enable -> "/account/pin"; PinMode.Change -> "/account/pin/change" }
                    val r = Api.call("POST", path, body)
                    busy = false
                    if (r.ok) {
                        Ui.notify("Transaction PIN", when (mode) { PinMode.Enable -> "Transaction PIN is on."; PinMode.Change -> "Your PIN was changed." })
                        onClose(true)
                    } else error = r.message
                }
            }) { Text(if (busy) "…" else L("Save"), color = GreenDark, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { onClose(false) }, enabled = !busy) { Text(L("Cancel"), color = Muted) } }
    )
}

@Composable
fun TransactionPinSettings() {
    var tick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<JSONObject?>(null) }
    var mode by remember { mutableStateOf<PinMode?>(null) }
    LaunchedEffect(tick) { val r = Api.call("GET", "/account/pin"); if (r.ok) status = r.data }
    val s = status
    val enabled = s?.bool("enabled") == true

    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(L("Transaction PIN"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(L("A 4–6 digit PIN is required before every money transfer and withdrawal."), color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text(L(if (enabled) "On: nobody can send or withdraw your money without it." else "Not set: you cannot send or withdraw until you create a PIN."), color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        if (s != null && !enabled) TextButton(onClick = { mode = PinMode.Enable }) { Text(L("Create PIN"), color = GreenDark, fontWeight = FontWeight.Bold) }
        if (enabled) {
            TextButton(onClick = { mode = PinMode.Change }) { Text(L("Change PIN"), color = GreenDark, fontWeight = FontWeight.Bold) }
            BioPinSettingsRow()
            if ((s?.int("locked_for") ?: 0) > 0) InfoBanner("Too many wrong PINs. Sending and withdrawing are paused for a few minutes.", Danger, MudaIcons.Lock)
        }
    }
    mode?.let { m ->
        PinManageDialog(m, s?.bool("can_use_password") == true) { changed -> mode = null; if (changed) tick++ }
    }
}

/** Mounted once at the root: shows the "create your PIN" dialog whenever the account has no PIN (the server blocks money-out until it does). */
@Composable
fun PinSetupHost() {
    if (!Session.signedIn || !Session.pinSetupNeeded) return
    var canUsePassword by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        val r = Api.call("GET", "/account/pin")
        if (r.ok && r.data.bool("enabled")) { Session.pinSetupNeeded = false; return@LaunchedEffect }   // already has one (e.g. created on another phone)
        canUsePassword = if (r.ok) r.data.bool("can_use_password") else (Session.user?.optBoolean("has_password", true) ?: true)
    }
    canUsePassword?.let { cup -> PinManageDialog(PinMode.Enable, cup) { Session.pinSetupNeeded = false } }
}

/** Settings switch for fingerprint approval. Turning it on saves the PIN after the next payment the server accepts; the PIN stays as backup. */
@Composable
private fun BioPinSettingsRow() {
    val ctx = LocalContext.current
    if (!BioPin.available(ctx)) return
    val on = BioPin.enrolled || BioPin.armed
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(L("Approve payments with fingerprint"), color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                L(when {
                    BioPin.enrolled -> "On: touch the sensor instead of typing your PIN. Your PIN stays as backup."
                    BioPin.armed -> "Ready: your next payment asks for your PIN once, then the fingerprint takes over."
                    else -> "Skip typing your PIN. Your PIN stays as backup."
                }),
                color = Muted, fontSize = 12.sp
            )
        }
        Switch(checked = on, onCheckedChange = { want -> if (want) BioPin.arm() else BioPin.disable() })
    }
}

package io.mudapay.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Fraud and safety layer, app side. The server (risk_lib.php) scores each payment and sends "safety": {level, needs_ack, warnings[{code, severity, title, message}]}
 * with the link view and the member lookup. Medium risk: warnings are shown. High risk: the member must tick "I understand" (RiskConfirmDialog) and the app
 * then sends "risk_ack": true; without it the server answers 409 "risk_confirm_required". The server decides, the app only shows and relays the answer.
 */
object Safety {
    fun needsAck(s: JSONObject?): Boolean = s?.optBoolean("needs_ack", false) == true
}

/** One banner per warning: red = danger, amber = warn, blue = information. */
@Composable
fun SafetyBanners(safety: JSONObject?) {
    val arr = safety?.optJSONArray("warnings") ?: return
    if (arr.length() == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until arr.length()) {
            val w = arr.optJSONObject(i) ?: continue
            val sev = w.optString("severity")
            val tone = when (sev) { "danger" -> Danger; "warn" -> Amber; else -> Blue }
            InfoBanner(L(w.optString("title")) + ". " + L(w.optString("message")), tone, if (sev == "info") MudaIcons.Info else MudaIcons.Warning)
        }
    }
}

/** High risk: shows the warnings and asks the member to confirm that he understood before the payment can go on. */
@Composable
fun RiskConfirmDialog(safety: JSONObject?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text(L("Is this payment safe?"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SafetyBanners(safety)
                Text(L("Never pay to win a prize, get a loan or a job. Never pay someone who rushes you. MudaPay never asks you to send money to unlock your account."), color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Row(Modifier.fillMaxWidth().clickable { understood = !understood }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = understood, onCheckedChange = { understood = it }, colors = CheckboxDefaults.colors(checkedColor = Danger))
                    Text(L("I understand the risk. Transfers cannot be undone."), color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = understood) { Text(L("Continue anyway"), color = if (understood) Danger else Muted, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel"), color = GreenDark, fontWeight = FontWeight.Bold) } }
    )
}

/** "Report this link": reason + optional block, sent to POST /paylinks/code/{code}/report. */
@Composable
fun ReportLinkDialog(code: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val reasons = listOf("scam" to "Looks like a scam", "impersonation" to "Pretends to be someone else", "wrong_amount" to "Amount or goods not as agreed",
        "abusive" to "Abusive or threatening", "other" to "Something else")
    var reason by remember { mutableStateOf("scam") }
    var block by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = Panel,
        title = { Text(L("Report this link"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for ((k, label) in reasons) {
                    Row(Modifier.fillMaxWidth().clickable { reason = k }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == k, onClick = { reason = k })
                        Text(L(label), color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { block = !block }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = block, onCheckedChange = { block = it }, colors = CheckboxDefaults.colors(checkedColor = Green))
                    Text(L("Also block this business"), color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                }
                Text(L("Our team reviews every report. Do not share your PIN or password."), color = Muted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val r = Api.call("POST", "/paylinks/code/$code/report", JSONObject().put("reason", reason).put("block", block))
                    busy = false
                    if (r.ok) { Ui.notify("Report this link", "Thank you. Our team will review this link."); onDone() } else Ui.notify("Report this link", r.message)
                }
            }) { Text(L("Send report"), color = GreenDark, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(L("Cancel"), color = Muted) } }
    )
}

/** Warnings of one payment plus, for a HIGH risk, the "I understand" box. [acked] goes to the server as risk_ack. */
@Composable
fun RiskAckRow(safety: JSONObject?, acked: Boolean, onChange: (Boolean) -> Unit) {
    SafetyBanners(safety)
    if (Safety.needsAck(safety)) {
        Row(Modifier.fillMaxWidth().clickable { onChange(!acked) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = acked, onCheckedChange = onChange, colors = CheckboxDefaults.colors(checkedColor = Danger))
            Text(L("I understand the risk. Transfers cannot be undone."), color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
    }
}

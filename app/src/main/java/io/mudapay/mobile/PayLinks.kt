package io.mudapay.mobile

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import java.net.URI
import java.net.URLEncoder

/**
 * Payment links: a business gets paid through WhatsApp.
 *
 *   PayLinksScreen  (business)  create a link (fixed amount or "customer chooses"), send it on WhatsApp, copy / share it, close it, see what it earned.
 *   PayLinkScreen   (customer)  open a link (tap on https://<site>/pay/CODE or mudapay://paylink?c=CODE, or type the code) and pay it.
 *
 * Money moves through the normal transfer code on the server (PIN, limits, fees, merchant fee, cashback): POST /paylinks/code/{code}/pay.
 * The business name shown to the customer comes from the server (a verified business profile), never from the link text.
 */
object PayLinkNav {
    /** Code of the link the customer opened; consumed by the "PayLink" screen. */
    var code by mutableStateOf<String?>(null)

    private val CODE = Regex("^[A-Za-z0-9]{6,16}$")

    /** Pulls the code out of a pasted address (https://site/pay/CODE, mudapay://paylink?c=CODE) or a bare code. */
    fun parse(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 300) return null
        val found = Regex("[?&]c=([A-Za-z0-9]{6,16})").find(t)?.groupValues?.get(1)
            ?: Regex("/pay/([A-Za-z0-9]{6,16})").find(t)?.groupValues?.get(1)
            ?: t.takeIf { CODE.matches(it) }
        return found?.uppercase()
    }

    /** The link code carried by an incoming intent, or null. Only our own site and the mudapay:// scheme count. */
    fun from(i: Intent?): String? {
        val d = i?.data ?: return null
        val scheme = d.scheme?.lowercase().orEmpty()
        if (scheme == "mudapay" && d.host == "paylink") return parse(d.toString())
        if (scheme == "https" && (d.host.equals(siteHost(), ignoreCase = true) || d.host == "openinvest.alwaysdata.net" || d.host == "muda-pay.online") && d.path?.startsWith("/pay/") == true) return parse(d.toString())
        return null
    }

    private fun siteHost(): String = try { URI(Config.SITE).host.orEmpty() } catch (e: Exception) { "" }

    fun message(shop: String, title: String, amountText: String, url: String): String = buildString {
        append("*").append(shop).append("*\n")
        append(title)
        if (amountText.isNotEmpty()) append(" — ").append(amountText)
        append("\n\n").append(L("Pay securely with MudaPay:")).append("\n").append(url)
    }

    /** WhatsApp chat with one number (digits only), or the plain WhatsApp share sheet when no number is given. */
    fun sendOnWhatsApp(ctx: android.content.Context, phone: String, text: String) {
        val digits = phone.filter { it.isDigit() }
        if (digits.length >= 6) openUrl(ctx, "https://wa.me/$digits?text=" + URLEncoder.encode(text, "UTF-8"))
        else shareWhatsApp(ctx, text)
    }
}

/* ------------------------------------------------------------------ business: create + list */
@Composable
fun PayLinksScreen(nav: (String) -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().heroCard().padding(20.dp)) {
            Text(softCase(L("PAYMENT LINKS")), color = Color.White.copy(alpha = .85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
            Text(L("Get paid through WhatsApp"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(L("Create a link for an amount, send it to your customer on WhatsApp, and be paid as soon as they open it in MudaPay."), color = Color.White.copy(alpha = .9f), fontSize = 13.sp, lineHeight = 18.sp)
        }
        Remote(call = { Api.call("GET", "/merchant/me") }) { d, _ ->
            val profile = d.optJSONObject("profile")
            if (profile == null) {
                InfoBanner(L("Payment links are for businesses. Open your free business profile first."), Blue, MudaIcons.Storefront)
                PrimaryButton(softCase(L("OPEN MY BUSINESS PROFILE")), { nav("Merchant") }, icon = MudaIcons.Storefront)
            } else {
                NewLinkForm(profile) { refresh++ }
                LinkList(profile, refresh) { refresh++ }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun NewLinkForm(profile: JSONObject, base: String = "/paylinks", onCreated: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val symbol = profile.str("symbol").ifEmpty { Session.user?.str("symbol").orEmpty() }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var many by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(7) }
    var phone by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var idem by remember { mutableStateOf(newIdemKey()) }

    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L("New payment link"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        InputField(L("What is it for? (e.g. 2 bags of rice)"), title, { title = it.take(80) })
        InputField("${L("Amount")} ($symbol) — ${L("leave empty: the customer chooses")}", amount, { amount = it.filter { c -> c.isDigit() }.take(12) }, keyboard = KeyboardType.Number)
        if (amount.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabChip(L("One payment"), !many, Modifier.weight(1f)) { many = false }
                TabChip(L("Many payments"), many, Modifier.weight(1f)) { many = true }
            }
        }
        Text(L("Valid for"), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "1 day", 7 to "7 days", 30 to "30 days").forEach { (d, label) -> TabChip(L(label), days == d, Modifier.weight(1f)) { days = d } }
        }
        InputField(L("Customer's WhatsApp number (optional)"), phone, { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(20) }, keyboard = KeyboardType.Phone)
        Text(L("With the country code, e.g. +257 79 123 456. Empty: you choose the chat in WhatsApp."), color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        PrimaryButton(softCase(L("CREATE AND SEND ON WHATSAPP")), {
            busy = true
            scope.launch {
                val body = JSONObject().put("title", title.trim()).put("days", days)
                if (amount.isNotEmpty()) body.put("amount", amount.toLong()).put("reusable", many)
                val r = Api.call("POST", base, body, idem = idem)
                busy = false
                if (r.ok) {
                    idem = newIdemKey()
                    val d = r.data
                    val amt = if (d.isNull("amount")) "" else money(d.str("symbol"), d.dbl("amount"))
                    PayLinkNav.sendOnWhatsApp(ctx, phone, PayLinkNav.message(profile.str("business_name"), d.str("title"), amt, d.str("url")))
                    title = ""; amount = ""; many = false; phone = ""
                    onCreated()
                } else {
                    if (r.http != 0) idem = newIdemKey()
                    Ui.notify("Payment links", r.message)
                }
            }
        }, loading = busy, enabled = title.trim().length >= 2, icon = MudaIcons.Chat)
    }
}

@Composable
private fun LinkList(profile: JSONObject, refreshKey: Int, onChanged: () -> Unit) {
    Remote(refreshKey = refreshKey, call = { Api.call("GET", "/paylinks") }) { d, _ ->
        val items = d.list("items")
        val t = d.optJSONObject("totals")
        if (t != null && t.int("payments") > 0) {
            Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(L("Received through links"), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(money(t.str("symbol"), t.dbl("received")), color = GreenDark, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("${t.int("payments")} ${L(if (t.int("payments") == 1) "payment" else "payments")}", color = Ink, fontSize = 13.sp)
            }
        }
        if (items.isEmpty()) EmptyState(L("No payment links yet"), MudaIcons.Link)
        else {
            Text(L("Your links"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            items.forEach { LinkCard(profile, it, onChanged = onChanged) }
            MoreLinks("/paylinks", d) { LinkCard(profile, it, onChanged = onChanged) }
        }
    }
}

@Composable
fun LinkCard(profile: JSONObject, l: JSONObject, base: String = "/paylinks", canClose: Boolean = true, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val status = l.str("status")
    val open = status == "active"
    val tone = when (status) { "active" -> GreenDark; "paid" -> Blue; else -> Muted }
    val amountText = if (l.isNull("amount")) "" else money(l.str("symbol"), l.dbl("amount"))
    var closeAsk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.str("title"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2)
                Text(if (amountText.isNotEmpty()) amountText else L("Customer chooses the amount"), color = tone, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Pill(L(when (status) { "active" -> "OPEN"; "paid" -> "PAID"; "expired" -> "EXPIRED"; else -> "CLOSED" }), tone)
        }
        val paid = l.int("paid_count")
        Text(
            (if (paid > 0) "${paid} ${L(if (paid == 1) "payment" else "payments")} • ${money(l.str("symbol"), l.dbl("paid_total"))} • " else "") +
                "${L("Until")} ${l.str("expires_at").take(10)}" + (if (l.bool("reusable") && !l.isNull("amount")) " • ${L("Many payments")}" else ""),
            color = Muted, fontSize = 12.sp
        )
        if (open) {
            val msg = PayLinkNav.message(profile.str("business_name"), l.str("title"), amountText, l.str("url"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("WHATSAPP", { shareWhatsApp(ctx, msg) }, Modifier.weight(1f), icon = MudaIcons.Chat)
                PrimaryButton(softCase(L("COPY")), { copyToClipboard(ctx, "MudaPay link", l.str("url")); Ui.notify("Payment links", "Link copied.") }, Modifier.weight(1f), color = DarkFill, icon = MudaIcons.ContentCopy)
                PrimaryButton(softCase(L("SHARE")), { shareText(ctx, msg) }, Modifier.weight(1f), color = DarkFill, icon = MudaIcons.Share)
            }
            if (canClose) TextButton(onClick = { closeAsk = true }, enabled = !busy) { Text(L("Close link"), color = Danger, fontWeight = FontWeight.Bold) }
        }
    }
    if (closeAsk) {
        AlertDialog(
            onDismissRequest = { closeAsk = false }, containerColor = Panel,
            title = { Text(L("Close this link?"), fontWeight = FontWeight.Bold) },
            text = { Text(L("Nobody will be able to pay it any more. Payments already made stay in your balance."), color = Ink, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    closeAsk = false; busy = true
                    scope.launch {
                        val r = Api.call("POST", "$base/${l.int("id")}/close")
                        busy = false
                        if (!r.ok) Ui.notify("Payment links", r.message)
                        onChanged()
                    }
                }) { Text(L("Close link"), color = Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { closeAsk = false }) { Text(L("Cancel"), color = Muted) } }
        )
    }
}

/** "Load more": the next pages of a link list. Starts again whenever the first page is reloaded. */
@Composable
fun MoreLinks(path: String, first: JSONObject, row: @Composable (JSONObject) -> Unit) {
    val scope = rememberCoroutineScope()
    val extra = remember(first) { mutableStateListOf<JSONObject>() }
    var cursor by remember(first) { mutableStateOf(if (first.isNull("next_cursor")) null else first.optInt("next_cursor")) }
    var busy by remember(first) { mutableStateOf(false) }
    extra.forEach { row(it) }
    val c = cursor ?: return
    PrimaryButton(softCase(L("LOAD MORE")), {
        busy = true
        scope.launch {
            val r = Api.call("GET", path, query = mapOf("cursor" to c.toString()))
            busy = false
            if (r.ok) {
                extra.addAll(r.data.list("items"))
                cursor = if (r.data.isNull("next_cursor")) null else r.data.optInt("next_cursor")
            } else Ui.notify("Payment links", r.message)
        }
    }, loading = busy, color = DarkFill)
}

/* ------------------------------------------------------------------ customer: open + pay a link */
@Composable
fun PayLinkScreen(nav: (String) -> Unit) {
    val code = PayLinkNav.code
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (code == null) EnterCodeCard() else LinkToPay(code, nav)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EnterCodeCard() {
    var text by remember { mutableStateOf("") }
    val parsed = PayLinkNav.parse(text)
    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L("Pay a link"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(L("Got a MudaPay payment link on WhatsApp? Tap it, or paste it (or its code) here."), color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
        InputField(L("Link or code"), text, { text = it.take(300) })
        PrimaryButton(softCase(L("OPEN LINK")), { PayLinkNav.code = parsed }, enabled = parsed != null, icon = MudaIcons.Link)
    }
}

@Composable
private fun LinkToPay(code: String, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember(code) { mutableStateOf("") }      // what the customer types for an open-amount link
    var quoteFor by remember(code) { mutableStateOf("") }   // the amount the quote was asked for
    var done by remember(code) { mutableStateOf<JSONObject?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var idem by remember(code) { mutableStateOf(newIdemKey()) }
    var showRisk by remember(code) { mutableStateOf(false) }                       // high-risk warning dialog
    var riskAcked by remember(code) { mutableStateOf(false) }                      // the member confirmed he understood (sent as risk_ack)
    var riskOverride by remember(code) { mutableStateOf<JSONObject?>(null) }       // fresher warnings sent back by the server
    var showReport by remember { mutableStateOf(false) }

    fun leave() { PayLinkNav.code = null; nav("Home") }

    val finished = done
    if (finished != null) {
        Column(Modifier.fillMaxWidth().card().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(L("Payment sent"), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text(money(finished.str("symbol"), finished.dbl("amount")), color = Dark, fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Text(finished.optJSONObject("recipient")?.str("name").orEmpty(), color = Ink, fontSize = 15.sp)
            Text("${L("Reference")}: ${finished.str("reference")}", color = Muted, fontSize = 12.sp)
            PrimaryButton(softCase(L("DONE")), { leave() }, icon = MudaIcons.Home)
        }
        return
    }

    Remote(refreshKey = "$code|$quoteFor", call = {
        Api.call("GET", "/paylinks/code/$code", query = if (quoteFor.isNotEmpty()) mapOf("amount" to quoteFor) else emptyMap())
    }) { d, reload ->
        val status = d.str("status")
        val biz = d.optJSONObject("business")
        val pay = d.optJSONObject("pay")
        val open = d.bool("open_amount")
        val own = d.bool("own")
        val symbol = d.str("symbol")
        val shop = biz?.str("name").orEmpty().ifEmpty { "MudaPay" }
        val pinRequired = d.bool("pin_required")
        val safety = riskOverride ?: d.optJSONObject("safety")

        fun doPay(pin: String) {
            val p = pay ?: return
            busy = true
            scope.launch {
                val body = JSONObject().put("expected_pay", p.dbl("amount"))
                if (open) body.put("amount", quoteFor.toLongOrNull() ?: 0L)
                if (pin.isNotEmpty()) body.put("pin", pin)
                if (riskAcked) body.put("risk_ack", true)
                val res = Api.call("POST", "/paylinks/code/$code/pay", body, idem = idem)
                busy = false
                if (res.ok) {
                    idem = newIdemKey()
                    Session.balance = res.data.dbl("balance")
                    val to = res.data.optJSONObject("recipient")
                    Notify.moneySent(res.data.dbl("amount"), to?.str("name").orEmpty(), to?.str("phone").orEmpty(), res.data.str("reference"), res.data.str("note"), Session.balance)
                    done = res.data
                } else {
                    if (res.http != 0) idem = newIdemKey()
                    if (res.code == "risk_confirm_required") { riskAcked = false; riskOverride = res.error?.optJSONObject("safety") }   // read the warnings, then pay again
                    Ui.notify("Payment link", res.message)
                    if (res.code == "rate_changed" || res.code == "link_closed" || res.code == "link_under_review") reload()
                }
            }
        }

        fun proceed() { AppLock.requireForPayment(ctx.findActivity(), "Confirm payment", "Confirm it's you to pay this link") { if (pinRequired) askPin = true else doPay("") } }

        Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(shop, color = Dark, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(listOf(L(biz?.str("category").orEmpty()), biz?.str("city").orEmpty()).filter { it.isNotBlank() }.joinToString(" • "), color = Muted, fontSize = 12.sp)
                }
                if (biz?.bool("verified") == true) Pill(L("VERIFIED"), GreenDark)
            }
            Text(d.str("title"), color = Ink, fontSize = 15.sp)
            if (!open) Text(money(symbol, d.dbl("amount")), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 32.sp)

            when {
                status != "active" -> InfoBanner(
                    L(when (status) { "paid" -> "This link has already been paid."; "expired" -> "This payment link has expired. Ask the business for a new one."; "under_review" -> "This link is paused while we review reports about it. Do not pay until the business confirms it."; else -> "This payment link was closed by the business." }),
                    Danger, MudaIcons.Info
                )
                own -> InfoBanner(L("This is your own payment link. Share it with your customer."), Blue, MudaIcons.Info)
                else -> {
                    SafetyBanners(safety)
                    if (open) {
                        InputField("${L("Amount")} ($symbol)", typed, { typed = it.filter { c -> c.isDigit() }.take(12) }, keyboard = KeyboardType.Number)
                        PrimaryButton(softCase(L("SEE WHAT I PAY")), { quoteFor = typed }, enabled = typed.isNotEmpty() && typed != quoteFor, color = DarkFill, icon = MudaIcons.Search)
                    }
                    if (pay != null) {
                        if (pay.bool("cross_border") || pay.dbl("fee") > 0) {
                            Text("${L("They receive")} ${money(symbol, pay.dbl("receive_amount"))} • ${L("Fee")}: ${money(pay.str("symbol"), pay.dbl("fee"))}", color = Muted, fontSize = 12.sp)
                        }
                        PrimaryButton("PAY ${money(pay.str("symbol"), pay.dbl("amount"))}", { confirm = true }, loading = busy, icon = MudaIcons.NorthEast)
                    }
                }
            }
        }

        if (askPin) PinPromptDialog("Confirm payment", onDismiss = { askPin = false }) { pin -> askPin = false; doPay(pin) }
        if (confirm && pay != null) {
            AlertDialog(
                onDismissRequest = { confirm = false }, containerColor = Panel,
                title = { Text(L("Pay ${money(pay.str("symbol"), pay.dbl("amount"))}?"), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${L("To")}: $shop", color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${L("They receive")}: ${money(symbol, pay.dbl("receive_amount"))}", color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${L("Note")}: ${d.str("title")}", color = Ink, fontSize = 14.sp)
                        Text(L("Transfers are instant and cannot be undone. Make sure the person is right."), color = Muted, fontSize = 12.sp)
                        if (!Safety.needsAck(safety)) SafetyBanners(safety)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = false
                        if (Safety.needsAck(safety) && !riskAcked) showRisk = true else proceed()
                    }) { Text(L("Pay"), color = GreenDark, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(L("Cancel"), color = Muted) } }
            )
        }
        if (showRisk) RiskConfirmDialog(safety, onDismiss = { showRisk = false }) { showRisk = false; riskAcked = true; proceed() }
        if (!own && status != "closed") TextButton(onClick = { showReport = true }, modifier = Modifier.fillMaxWidth()) { Text(L("Report this link"), color = Muted) }
        if (showReport) ReportLinkDialog(code, onDismiss = { showReport = false }) { showReport = false }
    }
    TextButton(onClick = { PayLinkNav.code = null }, modifier = Modifier.fillMaxWidth()) { Text(L("Use another link"), color = Muted) }
}

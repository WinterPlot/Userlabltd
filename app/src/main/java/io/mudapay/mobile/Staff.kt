package io.mudapay.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Shop staff. Each cashier signs in with his OWN account: he creates links and sees payments for the shop,
 * the money goes to the owner, and no screen or server route here touches a balance.
 *
 *   StaffScreen  (owner)    invite / remove cashiers
 *   ShopsScreen  (cashier)  accept an invitation, then work for that shop
 */
@Composable
fun StaffScreen(nav: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var askPin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun add(pin: String) {
        busy = true
        scope.launch {
            val r = Api.call("POST", "/staff", JSONObject().put("phone", phone.trim()).put("pin", pin))
            busy = false
            if (r.ok) { phone = ""; refresh++; Ui.notify("Staff", L("Invitation sent. Your cashier must accept it.")) }
            else Ui.notify("Staff", r.message)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InfoBanner(L("Cashiers create payment links and see payments. They cannot withdraw or see your balance."), Blue, MudaIcons.Info)
        Remote(refreshKey = refresh, call = { Api.call("GET", "/staff") }) { d, _ ->
            Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(L("Add a cashier"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                InputField(L("Cashier's MudaPay phone number"), phone, { phone = it.take(20) }, keyboard = KeyboardType.Phone)
                PrimaryButton(softCase(L("INVITE")), { askPin = true }, loading = busy, enabled = phone.count { it.isDigit() } >= 6)
            }
            d.list("items").forEach { s ->
                Row(Modifier.fillMaxWidth().card().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.str("name"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(s.str("phone") + " • " + L(if (s.str("status") == "active") "Active" else "Waiting to accept"), color = Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val r = Api.call("POST", "/staff/${s.int("id")}/remove")
                            if (r.ok) refresh++ else Ui.notify("Staff", r.message)
                        }
                    }) { Text(L("Remove"), color = Danger, fontWeight = FontWeight.Bold) }
                }
            }
        }
        if (askPin) PinPromptDialog("Add a cashier", onDismiss = { askPin = false }) { pin -> askPin = false; add(pin) }
    }
}

@Composable
fun ShopsScreen() {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Int?>(null) }

    fun act(path: String) {
        scope.launch {
            val r = Api.call("POST", path)
            if (r.ok) { open = null; refresh++ } else Ui.notify("My shifts", r.message)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val shop = open
        if (shop == null) {
            Remote(refreshKey = refresh, call = { Api.call("GET", "/shops") }) { d, _ ->
                val items = d.list("items")
                if (items.isEmpty()) EmptyState(L("No shop has added you yet"), MudaIcons.Storefront)
                items.forEach { s ->
                    val id = s.int("owner_id")
                    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.str("business_name"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        if (s.str("city").isNotEmpty()) Text(s.str("city"), color = Muted, fontSize = 12.sp)
                        if (s.str("status") == "active") PrimaryButton(softCase(L("OPEN SHOP")), { open = id }, icon = MudaIcons.Storefront)
                        else PrimaryButton(softCase(L("ACCEPT")), { act("/shops/$id/accept") })
                        TextButton(onClick = { act("/shops/$id/leave") }) { Text(L("Leave"), color = Danger, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        } else {
            TextButton(onClick = { open = null }) { Text(L("All shops"), color = Muted) }
            ShopWork(shop)
        }
    }
}

@Composable
private fun ShopWork(owner: Int) {
    val base = "/shops/$owner/paylinks"
    var refresh by remember { mutableIntStateOf(0) }
    // the form stays outside Remote, so a reload never wipes what the cashier is typing
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    profile?.let { p -> NewLinkForm(p, base) { refresh++ } }
    Remote(refreshKey = refresh, call = { Api.call("GET", base) }) { d, reload ->
        LaunchedEffect(d) { profile = d }
        Text(d.str("business_name"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        PrimaryButton(softCase(L("REFRESH PAYMENTS")), reload, color = DarkFill, icon = MudaIcons.Refresh)
        Text(L("Recent payments"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        val payments = d.list("payments")
        if (payments.isEmpty()) Text(L("No payments yet"), color = Muted, fontSize = 13.sp)
        payments.forEach { p ->
            Column(Modifier.fillMaxWidth().card().padding(14.dp)) {
                Text(money(p.str("symbol"), p.dbl("amount")), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("${p.str("payer")} • ${p.str("title")}", color = Ink, fontSize = 13.sp)
                Text("${p.str("created_at").take(16)} • ${p.str("reference")}", color = Muted, fontSize = 12.sp)
            }
        }
        Text(L("Your links"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        d.list("items").forEach { LinkCard(d, it, base, it.bool("can_close")) { refresh++ } }
        MoreLinks(base, d) { LinkCard(d, it, base, it.bool("can_close")) { refresh++ } }
    }
}

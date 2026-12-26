package io.mudapay.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun match(text: String): String? {
    val t = text.lowercase(Locale.US)
    fun has(vararg words: String) = words.any { it in t }
    return when {
        has("new cash-out request", "id verified", "id not accepted", "id received", "agent") && !has("agent accepted your") -> "AgentDesk"
        has("friend", "voice message", "new message", "rose", "gift box") && !has("friends qualif", "invit") -> "Friends"
        has("referr", "qualif", "invit", "parrain") -> "Referrals"
        has("cash-out", "withdraw", "payout", "retrait", "agent accepted") -> "Withdraw"
        has("deposit", "dépôt") -> "Deposit"
        has("money request", "payment request", "requested", "group request") -> "Requests"
        has("support", "ticket", "dispute") -> "Support"
        has("rate alert") -> "RateAlerts"
        has("payment link") -> "PayLinks"
        has("password", "email", "sign-in", "device", "security", "pin ") -> "Settings"
        has("task") -> "Tasks"
        has("video") -> "Videos"
        has("sent", "received", "transfer", "bonus", "reward", "payment", "refund") -> "History"
        else -> null
    }
}

/** The screen a notification is about. The title decides first, then the message. */
fun notificationRoute(type: String, title: String, body: String): String? =
    match(title) ?: match(body) ?: match(type) ?: if (type == "credit") "History" else null

private fun group(route: String?): String = when (route) {
    "Friends" -> "Messages"
    "Withdraw", "Deposit", "Requests", "History", "PayLinks", "AgentDesk", "Referrals" -> "Money"
    else -> "Account"
}

@OptIn(ExperimentalMaterial3Api::class, DelicateCoroutinesApi::class)
@Composable
fun NotificationsScreen(nav: (String) -> Unit) {
    var filter by remember { mutableStateOf("All") }
    var allRead by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageIntro("Notifications", "Account updates, reward notices and announcements.", MudaIcons.Notifications)
        Remote(call = { Api.call("GET", "/notifications") }) { d, _ ->
            val symbol = Session.user?.str("symbol") ?: ""
            val all = d.list("items")
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Unread", "Money", "Messages", "Account").forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(L(f)) }, colors = mudaChipColors(), border = null, shape = RoundedCornerShape(50))
                }
            }
            if (!allRead && all.any { !it.bool("is_read") }) {
                TextButton({
                    allRead = true
                    Session.unread = 0
                    GlobalScope.launch(Dispatchers.Main) { Api.call("POST", "/notifications/read-all") }
                }) { Text(L("Mark all as read")) }
            }
            val items = all.filter {
                when (filter) {
                    "All" -> true
                    "Unread" -> !allRead && !it.bool("is_read")
                    else -> group(notificationRoute(it.str("type"), it.str("title"), it.str("message"))) == filter
                }
            }
            if (items.isEmpty()) EmptyState("No notifications yet", MudaIcons.NotificationsNone)
            var day = ""
            items.forEach { n ->
                val heading = if (n.str("created_at").startsWith(today)) "Today" else "Earlier"
                if (heading != day) { day = heading; Text(L(heading), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                val route = notificationRoute(n.str("type"), n.str("title"), n.str("message"))
                val unread = !allRead && !n.bool("is_read")
                fun markRead() {
                    if (!unread) return
                    Session.unread = (Session.unread - 1).coerceAtLeast(0)
                    GlobalScope.launch(Dispatchers.Main) { Api.call("POST", "/notifications/${n.int("id")}/read") }
                }
                fun details() {
                    markRead()
                    Ui.openMessage = InboxMsg(
                        n.str("type"), n.str("title").ifEmpty { "MudaPay" }, n.str("message"),
                        listOfNotNull(if (n.isNull("amount")) null else "Amount: ${money(symbol, n.dbl("amount"))}"),
                        n.str("created_at").take(16), route
                    )
                    nav(InboxMsg.ROUTE)
                }
                Column(Modifier.fillMaxWidth().card(RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).clickable { details() }.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(n.str("title"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (unread) Pill("NEW", Green)
                    }
                    Text(n.str("message"), color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(n.str("created_at").take(16), color = Slate, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        if (route != null) TextButton({ markRead(); nav(route) }) { Text(L(targetLabel(route))) }
                    }
                }
            }
        }
    }
}

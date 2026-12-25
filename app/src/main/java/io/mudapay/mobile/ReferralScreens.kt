package io.mudapay.mobile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.json.JSONObject

class ReferralsViewModel : ViewModel() {
    sealed interface State {
        object Loading : State
        class Error(val msg: String) : State
        class Data(val d: JSONObject) : State
    }

    var state by mutableStateOf<State>(State.Loading)
        private set

    init { load() }

    fun load() {
        state = State.Loading
        viewModelScope.launch {
            val r = Api.call("GET", "/referrals")
            state = if (r.ok) State.Data(r.data) else State.Error(r.message)
        }
    }
}

/** Dot-style QR code (see DotQr.kt). Kept under the old name so every screen that shows a QR code gets the new look. */
internal fun qrBitmap(text: String, size: Int = 720): ImageBitmap? = DotQr.render(text, size)?.asImageBitmap()

@Composable
fun ReferralsScreen(vm: ReferralsViewModel = viewModel()) {
    val user = Session.user ?: JSONObject()
    val symbol = user.str("symbol")
    var filter by remember { mutableStateOf("all") }
    var picked by remember { mutableStateOf<JSONObject?>(null) }
    val st = vm.state
    picked?.let { r ->
        val active = isActive(r)
        DetailDialog(DetailData(
            r.str("name", "Member"), MudaIcons.Groups, if (active) GreenDark else Blue,
            headline = if (active && r.dbl("earned") > 0) L("+") + money(symbol, r.dbl("earned")) else null,
            status = if (active) "Active" else if (isQualified(r)) "Qualified" else "Pending", subtitle = r.str("phone_masked"),
            rows = if (active && r.dbl("earned") > 0) listOf("Joined" to r.str("joined_at").take(10), "Earned" to money(symbol, r.dbl("earned"))) else listOf("Joined" to r.str("joined_at").take(10)),
            hint = if (active) "You earned a reward for this friend." else if (isQualified(r)) "This friend qualified." else "This friend has not qualified yet."
        )) { picked = null }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageIntro("My referrals", "Who joined with your link and who qualified for a reward.", MudaIcons.Groups) }
        item { InviteCard(user.str("referral_link")) }
        when (st) {
            is ReferralsViewModel.State.Loading -> item { LoadingBox() }
            is ReferralsViewModel.State.Error -> item { ErrorBox(st.msg, { vm.load() }) }
            is ReferralsViewModel.State.Data -> {
                val all = st.d.list("items")
                val sum = st.d.optJSONObject("summary")
                val total = if (sum != null && sum.has("total")) sum.int("total") else all.size
                val active = if (sum != null && sum.has("active")) sum.int("active") else all.count { isActive(it) }
                val earned = if (sum != null && sum.has("earned")) sum.dbl("earned") else all.sumOf { it.dbl("earned") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MiniStat("INVITED", total.toString(), Ink, Modifier.weight(1f)) { filter = "all" }
                        MiniStat("ACTIVE", active.toString(), GreenDark, Modifier.weight(1f)) { filter = "active" }
                        if (earned > 0) MiniStat("EARNED", money(st.d.str("symbol", symbol), earned), GreenDark, Modifier.weight(1f)) { filter = "active" }
                    }
                }
                val rule = st.d.optJSONObject("rule")
                if (rule != null && rule.dbl("reward") > 0) item { RuleCard(rule, st.d.str("symbol", symbol)) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("all" to "All", "active" to "Active", "pending" to "Pending").forEach { (k, label) ->
                            FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(label, fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(containerColor = Soft, labelColor = Ink, selectedContainerColor = Green, selectedLabelColor = Color.White), border = null, shape = RoundedCornerShape(50))
                        }
                    }
                }
                val shown = all.filter { filter == "all" || (filter == "active") == isActive(it) }
                if (shown.isEmpty()) item { EmptyState("No referrals here yet", MudaIcons.Groups, "Share your invite link or QR code to get started.") }
                items(shown) { r -> ReferralRow(r, st.d.str("symbol", symbol)) { picked = r } }
            }
        }
    }
}

private fun isActive(r: JSONObject) = r.str("status") == "active" || r.bool("active")
private fun isQualified(r: JSONObject) = r.str("status") == "qualified"

/** Progress towards the reward; the numbers come from the server ("rule" in GET /referrals). */
@Composable
private fun RuleCard(rule: JSONObject, symbol: String) {
    val done = rule.int("qualified")
    val need = rule.int("required").coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(L("%1 of %2 friends qualified").replace("%1", done.toString()).replace("%2", need.toString()), color = Dark, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        LinearProgressIndicator(progress = { (done.toFloat() / need).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = Green, trackColor = Soft)
        Text(L("You get %1 per friend once %2 friends qualify.").replace("%1", money(symbol, rule.dbl("reward"))).replace("%2", need.toString()), color = Ink, fontSize = 12.sp)
        Text(L("A friend counts with a verified ID and one payment of at least %1, held %2 days. Deposits don't count.").replace("%1", money(symbol, rule.dbl("min_payment"))).replace("%2", rule.int("hold_days").toString()), color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.card(RoundedCornerShape(18.dp)).tappable(onClick = onClick).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Slate, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
private fun ReferralRow(r: JSONObject, symbol: String, onClick: () -> Unit) {
    val active = isActive(r)
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(18.dp)).tappable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(Green.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            Text(r.str("name", "?").trim().take(1).uppercase(), color = GreenDark, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.str("name", "Member"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            val sub = listOf("Joined " + r.str("joined_at").take(10), r.str("phone_masked")).filter { it.isNotBlank() && it != "Joined " }.joinToString(" • ")
            Text(sub, color = Muted, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Pill(if (active) "Active" else if (isQualified(r)) "Qualified" else "Pending", if (active || isQualified(r)) GreenDark else Blue)
            if (active && r.dbl("earned") > 0) Text(L("+") + money(symbol, r.dbl("earned")), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun InviteCard(link: String) {
    val ctx = LocalContext.current
    val qr = remember(link) { if (link.isBlank()) null else qrBitmap(link) }
    val message = "Join me on MudaPay: $link"
    Column(Modifier.fillMaxWidth().card().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(L("Your invite"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        if (qr != null) {
            Box(Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(8.dp)) { Image(qr, "Invite QR code", Modifier.size(210.dp)) }
            Text(L("Friends can scan this to open your invite link."), color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Text(link.ifBlank { "—" }, color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center)
        PrimaryButton("SHARE ON WHATSAPP", { shareWhatsApp(ctx, message) }, color = Color(0xFF25D366), icon = MudaIcons.Chat, enabled = link.isNotBlank())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("COPY", { copyToClipboard(ctx, "Invite link", link); Ui.notify("Copied", "Your invite link was copied.") }, Modifier.weight(1f), color = Dark, icon = MudaIcons.ContentCopy, enabled = link.isNotBlank())
            PrimaryButton("SHARE", { shareText(ctx, message) }, Modifier.weight(1f), icon = MudaIcons.Share, enabled = link.isNotBlank())
        }
    }
}

package io.mudapay.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/** Exchange-rate alerts: pick a pair of countries and a target rate; the server notifies the member when the rate gets there. */
@Composable
fun RateAlertsScreen() {
    var refresh by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().background(Gradient, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(MudaIcons.NotificationsActive, null, tint = Color.White, modifier = Modifier.size(28.dp))
            Text(L("Rate alerts"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(L("Get a notification when the exchange rate reaches the target you set."), color = Color.White.copy(alpha = .92f), fontSize = 13.sp)
        }
        Remote(refreshKey = refresh, call = { Api.call("GET", "/rates/alerts") }) { d, reload ->
            RateAlertsBody(d) { refresh++; reload() }
        }
        Text(L("Alerts are checked about every 15 minutes. Each alert is sent once."), color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun RateAlertsBody(d: JSONObject, reload: () -> Unit) {
    val scope = rememberCoroutineScope()
    val arr = d.optJSONArray("countries")
    val countries = remember(d) { (0 until (arr?.length() ?: 0)).map { val o = arr!!.getJSONObject(it); Triple(o.str("code"), o.str("name"), o.str("currency")) } }
    val options = countries.map { it.first to "${it.second} (${it.third})" }
    val max = d.int("max_active").let { if (it <= 0) 10 else it }
    var from by remember { mutableStateOf(d.str("home").ifEmpty { countries.firstOrNull()?.first ?: "" }) }
    var to by remember { mutableStateOf(countries.firstOrNull { it.first != from }?.first ?: "") }
    var direction by remember { mutableStateOf("above") }
    var target by remember { mutableStateOf("") }
    var rateText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val list = d.optJSONArray("alerts")
    val alerts = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }
    val active = alerts.filter { it.bool("active") }
    val reached = alerts.filter { !it.bool("active") }

    LaunchedEffect(from, to) {
        rateText = ""
        if (from.isNotEmpty() && to.isNotEmpty() && from != to) {
            val r = Api.call("GET", "/rates/pair", query = mapOf("from" to from, "to" to to))
            if (r.ok) rateText = "1 ${r.data.str("from_currency")} = ${fmtRate(r.data.dbl("rate"))} ${r.data.str("to_currency")}"
        }
    }

    val targetValue = target.toDoubleOrNull() ?: 0.0
    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L("New alert"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Dropdown(L("Send from"), from, options) { from = it; error = null }
        Dropdown(L("Receive in"), to, options) { to = it; error = null }
        if (rateText.isNotEmpty()) Text("${L("Today")}: $rateText", color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        else if (from == to) Text(L("Choose two different countries."), color = Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabChip(L("Goes above"), direction == "above", Modifier.weight(1f)) { direction = "above"; error = null }
            TabChip(L("Drops below"), direction == "below", Modifier.weight(1f)) { direction = "below"; error = null }
        }
        InputField(L("Target rate"), target, { target = it.filter { c -> c.isDigit() || c == '.' }.take(14); error = null }, keyboard = KeyboardType.Decimal)
        error?.let { Text(it, color = Danger, fontSize = 12.sp) }
        PrimaryButton(
            L("Create alert"),
            onClick = {
                scope.launch {
                    busy = true; error = null
                    val r = Api.call("POST", "/rates/alerts", body = JSONObject().put("from", from).put("to", to).put("direction", direction).put("target", targetValue))
                    busy = false
                    if (r.ok) { target = ""; reload() } else error = L(r.message)
                }
            },
            enabled = !busy && from != to && targetValue > 0 && active.size < max,
            loading = busy
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(L("Active alerts"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text("${active.size}/$max", color = Muted, fontSize = 12.sp)
    }
    if (active.isEmpty()) Text(L("No active alerts yet."), color = Muted, fontSize = 13.sp)
    active.forEach { a ->
        val cur = if (a.isNull("current_rate")) 0.0 else a.dbl("current_rate")
        val tgt = a.dbl("target")
        Row(Modifier.fillMaxWidth().card().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${a.str("from_currency")} → ${a.str("to_currency")}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("${L(if (a.str("direction") == "above") "Notify me when above" else "Notify me when below")} ${fmtRate(tgt)}", color = Ink, fontSize = 13.sp)
                if (cur > 0) {
                    val gap = (tgt / cur - 1.0) * 100.0
                    Text("${L("Now")}: ${fmtRate(cur)} • ${String.format(Locale.US, "%.1f", kotlin.math.abs(gap))}% ${L("away")}", color = Muted, fontSize = 12.sp)
                }
            }
            IconButton(onClick = { scope.launch { Api.call("POST", "/rates/alerts/${a.int("id")}/delete", body = JSONObject()); reload() } }) {
                Icon(MudaIcons.DeleteOutline, L("Delete"), tint = Muted)
            }
        }
    }

    if (reached.isNotEmpty()) {
        Text(L("Reached"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        reached.forEach { a ->
            Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${a.str("from_currency")} → ${a.str("to_currency")}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${L(if (a.str("direction") == "above") "Notify me when above" else "Notify me when below")} ${fmtRate(a.dbl("target"))}", color = Muted, fontSize = 12.sp)
                Text("${fmtRate(a.dbl("triggered_rate"))} • ${a.str("triggered_at").take(10)}", color = GreenDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

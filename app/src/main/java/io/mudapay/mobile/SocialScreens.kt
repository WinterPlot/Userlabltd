package io.mudapay.mobile

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/* ------------------------------------------------------------------ notifications */
@Composable
fun NotificationsScreen(nav: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageIntro("Notifications", "Account updates, reward notices and announcements.", MudaIcons.Notifications)
        Remote(call = { Api.call("GET", "/notifications") }) { d, _ ->
            val symbol = Session.user?.str("symbol") ?: ""
            LaunchedEffect(Unit) {   // like the website: opening the list marks everything as read
                if (d.int("unread") > 0) { Api.call("POST", "/notifications/read-all"); Session.unread = 0 }
            }
            val items = d.list("items")
            if (items.isEmpty()) EmptyState("No notifications yet", MudaIcons.NotificationsNone)
            items.forEach { n ->
                val credit = n.str("type") == "credit"
                val tone = if (credit) GreenDark else Blue
                val open = {
                    Ui.openMessage = InboxMsg(
                        n.str("type"), n.str("title").ifEmpty { "MudaPay" }, n.str("message"),
                        listOfNotNull(if (n.isNull("amount")) null else "Added to your balance: ${money(symbol, n.dbl("amount"))}"),
                        n.str("created_at").take(16), null
                    )
                    nav(InboxMsg.ROUTE)
                }
                Row(Modifier.fillMaxWidth().card(RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).clickable { open() }.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(42.dp).background(tone.copy(alpha = .12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(if (credit) MudaIcons.AddCircle else MudaIcons.Notifications, null, tint = tone, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.str("title"), color = Dark, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
                            if (!n.bool("is_read")) { Spacer(Modifier.width(8.dp)); Pill("NEW", Green) }
                        }
                        Text(n.str("message"), color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(n.str("created_at").take(16), color = Slate, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (!n.isNull("amount")) Text(L("+") + money(symbol, n.dbl("amount")), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ settings */
/** Back inside Settings: devices and limits return to Security, every other page to the Settings list. */
fun settingsBack() { Ui.settingsPage = if (Ui.settingsPage == "devices" || Ui.settingsPage == "limits") "security" else null }

fun settingsPageTitle(k: String): String = when (k) {
    "preferences" -> "Preferences"
    "security" -> "Security"
    "notifications" -> "Notifications"
    "account" -> "Account"
    "devices" -> "Connected devices"
    "limits" -> "Transaction limits"
    else -> "Settings"
}

@Composable
fun SettingsScreen(nav: (String) -> Unit) {
    val page = Ui.settingsPage
    androidx.activity.compose.BackHandler(enabled = page != null) { settingsBack() }
    DisposableEffect(Unit) { onDispose { Ui.settingsPage = null } }
    when (page) {
        "preferences" -> SettingsPreferences()
        "security" -> SettingsSecurity()
        "devices" -> SettingsDevices()
        "limits" -> SettingsLimits()
        "notifications" -> SettingsPane { PushSettings() }
        "account" -> SettingsPane { BirthdaySettingsCard(nav); DeleteAccountSection() }
        "narrator" -> SettingsPane { NarratorSettings() }
        else -> SettingsHome(nav)
    }
}

@Composable
fun SettingsPane(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
private fun SettingsHome(nav: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 28.dp)) {
        ListRow(L("Connect external wallet"), MudaIcons.Link, { nav("ExternalWallet") })
        ListRow(L("Share the app"), MudaIcons.Share, { nav("ShareApp") })
        ListRow(L("Support center"), MudaIcons.SupportAgent, { nav("Support") })
        ListDivider()
        ListRow(L("Preferences"), MudaIcons.Settings, { Ui.settingsPage = "preferences" })
        ListRow(L("Security"), MudaIcons.Lock, { Ui.settingsPage = "security" })
        ListRow(L("Notifications"), MudaIcons.Notifications, { Ui.settingsPage = "notifications" })
        ListRow(L("Narrator"), MudaIcons.NotificationsActive, { Ui.settingsPage = "narrator" })
        ListRow(L("Account"), MudaIcons.Badge, { Ui.settingsPage = "account" })
        ListDivider()
        ListRow(L("About MudaPay"), MudaIcons.Info, { nav("About") })
    }
}

@Composable
private fun SettingsPreferences() {
    val scope = rememberCoroutineScope()
    SettingsPane {
        Remote(call = { Api.call("GET", "/settings") }) { d, _ ->
            var lang by remember { mutableStateOf(d.str("language", "en")) }
            Column(Modifier.fillMaxWidth().card().padding(16.dp)) {
                Dropdown("Language (Muda AI and notices)", lang, listOf("en" to "English", "fr" to "Français")) { v ->
                    lang = v
                    scope.launch {
                        val r = Api.call("POST", "/settings/language", JSONObject().put("language", v))
                        if (r.ok) Ui.notify("Saved", "Language updated.") else Ui.notify("Settings", r.message)
                    }
                }
            }
        }
        AppearanceSettings()
        AppLanguageSettings()
        LowDataSettings()
    }
}

@Composable
private fun SettingsSecurity() {
    var selfie by remember { mutableStateOf(false) }
    if (selfie) SelfieDialog(false) { selfie = false }
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val hasPassword = Session.user?.optBoolean("has_password", true) ?: true
    SettingsPane {
        SecurityOverview()   // security check, connected devices, transaction limits (KYC), recent security activity
        Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { FreezeCard() }
        ListRow(L("Recovery selfie"), MudaIcons.Person, { selfie = true })
        EmailVerificationSettings()
        AppLockSettings()
        TransactionPinSettings()
        SignInMethods()
        Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (hasPassword) "Change password" else "Set a password", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (!hasPassword) Text(L("You signed up with Google. A password lets you also log in with your phone number."), color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            if (hasPassword) InputField("Current password", current, { current = it }, password = true)
            InputField("New password (min. 10 characters)", newPw, { newPw = it }, password = true)
            PrimaryButton(if (hasPassword) "UPDATE PASSWORD" else "SET PASSWORD", {
                if (newPw.length < 10) Ui.notify("Password", "The new password must have at least 10 characters.")
                else {
                    busy = true
                    scope.launch {
                        val body = JSONObject().put("new_password", newPw)
                        if (hasPassword) body.put("current_password", current)
                        val r = Api.call("POST", "/settings/password", body)
                        busy = false
                        if (r.ok) {
                            current = ""; newPw = ""
                            if (!hasPassword) Api.call("GET", "/me").let { me -> if (me.ok) Session.updateUser(me.data) }
                            Notify.passwordChanged(!hasPassword)
                            Ui.notify(if (hasPassword) "Password updated" else "Password set", "Your other devices were signed out.")
                        } else Ui.notify("Password", r.message)
                    }
                }
            }, loading = busy, enabled = !hasPassword || current.isNotEmpty())
        }
        ContentRow("Sign out of all devices", "Ends every session, including this one", MudaIcons.Security, {
            scope.launch { Api.call("POST", "/auth/logout", JSONObject().put("all", true)); Session.signOut() }
        }, tint = Danger)
    }
}

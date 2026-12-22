package io.mudapay.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Terms of Service and Privacy Policy, built into the app (no website needed, they work offline).
 * Reached from About; the Terms link to the location section of the Privacy Policy.
 * When the text changes, change it here and ship an app update.
 */

private class LegalSection(val number: String? = null, val title: String, val badge: String? = null, val body: String? = null, val bullets: List<String> = emptyList(), val id: String? = null, val link: Pair<String, String>? = null)

private val TERMS_UPDATED = "Last updated: December 2026"
private val PRIVACY_UPDATED = "Last updated: December 2026"

private val TERMS = listOf(
    LegalSection("01", "Accepting these terms", body = "These terms are an agreement between you and Userlab Ltd, which operates MudaPay. By using MudaPay you accept them and the Privacy Policy. If you do not, stop using MudaPay and delete your account."),
    LegalSection("02", "Who can use MudaPay", body = "You must be 18 or over, live in a supported country, give true information and keep only one account."),
    LegalSection("03", "Your account", body = "Keep your password, PIN, codes and recovery phrase secret. MudaPay staff never ask for them. Tell us at once if your phone is lost or someone else uses your account."),
    LegalSection("04", "What MudaPay offers", body = "Payments, deposits, withdrawals, agents, merchant tools, market information, a crypto wallet and Muda AI. Features depend on your country and can change. MudaPay is not a bank, broker, investment fund or crypto exchange, and balances earn no interest."),
    LegalSection("05", "Payments and fees", body = "The app shows fees and rates before you confirm. Completed transfers are final. Check the recipient and amount. Payment partners have their own delays and fees, and a payment can be held for review."),
    LegalSection("06", "Agents and bureaus", body = "The commission is shown before you confirm and paid from your balance. MudaPay keeps part of it. Only exchange cash after the request shows in the app."),
    LegalSection("07", "Crypto wallet", body = "The wallet is self-custody. Your 12 words and keys stay on your phone. If you lose them, nobody can recover your funds. Blockchain transactions cannot be undone and crypto can lose value."),
    LegalSection("08", "Muda AI", body = "Muda AI is for education and help. It can make mistakes and is not financial, legal or tax advice."),
    LegalSection("09", "Rewards and referrals", body = "Rewards can change or stop. Rewards obtained through bots, fake accounts, self-referrals or other abuse can be cancelled."),
    LegalSection("10", "What is not allowed", body = "Fraud, money laundering or any illegal use; using another person's account or documents; impersonation; harassment or spam; duplicate accounts; attacking or bypassing the security of the service."),
    LegalSection("11", "Suspension and closing", body = "We may limit or close an account or hold a payment to protect members, when these terms or the law are broken, or when an authority requires it. You can delete your account in Settings. Withdraw your balance first: it is lost on deletion."),
    LegalSection("12", "Liability", body = "MudaPay is provided as is and may be interrupted. As far as the law allows, Userlab Ltd is not liable for indirect losses or losses caused by shared credentials, wrong details, third parties or blockchain events. Your legal rights that cannot be limited remain."),
    LegalSection("13", "Changes, support and complaints", body = "We may update these terms and will change the date. For help or complaints use the Support center, e-mail support@${Config.SITE.removePrefix("https://")} or visit ${Config.SITE}/terms.")
)

private val PRIVACY = listOf(
    LegalSection("01", "Who we are", body = "Userlab Ltd operates MudaPay and decides how your data is used. Contact: support@${Config.SITE.removePrefix("https://")}."),
    LegalSection("02", "What we collect", body = "Name, phone number, country, e-mail if added, profile photo, Google account details if you use Google sign-in (including date of birth only if you allow it), a hashed password and PIN, balance and transaction records, support messages and reports."),
    LegalSection("03", "ID verification", body = "Only if you choose to verify: photos of your ID, a selfie and the details you confirm. An admin reviews them."),
    LegalSection("04", "Permissions", body = "Camera for QR codes and ID; location to find nearby agents (agents on the map also have a saved position); microphone for Muda AI voice; biometrics for app lock; notifications for alerts; package installation for app updates."),
    LegalSection("05", "Crypto wallet", body = "Keys and recovery phrase never leave your phone. Our server receives your public address, signed transactions and their records. WalletConnect (Reown) receives technical data if you connect an external wallet."),
    LegalSection("06", "Muda AI", body = "Chats are saved in your account. Messages and a short account summary are sent to Anthropic, or to OpenRouter and its model provider. Staff may review chats. You can delete them."),
    LegalSection("07", "Sharing", body = "We do not sell personal data. We share what is needed with payment partners (Payfonte, Lumicash, Airtel Money, PayPal, NOWPayments), other members and agents in a transaction, Google Firebase, AI and e-mail providers, and authorities when required."),
    LegalSection("08", "Error reports", body = "Bug reports include the error, app and phone version and your member number. Passwords, PINs and contact details are masked. They are e-mailed to the developer."),
    LegalSection("09", "Retention and deletion", body = "Data is kept while your account is open. Deleting your account erases your profile, ID photos, history and AI chats. Some payment records (amounts and dates) are kept without your identity, and data needed for law or fraud cases is kept as long as required. Blockchain records cannot be erased."),
    LegalSection("10", "Your rights", body = "You can correct or delete your data, switch off permissions and notifications, or ask us for access. Delete your account in Settings or at ${Config.SITE}/delete-account."),
    LegalSection("11", "Security, age and changes", body = "Connections use HTTPS and sensitive data is protected, but no system is perfect. MudaPay is for people aged 18 or over. We update the date when this policy changes. Full policy: ${Config.SITE}/privacy.")
)

@Composable
private fun LegalPage(title: String, updated: String, icon: androidx.compose.ui.graphics.vector.ImageVector, sections: List<LegalSection>, nav: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageIntro(title, updated, icon)
        sections.forEach { s ->
            Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.number?.let { Text(it, color = GreenDark, fontWeight = FontWeight.Black, fontSize = 12.sp) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(L(s.title), color = Dark, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f, fill = false))
                    s.badge?.let { Spacer(Modifier.width(8.dp)); Text(it, color = GreenDark, fontWeight = FontWeight.Black, fontSize = 10.sp) }
                }
                s.body?.let { Text(L(it), color = Muted, fontSize = 13.sp, lineHeight = 20.sp) }
                s.bullets.forEach { b ->
                    Row(Modifier.fillMaxWidth()) {
                        Text("•", color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(L(b), color = Ink, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
                s.link?.let { (label, route) -> TextButton(onClick = { nav(route) }, contentPadding = PaddingValues(0.dp)) { Text(L(label), color = GreenDark, fontWeight = FontWeight.Bold, fontSize = 13.sp) } }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun TermsScreen(nav: (String) -> Unit) = LegalPage("Terms of Service", TERMS_UPDATED, MudaIcons.Description, TERMS, nav)

@Composable
fun PrivacyScreen(nav: (String) -> Unit) = LegalPage("Privacy Policy", PRIVACY_UPDATED, MudaIcons.PrivacyTip, PRIVACY, nav)

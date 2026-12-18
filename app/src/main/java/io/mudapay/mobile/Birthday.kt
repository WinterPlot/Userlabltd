package io.mudapay.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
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
 * Date of birth, typed by the member (day / month / year). Two places use it:
 *  - Settings > Account: a card showing the saved date with an Edit button (BirthdaySettingsCard)
 *  - the custom screen route "Birthday" (BirthdayScreen) where the date is typed and saved with POST /account/birthday.
 * The server (api/v1/lib_google.php) re-checks everything: valid date, not in the future, at least 18 years old.
 */
private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

/** The saved date as YYYY-MM-DD, or "" (JSON null from the server would otherwise read as the text "null"). */
fun savedBirthDate(): String = Session.user?.optString("birth_date", "").orEmpty().takeIf { DATE_RE.matches(it) } ?: ""

private fun prettyDate(iso: String): String = if (DATE_RE.matches(iso)) "${iso.substring(8, 10)}/${iso.substring(5, 7)}/${iso.substring(0, 4)}" else ""

/** Returns an error text, or null when day / month / year make a real date of someone who is 18 or older. */
private fun checkBirth(d: String, m: String, y: String): String? {
    val day = d.toIntOrNull(); val month = m.toIntOrNull(); val year = y.toIntOrNull()
    if (day == null || month == null || year == null || y.length != 4) return "Enter the day, the month and the 4-digit year."
    val cal = java.util.Calendar.getInstance().apply { isLenient = false; clear() }
    try { cal.set(year, month - 1, day); cal.timeInMillis } catch (_: Exception) { return "This date does not exist." }
    val now = java.util.Calendar.getInstance()
    if (year < 1900 || cal.after(now)) return "Enter a valid date of birth."
    val adult = (cal.clone() as java.util.Calendar).apply { add(java.util.Calendar.YEAR, 18) }
    if (adult.after(now)) return "You must be at least 18 years old to use MudaPay."
    return null
}

@Composable
fun BirthdaySettingsCard(nav: (String) -> Unit) {
    val saved = savedBirthDate()
    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(L("Date of birth"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(if (saved.isNotEmpty()) prettyDate(saved) else L("Not set yet"), color = if (saved.isNotEmpty()) GreenDark else Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        PrimaryButton(if (saved.isNotEmpty()) "CHANGE DATE OF BIRTH" else "ADD DATE OF BIRTH", { nav("Birthday") })
    }
}

@Composable
fun BirthdayScreen(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val saved = remember { savedBirthDate() }
    var day by remember { mutableStateOf(if (saved.isNotEmpty()) saved.substring(8, 10) else "") }
    var month by remember { mutableStateOf(if (saved.isNotEmpty()) saved.substring(5, 7) else "") }
    var year by remember { mutableStateOf(if (saved.isNotEmpty()) saved.substring(0, 4) else "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    SettingsPane {
        Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(L("Your date of birth"), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(L("Type it as on your ID document. You must be 18 or older."), color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                InputField(L("Day"), day, { day = it.filter(Char::isDigit).take(2); error = null }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                InputField(L("Month"), month, { month = it.filter(Char::isDigit).take(2); error = null }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                InputField(L("Year"), year, { year = it.filter(Char::isDigit).take(4); error = null }, Modifier.weight(1.4f), keyboard = KeyboardType.Number)
            }
            error?.let { Text(L(it), color = Danger, fontSize = 12.sp, lineHeight = 16.sp) }
            PrimaryButton("SAVE", {
                val problem = checkBirth(day, month, year)
                if (problem != null) { error = problem; return@PrimaryButton }
                busy = true
                scope.launch {
                    val iso = "%04d-%02d-%02d".format(year.toInt(), month.toInt(), day.toInt())
                    val r = Api.call("POST", "/account/birthday", JSONObject().put("birth_date", iso))
                    if (r.ok) {
                        Api.call("GET", "/me").let { me -> if (me.ok) Session.updateUser(me.data) }
                        busy = false
                        Ui.notify("Saved", "Your date of birth was saved.")
                        onDone()
                    } else { busy = false; error = r.message }
                }
            }, loading = busy)
        }
    }
}

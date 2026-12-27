package io.mudapay.mobile

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

private val ROW = 48.dp

/** A snapping wheel; the item in the middle band is the chosen one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(items: List<String>, start: Int, modifier: Modifier, onPick: (Int) -> Unit, onTouch: () -> Unit) {
    val state = rememberLazyListState(start)
    val scope = rememberCoroutineScope()
    val half = with(androidx.compose.ui.platform.LocalDensity.current) { ROW.toPx() / 2 }
    val middle by remember { derivedStateOf { state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > half) 1 else 0 } }
    val index = middle.coerceIn(0, items.lastIndex)
    LaunchedEffect(index) { onPick(index) }
    LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) onTouch() }
    LazyColumn(modifier.height(ROW * 5), state = state, contentPadding = PaddingValues(vertical = ROW * 2), flingBehavior = rememberSnapFlingBehavior(state)) {
        items(items.size) { i ->
            val on = i == index
            Box(Modifier.fillMaxWidth().height(ROW).clickable { onTouch(); scope.launch { state.animateScrollToItem(i) } }, contentAlignment = Alignment.Center) {
                Text(items[i], fontSize = if (on) 22.sp else 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) Ink else Muted, maxLines = 1)
            }
        }
    }
}

@Composable
fun BirthDateStep(busy: Boolean, onContinue: (String) -> Unit) {
    val today = remember { Calendar.getInstance() }
    val thisYear = today.get(Calendar.YEAR)
    val years = remember { (thisYear - 100..thisYear).map { it.toString() } }
    val months = remember(AppLanguage.current) { DateFormatSymbols(Locale(AppLanguage.current)).months.take(12).map { m -> m.replaceFirstChar { it.uppercase() } } }
    var day by remember { mutableIntStateOf(1) }
    var month by remember { mutableIntStateOf(0) }
    var year by remember { mutableIntStateOf(thisYear - 25) }
    var touched by remember { mutableStateOf(false) }   // never submit a date nobody chose
    val days = GregorianCalendar(year, month, 1).getActualMaximum(Calendar.DAY_OF_MONTH)
    val chosen = day.coerceAtMost(days)
    var age = thisYear - year
    if (today.get(Calendar.MONTH) < month || (today.get(Calendar.MONTH) == month && today.get(Calendar.DAY_OF_MONTH) < chosen)) age--
    val adult = age >= 18

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF047857), Color(0xFF06B6D4)))), contentAlignment = Alignment.Center) {
            Text("🎂", fontSize = 40.sp)
        }
        Text(L("When were you born?"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center)
        Text(L("We use your date of birth to confirm you are eligible and to protect your account. It is not shown on your profile."), color = Muted, textAlign = TextAlign.Center)

        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Soft).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(ROW).clip(RoundedCornerShape(16.dp)).background(Green.copy(alpha = 0.16f)))
            Row(Modifier.fillMaxWidth()) {
                Wheel((1..31).map { it.toString() }, 0, Modifier.weight(0.8f), { day = it + 1 }, { touched = true })
                Wheel(months, 0, Modifier.weight(1.5f), { month = it }, { touched = true })
                Wheel(years, years.size - 26, Modifier.weight(1f), { year = thisYear - 100 + it }, { touched = true })
            }
        }

        val bad = touched && !adult
        Column(
            Modifier.fillMaxWidth().animateContentSize().clip(RoundedCornerShape(20.dp))
                .background(if (bad) Danger.copy(alpha = 0.12f) else Green.copy(alpha = 0.10f)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!touched) Text(L("Scroll to select your day, month and year."), color = Muted, textAlign = TextAlign.Center)
            else {
                Text("$chosen ${months[month]} $year", fontWeight = FontWeight.Bold, color = Ink, fontSize = 18.sp)
                Text(
                    if (adult) "✓ " + L("Eligible") + " · $age " + L("years old")
                    else L("MudaPay accounts are available to people aged 18 and over. Please check the date you selected."),
                    color = if (adult) Green else Danger, textAlign = TextAlign.Center
                )
            }
        }

        Button(
            { onContinue(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, chosen)) },
            Modifier.fillMaxWidth().height(54.dp), enabled = !busy && touched && adult, shape = CircleShape
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text(L("Confirm date of birth"), fontSize = 16.sp)
        }
    }
}

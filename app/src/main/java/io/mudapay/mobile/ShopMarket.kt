package io.mudapay.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private fun jpeg(ctx: Context, uri: Uri): ByteArray? = try {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, size) }
    val o = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(size.outWidth, size.outHeight) / 1200) }
    val bmp = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o)!! }
    ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
} catch (_: Throwable) { null }

private fun open(ctx: Context, uri: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) } catch (_: Exception) {}
}

@Composable
private fun Field(value: String, label: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    InputField(L(label), value, onChange, Modifier.fillMaxWidth(), keyboard = keyboard)

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Shop, My orders and My shop. Buyers pay in the app; MudaPay holds the money until they confirm arrival. */
@Composable
fun ShopMarketScreen() {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var buying by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query, tick) {
        kotlinx.coroutines.delay(300)
        val r = Api.call("GET", "/shop", query = mapOf("q" to query))
        if (r.ok) data = r.data else note = r.message
    }
    fun send(path: String, body: JSONObject, done: () -> Unit = {}) {
        scope.launch {
            val r = Api.call("POST", path, body)
            note = if (r.ok) "" else r.message
            if (r.ok) { done(); tick++ }
        }
    }
    Column(Modifier.fillMaxSize()) {
        PillTabs(listOf(L("Explore"), L("Orders"), L("My shop")), tab) { tab = it; note = "" }
        if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 16.dp), color = Danger)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val d = data
            if (d == null) {
                if (note.isEmpty()) CircularProgressIndicator(color = Green)
                else PrimaryButton(L("Try again"), { note = ""; tick++ })
            }
            else if (tab == 0) {
                Field(query, "Search products or shops") { query = it }
                val list = d.list("products")
                if (list.isEmpty()) EmptyState(L(if (query.isEmpty()) "No products yet" else "Nothing found"), MudaIcons.QrCode2,
                    L(if (query.isEmpty()) "Open your shop and add the first one." else "Try another product or shop name."))
                list.forEach { p -> ProductCard(p, L("Order")) { buying = p } }
            } else if (tab == 1) {
                if (d.list("orders").isEmpty()) EmptyState(L("No orders yet"), MudaIcons.QrCode2, L("Your purchases and customer orders appear here."))
                d.list("orders").forEach { o -> OrderCard(o) { status, courier, pin -> send("/shop/order/${o.optInt("id")}", JSONObject().put("status", status).put("courier", courier).put("pin", pin)) } }
            } else MyShop(d, { path, body -> send(path, body) }, { note = it; tick++ })
        }
    }
    buying?.let { p -> OrderDialog(p, note, { buying = null; note = "" }) { body -> send("/shop/order", body) { buying = null; tab = 1 } } }
}

@Composable
private fun ProductCard(p: JSONObject, action: String, onAction: () -> Unit) {
    val ctx = LocalContext.current
    val s = p.optJSONObject("shop") ?: JSONObject()
    Panel {
        CoverImage(p.optString("photo"), Modifier.fillMaxWidth().height(180.dp))
        Text(p.optString("name"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(p.optString("price"), color = Green, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemberAvatar(s.optString("name"), size = 36.dp, url = s.optString("photo").takeIf { it.startsWith("http") })
            Column { Text(s.optString("name"), fontWeight = FontWeight.SemiBold); Text(s.optString("address"), color = Muted, fontSize = 12.sp) }
        }
        Row {
            TextButton({ open(ctx, "tel:" + s.optString("phone")) }) { Text(L("Call")) }
            if (s.optString("email").isNotEmpty()) TextButton({ open(ctx, "mailto:" + s.optString("email")) }) { Text(L("Email")) }
            if (!s.isNull("lat")) TextButton({ open(ctx, "geo:0,0?q=${s.optString("lat")},${s.optString("lng")}") }) { Text(L("Map")) }
        }
        if (action != L("Order") || !p.optBoolean("mine")) PrimaryButton(action, onAction, Modifier.fillMaxWidth())
    }
}

@Composable
private fun OrderDialog(p: JSONObject, error: String, onClose: () -> Unit, onOrder: (JSONObject) -> Unit) {
    var qty by remember { mutableStateOf("1") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf(Session.user?.str("phone") ?: "") }
    val ctx = LocalContext.current
    val ref = remember { java.util.UUID.randomUUID().toString() }   // same ref on retry = charged once
    var askPin by remember { mutableStateOf(false) }
    if (askPin) PinPromptDialog("Confirm payment", onDismiss = { askPin = false }) { pin ->
        askPin = false
        onOrder(JSONObject().put("product_id", p.optInt("id")).put("qty", qty.toIntOrNull() ?: 0).put("address", address).put("phone", phone).put("pay", true).put("ref", ref).put("pin", pin))
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(p.optString("name") + " · " + p.optString("price")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(qty, "Quantity", KeyboardType.Number) { qty = it.filter(Char::isDigit).take(2) }
                Field(address, "Delivery address") { address = it.take(200) }
                Field(phone, "Phone number for the courier", KeyboardType.Phone) { phone = it.take(20) }
                Text(L("You pay now. MudaPay holds the money until you confirm the package arrived."), color = Muted)
                if (error.isNotEmpty()) Text(error, color = Danger)
            }
        },
        confirmButton = { Button({ AppLock.requireForPayment(ctx.findActivity(), "Confirm payment", "Confirm it's you to pay this order") { askPin = true } }, enabled = address.length >= 4) { Text(L("Pay and order")) } },
        dismissButton = { TextButton(onClose) { Text(L("Cancel")) } })
}

@Composable
private fun OrderCard(o: JSONObject, change: (String, String, String) -> Unit) {
    val escrow = o.optString("escrow")
    val held = escrow == "held"
    var ask by remember { mutableStateOf("") }
    if (ask.isNotEmpty()) AlertDialog(onDismissRequest = { ask = "" },
        title = { Text(L(if (ask == "problem") "Report a problem?" else "Cancel this order?")) },
        text = { Text(L(if (ask == "problem") "The money stays held until MudaPay staff decide." else if (held) "The money goes back to the buyer." else "This cannot be undone.")) },
        confirmButton = { TextButton({ val to = ask; ask = ""; change(to, "", "") }) { Text(L("Yes"), color = Danger) } },
        dismissButton = { TextButton({ ask = "" }) { Text(L("No")) } })
    var confirmArrival by remember { mutableStateOf(false) }
    if (confirmArrival) PinPromptDialog("Release payment to seller", onDismiss = { confirmArrival = false }) { pin -> confirmArrival = false; change("delivered", "", pin) }
    val selling = o.optBoolean("selling")
    val status = o.optString("status")
    var courier by remember { mutableStateOf("") }
    Panel {
        Text("${o.optInt("qty")} × ${o.optString("item")} · ${o.optString("total")}", fontWeight = FontWeight.Bold)
        Text(L(if (selling) "Customer order" else "Your order") + " · " + L(when (status) { "new" -> "Waiting for the seller"; "confirmed" -> "Confirmed"; "on_the_way" -> "On the way"; "delivered" -> "Delivered"; "problem" -> "Problem reported"; else -> "Cancelled" }), color = Green)
        if (escrow.isNotEmpty()) Text(L(when (escrow) { "held" -> "Paid: MudaPay is holding the money"; "released" -> "Released to the seller"; else -> "Refunded to the buyer" }), fontWeight = FontWeight.SemiBold)
        Text(o.optString("address") + "\n" + o.optString("phone"), color = Muted)
        if (o.optString("courier").isNotEmpty()) Text(L("Courier") + ": " + o.optString("courier"))
        if (selling && status == "new") PrimaryButton(L("Confirm order"), { change("confirmed", "", "") }, Modifier.fillMaxWidth())
        if (selling && status == "confirmed") {
            Field(courier, "Courier name and phone") { courier = it.take(100) }
            PrimaryButton(L("Send with courier"), { change("on_the_way", courier, "") }, Modifier.fillMaxWidth(), enabled = courier.isNotBlank())
        }
        if (selling && status == "on_the_way" && escrow.isEmpty()) Button({ change("delivered", "", "") }) { Text(L("Mark delivered")) }
        if (!selling && held && (status == "confirmed" || status == "on_the_way")) {
            Text(L("Tap only when the package is in your hands and checked."), color = Muted, fontSize = 12.sp)
            PrimaryButton(L("I received it"), { confirmArrival = true }, Modifier.fillMaxWidth())
            TextButton({ ask = "problem" }) { Text(L("Report a problem"), color = Danger) }
        }
        val canCancel = if (selling) status == "new" || status == "confirmed" || status == "on_the_way" || (held && status == "problem")
            else status == "new" || (held && status == "confirmed")
        if (canCancel) TextButton({ ask = "cancelled" }) { Text(L(if (held) "Cancel and refund" else "Cancel order")) }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun MyShop(d: JSONObject, send: (String, JSONObject) -> Unit, done: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = d.optJSONObject("shop")
    var name by remember { mutableStateOf(s?.optString("name") ?: "") }
    var phone by remember { mutableStateOf(s?.optString("phone") ?: "") }
    var email by remember { mutableStateOf(s?.optString("email") ?: "") }
    var address by remember { mutableStateOf(s?.optString("address") ?: "") }
    var lat by remember { mutableStateOf(if (s == null || s.isNull("lat")) "" else s.optString("lat")) }
    var lng by remember { mutableStateOf(if (s == null || s.isNull("lng")) "" else s.optString("lng")) }
    var item by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var forProduct by remember { mutableStateOf(false) }
    val locate = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val here = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (here != null) { lat = here.latitude.toString(); lng = here.longitude.toString() } else done(L("Turn on location and try again."))
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) { jpeg(ctx, uri) }
            val extra = if (forProduct) "||name=$item||price=$price" else ""
            val r = bytes?.let { Api.upload(if (forProduct) "/shop/product" else "/shop/photo", Upload("file", "p.jpg$extra", "image/jpeg", it)) }
            if (r?.ok == true && forProduct) { item = ""; price = "" }
            done(if (r?.ok == true) "" else r?.message ?: L("Could not send. Try again."))
        }
    }
    fun choose(product: Boolean) { forProduct = product; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Panel {
        if (s != null) {
            MemberAvatar(name, size = 84.dp, url = s.optString("photo").takeIf { it.startsWith("http") })
            TextButton({ choose(false) }) { Text(L("Change shop picture")) }
        }
        Field(name, "Shop name") { name = it }
        Field(phone, "Shop phone number", KeyboardType.Phone) { phone = it }
        TextButton({ phone = d.optString("my_phone") }) { Text(L("Use my MudaPay number")) }
        Field(email, "Email (optional)") { email = it }
        Field(address, "Full address") { address = it }
        OutlinedButton({ locate.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) }) {
            Text(if (lat.isEmpty()) "📍 " + L("Add my map location") else "📍 $lat, $lng")
        }
        Text(L("Your shop details are public in the Market."), color = Muted, fontSize = 12.sp)
        Button({ send("/shop/save", JSONObject().put("name", name).put("phone", phone).put("email", email).put("address", address).put("lat", lat).put("lng", lng)) }, Modifier.fillMaxWidth()) { Text(L("Save shop")) }
    }
    if (s != null) Panel {
        Text(L("Add a product"), fontWeight = FontWeight.Bold)
        Field(item, "Product name") { item = it.take(80) }
        Field(price, "Price", KeyboardType.Number) { price = it.filter(Char::isDigit).take(9) }
        Button({ choose(true) }, enabled = item.length >= 2 && price.isNotEmpty()) { Text(L("Choose photo and publish")) }
    }
    d.list("products").filter { it.optBoolean("mine") }.forEach { p -> ProductCard(p, L("Remove")) { send("/shop/product/${p.optInt("id")}/remove", JSONObject()) } }
}

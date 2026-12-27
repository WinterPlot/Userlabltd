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
private fun Field(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(L(label)) })

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }

/** Shop, My orders and My shop. Payment is made on delivery. */
@Composable
fun MarketScreen() {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var buying by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query, tick) {
        kotlinx.coroutines.delay(300)
        val r = Api.call("GET", "/market", query = mapOf("q" to query))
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
            if (d == null) CircularProgressIndicator()
            else if (tab == 0) {
                Field(query, "Search products or shops") { query = it }
                val list = d.list("products")
                if (list.isEmpty()) Text(L("No products yet. Open your shop and be the first."))
                list.forEach { p -> ProductCard(p, L("Order")) { buying = p } }
            } else if (tab == 1) {
                if (d.list("orders").isEmpty()) Text(L("No orders yet."))
                d.list("orders").forEach { o -> OrderCard(o) { status, courier -> send("/market/order/${o.optInt("id")}", JSONObject().put("status", status).put("courier", courier)) } }
            } else MyShop(d, { path, body -> send(path, body) }, { note = it; tick++ })
        }
    }
    buying?.let { p -> OrderDialog(p, { buying = null }) { body -> send("/market/order", body) { buying = null; tab = 1 }; buying = null } }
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
        if (action != L("Order") || !p.optBoolean("mine")) Button(onAction, Modifier.fillMaxWidth()) { Text(action) }
    }
}

@Composable
private fun OrderDialog(p: JSONObject, onClose: () -> Unit, onOrder: (JSONObject) -> Unit) {
    var qty by remember { mutableStateOf("1") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf(Session.user?.str("phone") ?: "") }
    AlertDialog(onDismissRequest = onClose, title = { Text(p.optString("name") + " · " + p.optString("price")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(qty, "Quantity") { qty = it.filter(Char::isDigit).take(2) }
                Field(address, "Delivery address") { address = it.take(200) }
                Field(phone, "Phone number for the courier") { phone = it.take(20) }
                Text(L("You pay when the order is delivered."), color = Muted)
            }
        },
        confirmButton = { Button({ onOrder(JSONObject().put("product_id", p.optInt("id")).put("qty", qty.toIntOrNull() ?: 0).put("address", address).put("phone", phone)) }, enabled = address.length >= 4) { Text(L("Place order")) } },
        dismissButton = { TextButton(onClose) { Text(L("Cancel")) } })
}

@Composable
private fun OrderCard(o: JSONObject, change: (String, String) -> Unit) {
    val selling = o.optBoolean("selling")
    val status = o.optString("status")
    var courier by remember { mutableStateOf("") }
    Panel {
        Text("${o.optInt("qty")} × ${o.optString("item")} · ${o.optString("total")}", fontWeight = FontWeight.Bold)
        Text(L(if (selling) "Customer order" else "Your order") + " · " + L(status.replace('_', ' ')), color = Green)
        Text(o.optString("address") + "\n" + o.optString("phone"), color = Muted)
        if (o.optString("courier").isNotEmpty()) Text(L("Courier") + ": " + o.optString("courier"))
        if (selling && status == "new") Button({ change("confirmed", "") }) { Text(L("Confirm order")) }
        if (selling && status == "confirmed") {
            Field(courier, "Courier name and phone") { courier = it.take(100) }
            Button({ change("on_the_way", courier) }, enabled = courier.isNotBlank()) { Text(L("Send with courier")) }
        }
        if (selling && status == "on_the_way") Button({ change("delivered", "") }) { Text(L("Mark delivered")) }
        if (status == "new" || (selling && (status == "confirmed" || status == "on_the_way"))) TextButton({ change("cancelled", "") }) { Text(L("Cancel order")) }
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
            val r = bytes?.let { Api.upload(if (forProduct) "/market/product" else "/market/photo", Upload("file", "p.jpg$extra", "image/jpeg", it)) }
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
        Field(phone, "Shop phone number") { phone = it }
        TextButton({ phone = d.optString("my_phone") }) { Text(L("Use my MudaPay number")) }
        Field(email, "Email (optional)") { email = it }
        Field(address, "Full address") { address = it }
        OutlinedButton({ locate.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) }) {
            Text(if (lat.isEmpty()) "📍 " + L("Add my map location") else "📍 $lat, $lng")
        }
        Text(L("Your shop details are public in the Market."), color = Muted, fontSize = 12.sp)
        Button({ send("/market/shop", JSONObject().put("name", name).put("phone", phone).put("email", email).put("address", address).put("lat", lat).put("lng", lng)) }, Modifier.fillMaxWidth()) { Text(L("Save shop")) }
    }
    if (s != null) Panel {
        Text(L("Add a product"), fontWeight = FontWeight.Bold)
        Field(item, "Product name") { item = it.take(80) }
        Field(price, "Price") { price = it.filter(Char::isDigit).take(9) }
        Button({ choose(true) }, enabled = item.length >= 2 && price.isNotEmpty()) { Text(L("Choose photo and publish")) }
    }
    d.list("products").filter { it.optBoolean("mine") }.forEach { p -> ProductCard(p, L("Remove")) { send("/market/product/${p.optInt("id")}/remove", JSONObject()) } }
}

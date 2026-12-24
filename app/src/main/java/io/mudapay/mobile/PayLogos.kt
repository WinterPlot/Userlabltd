package io.mudapay.mobile

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp

/**
 * Logos of the mobile-money brands (Lumicash, Airtel, Orange, MTN MoMo, M-Pesa, Moov, Wave, Ecocash, AfriMoney, OPay, PalmPay, Telecel, AirtelTigo) loaded from the MudaPay server (SITE/assets/pay/NAME.png) and cached on the phone.
 * A logo is only drawn when the server offers that method to the member, because every screen builds its list from the server's answer.
 */
fun payLogoRes(name: String): String? {
    val n = name.lowercase()
    return when {
        n.contains("lumicash") -> payLogoUrl("lumicash")
        n.contains("airteltigo") -> payLogoUrl("airteltigo")      // before "airtel": it is a different brand
        n.contains("smartcash") -> payLogoUrl("smartcash")       // Airtel SmartCash (Ghana), before "airtel"
        n.contains("airtel") -> payLogoUrl("airtel")
        n.contains("orange") -> payLogoUrl("orange")
        n.contains("mtn") -> payLogoUrl("mtn")
        n.contains("m-pesa") || n.contains("mpesa") -> payLogoUrl("mpesa")
        n.contains("moov") -> payLogoUrl("moov")
        n.contains("wave") -> payLogoUrl("wave")
        n.contains("ecocash") -> payLogoUrl("ecocash")
        n.contains("afrimoney") -> payLogoUrl("afrimoney")
        n.contains("opay") -> payLogoUrl("opay")
        n.contains("palmpay") -> payLogoUrl("palmpay")
        n.contains("telecel") -> payLogoUrl("telecel")
        n.contains("multicaixa") -> payLogoUrl("multicaixa")
        n == "card" || n.contains("visa") -> payLogoUrl("card")        // Visa + Mastercard
        n.startsWith("usdt") -> payLogoUrl("usdt")
        n.contains("bank") || n == "eft" -> payLogoUrl("bank")           // Bank Transfer (Nigeria), EFT (South Africa)
        n.contains("tigo pesa") || n.contains("tigopesa") || n.contains("mixx") -> payLogoUrl("tigopesa")   // Mixx by Yas is the new name of Tigo Pesa
        n.contains("halopesa") -> payLogoUrl("halopesa")
        n.contains("zamtel") -> payLogoUrl("zamtel")
        n.contains("mola") -> payLogoUrl("emola")
        n.contains("paypay") -> payLogoUrl("paypay")
        n.contains("paypal") -> payLogoUrl("paypal")        // PayPal (UK / USA and every country where PayPal deposits are on)
        else -> null
    }
}

private fun payLogoUrl(file: String) = "${Config.SITE}/assets/pay/$file.png"

@Composable
fun PayLogoImage(url: String, size: Dp) {
    RemoteImage(url, Modifier.size(size).clip(RoundedCornerShape(size / 4)), ContentScale.Fit, essential = true)
}

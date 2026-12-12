package io.mudapay.mobile

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fingerprint approval for payments. The transaction PIN stays on the server and is still checked there for every payment.
 * After the member has used the right PIN once (the server accepted it), the member can let the phone keep that PIN locked in the
 * Android Keystore behind a strong biometric (fingerprint or secure face unlock). From then on a payment asks for the fingerprint,
 * the phone releases the PIN and sends it exactly as if it had been typed. The PIN stays the backup:
 *  - "Use PIN instead" in the prompt, or any biometric failure, falls back to typing it;
 *  - a new fingerprint added to the phone invalidates the key, so approval turns itself off until the member enables it again;
 *  - changing the PIN (or the server saying the saved PIN is wrong) clears the saved PIN.
 * Nothing about the PIN is ever sent anywhere new, and a PIN the server did not accept is never saved.
 */
object BioPin {
    private const val ALIAS = "mudapay_pin_bio_key"
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG
    private const val MAX_OFFERS = 2

    private var prefs: SharedPreferences? = null
    private var appCtx: Context? = null
    private var declined = 0
    private var lastFromBio: String? = null

    /** A PIN is saved behind the fingerprint on this phone. */
    var enrolled by mutableStateOf(false)
        private set
    /** The member switched it on in Settings: the next accepted PIN is saved straight away (after a fingerprint check). */
    var armed by mutableStateOf(false)
        private set
    /** A PIN the server just accepted, waiting for the member to say yes or no to fingerprint approval. */
    var offer by mutableStateOf<String?>(null)
        private set

    fun init(ctx: Context) {
        val c = ctx.applicationContext
        appCtx = c
        val p = c.getSharedPreferences("mudapay_bio_pin", Context.MODE_PRIVATE)
        prefs = p
        enrolled = p.contains("ct") && p.contains("iv")
        armed = p.getBoolean("armed", false)
        declined = p.getInt("declined", 0)
    }

    fun available(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun arm() { armed = true; declined = 0; prefs?.edit()?.putBoolean("armed", true)?.putInt("declined", 0)?.apply() }

    /** Turns fingerprint approval off and forgets the saved PIN (also called on sign-out). */
    fun disable() {
        armed = false; offer = null; lastFromBio = null
        clearStored()
        prefs?.edit()?.remove("armed")?.remove("declined")?.apply()
        declined = 0
    }

    fun decline() { offer = null; armed = false; declined++; prefs?.edit()?.putBoolean("armed", false)?.putInt("declined", declined)?.apply() }
    fun dismissOffer() { offer = null }

    /** Called after every API call: learns when the server accepted a PIN, or rejected the one the fingerprint released. */
    fun observe(method: String, path: String, body: JSONObject?, r: ApiResult) {
        if (method != "POST" || body == null) return
        val pin = body.optString("pin", "")
        if (pin.length !in 4..6 || !pin.all { it.isDigit() }) return
        val ctx = appCtx ?: return
        if (r.ok) {
            val pinChanged = path == "/account/pin" || path == "/account/pin/change"
            val was = enrolled
            if (pinChanged) clearStored()
            if (enrolled) return   // already using the fingerprint
            if (!available(ctx)) return
            if (pinChanged) { if (was || armed || declined < MAX_OFFERS) offer = pin }
            else if (armed || declined < MAX_OFFERS) offer = pin
        } else if (r.code == "wrong_pin" && enrolled && pin == lastFromBio) {
            clearStored()
            lastFromBio = null
            Ui.notify("Fingerprint approval", "Your PIN was changed, so fingerprint approval was turned off. Enter your PIN, then turn it on again in Settings.")
        }
    }

    private fun clearStored() {
        prefs?.edit()?.remove("ct")?.remove("iv")?.apply()
        enrolled = false
        try { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) } catch (_: Exception) {}
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 24) b.setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        else b.setUserAuthenticationValidityDurationSeconds(-1)
        gen.init(b.build())
        return gen.generateKey()
    }

    private fun newCipher() = Cipher.getInstance("AES/GCM/NoPadding")

    private val cancelCodes = setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON)

    private fun prompt(
        activity: FragmentActivity, cipher: Cipher, title: String, subtitle: String, negative: String,
        onOk: (Cipher) -> Unit, onError: (code: Int, message: String) -> Unit
    ) {
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                if (c == null) onError(-1, "") else onOk(c)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { onError(errorCode, errString.toString()) }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title).setSubtitle(subtitle)
            .setAllowedAuthenticators(AUTH).setNegativeButtonText(negative).build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), cb).authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    /** Saves [pin] behind the fingerprint. [done] gets (true, "") or (false, message); message is "" when the member cancelled. */
    fun enrol(activity: FragmentActivity, pin: String, done: (Boolean, String) -> Unit) {
        try {
            val cipher = newCipher().apply { init(Cipher.ENCRYPT_MODE, key()) }
            prompt(activity, cipher, L("Turn on fingerprint approval"), L("Touch the sensor to confirm"), L("Cancel"), { c ->
                try {
                    val ct = c.doFinal(pin.toByteArray(Charsets.UTF_8))
                    prefs?.edit()?.putString("ct", Base64.encodeToString(ct, Base64.NO_WRAP))?.putString("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
                        ?.putBoolean("armed", false)?.apply()
                    enrolled = true; armed = false; offer = null
                    done(true, "")
                } catch (e: Exception) { clearStored(); done(false, L("Fingerprint approval could not be turned on on this phone.")) }
            }, { code, msg -> done(false, if (code in cancelCodes) "" else msg) })
        } catch (e: Exception) {
            clearStored()
            done(false, L("Fingerprint approval could not be turned on on this phone."))
        }
    }

    /**
     * Asks for the fingerprint and hands the saved PIN to [onPin]. [onFallback] is called when the member should type the PIN instead:
     * with "" when they chose "Use PIN" or cancelled, or with a message to show (too many attempts, fingerprints changed, ...).
     */
    fun unlock(activity: FragmentActivity, title: String, onPin: (String) -> Unit, onFallback: (String) -> Unit) {
        val p = prefs
        val ct = p?.getString("ct", null); val iv = p?.getString("iv", null)
        if (ct == null || iv == null) { onFallback(""); return }
        try {
            val cipher = newCipher().apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))) }
            prompt(activity, cipher, title, L("Approve with your fingerprint"), L("Use PIN"), { c ->
                try {
                    val pin = String(c.doFinal(Base64.decode(ct, Base64.NO_WRAP)), Charsets.UTF_8)
                    lastFromBio = pin
                    onPin(pin)
                } catch (e: Exception) {
                    clearStored()
                    onFallback(L("Fingerprint approval was reset. Use your PIN."))
                }
            }, { code, msg -> onFallback(if (code in cancelCodes) "" else msg) })
        } catch (e: KeyPermanentlyInvalidatedException) {
            clearStored()
            onFallback(L("Your fingerprints changed, so fingerprint approval was turned off. Use your PIN, then turn it on again in Settings."))
        } catch (e: Exception) {
            clearStored()
            onFallback("")
        }
    }
}

/** Mounted once at the root: after the server accepted a PIN, offers to approve the next payments with the fingerprint. */
@Composable
fun BioPinOfferHost() {
    val pin = BioPin.offer ?: return
    val ctx = LocalContext.current
    val act = ctx.findActivity() ?: return
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { BioPin.dismissOffer() },
        containerColor = Panel,
        title = { Text(L("Approve payments with your fingerprint?"), fontWeight = FontWeight.Bold) },
        text = { Text(L("Next time, touch the fingerprint sensor instead of typing your PIN. Your PIN stays as backup."), color = Ink, fontSize = 13.sp) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                BioPin.enrol(act, pin) { ok, msg ->
                    busy = false
                    BioPin.dismissOffer()
                    if (ok) Ui.notify("Fingerprint approval", "Fingerprint approval is on. Your PIN stays as backup.")
                    else if (msg.isNotEmpty()) Ui.notify("Fingerprint approval", msg)
                }
            }) { Text(L("Turn on"), color = GreenDark, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { BioPin.decline() }) { Text(L("Not now"), color = Muted) } }
    )
}

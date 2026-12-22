package io.mudapay.mobile

object Config {
    /** The second launcher icon "MudaPay Debug" (real errors of the app and of the server). Set to false for the public release: the icon disappears on the next start. */
    const val DEBUG_TOOLS = false

    /** The address the app starts with. After a move, the server tells the app the new one (see follow). */
    const val FIRST_SITE = "https://openinvest.alwaysdata.net"

    @Volatile var SITE: String = FIRST_SITE
        private set
    val API_BASE: String get() = "$SITE/api/v1"

    /** Public page where a member can request account deletion without the app (also needed for the Play Store listing). */
    val DELETE_URL: String get() = "$SITE/delete-account.php"

    private var prefs: android.content.SharedPreferences? = null
    @Volatile private var checking = false

    fun init(ctx: android.content.Context) {
        prefs = ctx.getSharedPreferences("mudapay_site", android.content.Context.MODE_PRIVATE)
        SITE = prefs?.getString("site", null) ?: FIRST_SITE
    }

    /** [announced] comes from the current server over HTTPS. Switch only once the new address answers as MudaPay. */
    fun follow(announced: String?) {
        val next = announced?.trim()?.trimEnd('/') ?: return
        if (next == SITE || checking || !Regex("^https://[a-z0-9.-]+$").matches(next)) return
        checking = true
        Thread {
            try {
                val req = okhttp3.Request.Builder().url("$next/api/v1/ping?i=1").build()
                okhttp3.OkHttpClient().newCall(req).execute().use { r ->
                    if (r.header("X-MudaPay-Site")?.trimEnd('/') == next) {
                        SITE = next
                        prefs?.edit()?.putString("site", next)?.apply()
                    }
                }
            } catch (_: Exception) {
            } finally { checking = false }
        }.start()
    }

    /**
     * Sign in with Google (mobile app only). Paste the OAuth client ID of type "Web application" from Google Cloud Console
     * (the SAME value as MP_GOOGLE_WEB_CLIENT_ID in the server's db/google_config.php). It is a public identifier, not a secret.
     * Left as is, the Google buttons stay hidden and the app works with phone + password only. See README, "Google sign-in".
     */
    const val GOOGLE_WEB_CLIENT_ID = "935330728556-esavap4i0q33lof2ljegips1ntb9oj0h.apps.googleusercontent.com"

    /**
     * Certificate pinning. Put SHA-256 public-key pins here, e.g. "sha256/AAAA...=".
     * Rules: pin the key of the CA that issues your certificate (not the short-lived leaf, which rotates every
     * 60-90 days with Let's Encrypt) and ALWAYS add at least one backup pin. A wrong pin locks every user out
     * until they update the app. Empty list = pinning is OFF. See README for the openssl command.
     */
    val CERT_PINS: List<String> = emptyList()
}

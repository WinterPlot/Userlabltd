package io.mudapay.mobile

import android.app.Application

class MudaApp : Application() {
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.refresh()
    }

    override fun onCreate() {
        super.onCreate()
        Config.init(this)   // which server address to use
        ErrorReporter.init(this)   // first: a crash while the rest starts is still recorded and sent
        try {   // shows / hides the second launcher icon "MudaPay Debug" (Config.DEBUG_TOOLS)
            packageManager.setComponentEnabledSetting(
                android.content.ComponentName(this, "io.mudapay.mobile.DebugLauncher"),
                if (Config.DEBUG_TOOLS) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP)
        } catch (_: Throwable) { }
        AppLanguage.init(this)
        Narrator.init(this)
        AuthTheme.load(this)
        MudaTheme.load(this)
        Push.init(this)
        Session.init(this)
        Offline.init(this)
        AppLock.init(this)
        BioPin.init(this)
        Push.createChannels(this)
        // The process can be started by a reboot, a push or the background check: keep the checks scheduled.
        if (Session.signedIn) NotifyScheduler.schedule(this)
    }
}

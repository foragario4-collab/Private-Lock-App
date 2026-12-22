package at.agar.privatelock

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

/** Alles, was nötig ist, damit niemand die Sperre umgehen oder abschalten kann */
enum class Protection {
    ADMIN, GUARD, METHOD, SELF, SETTINGS, ALWAYS;

    fun ok(ctx: Context): Boolean = when (this) {
        ADMIN -> Admin.isActive(ctx)
        GUARD -> AppLockService.isEnabled(ctx)
        METHOD -> AppLock.canAuthenticate(ctx)
        SELF -> AppLock.protectSelf(ctx)
        SETTINGS -> AppLock.isSelected(ctx, settingsPkg(ctx))
        ALWAYS -> AppLock.whenMode(ctx) == AppLock.WHEN_ALWAYS
    }

    companion object {
        fun missing(ctx: Context): List<Protection> = values().filter { !it.ok(ctx) }

        /** Paket der Android-App „Einstellungen“ */
        fun settingsPkg(ctx: Context): String = try {
            Intent(Settings.ACTION_SETTINGS).resolveActivity(ctx.packageManager)?.packageName
        } catch (_: Exception) {
            null
        }?.takeIf { it != "android" } ?: "com.android.settings"

        fun settingsLabel(ctx: Context): String = try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(settingsPkg(ctx), 0)).toString()
        } catch (_: Exception) {
            L.of(ctx).settings
        }
    }
}

/** Verlässt man Private Lock, ist die App sofort wieder gesperrt – auch ohne Bedienungshilfe */
class App : Application(), Application.ActivityLifecycleCallbacks {
    private var started = 0

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(a: android.app.Activity) {
        started++
    }

    override fun onActivityStopped(a: android.app.Activity) {
        started--
        if (started <= 0) {
            started = 0
            if (!a.isChangingConfigurations) AppLock.selfUnlocked = false
        }
    }

    override fun onActivityCreated(a: android.app.Activity, b: Bundle?) {}
    override fun onActivityResumed(a: android.app.Activity) {}
    override fun onActivityPaused(a: android.app.Activity) {}
    override fun onActivitySaveInstanceState(a: android.app.Activity, b: Bundle) {}
    override fun onActivityDestroyed(a: android.app.Activity) {}
}

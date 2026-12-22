package at.agar.privatelock

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Einstellungen: Erkennung · Beim Sperren · Automatisch · Berechtigungen */
class SettingsActivity : Activity() {

    private lateinit var frame: FrameLayout
    private lateinit var permCard: LinearLayout
    private var autoDriveRow: Ui.SwitchRow? = null
    private lateinit var t: Strings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = L.of(this)
        Ui.edgeToEdge(this)
        val s = Ui.screen(this, t.settings, onBack = { finish() })
        frame = s.frame
        val root = s.root

        // Sprache
        val langCard = Ui.card(this)
        langCard.addView(Ui.navRow(this, t.languageTitle, null, currentLangName()) { chooseLanguage() })
        root.addView(langCard, Ui.lp(dp(18)))

        // Erkennung
        val detect = Ui.card(this)
        detect.addView(flagRow(Flag.SMART, t.smartTitle, t.smartSub).view)
        detect.addView(Ui.separator(this))
        detect.addView(flagRow(Flag.FALL, t.fallTitle, t.fallSub).view)
        Ui.addSection(root, t.secDetection, detect)
        Ui.addSection(root, t.delayTitle, Segmented(
            this, listOf(t.delayNow, t.delayShort, t.delayLong), Prefs.DELAYS.indexOf(Prefs.delay(this)).coerceAtLeast(0)
        ) { i -> Prefs.setDelay(this, Prefs.DELAYS[i]) }, t.delaySub)

        // Beim Sperren
        val onLock = Ui.card(this)
        onLock.addView(flagRow(Flag.VIBRATE, t.vibrateTitle, t.vibrateSub).view)
        onLock.addView(Ui.separator(this))
        onLock.addView(flagRow(Flag.ALARM, t.alarmTitle, t.alarmSub).view)
        onLock.addView(Ui.separator(this))
        onLock.addView(flagRow(Flag.NOTIFY, t.notifyTitle, t.notifySub).view)
        Ui.addSection(root, t.secOnLock, onLock)

        // Automatisch
        val auto = Ui.card(this)
        auto.addView(flagRow(Flag.BOOT, t.bootTitle, t.bootSub).view)
        auto.addView(Ui.separator(this))
        val drive = Ui.switchRow(
            this, t.driveTitle, t.driveSub,
            Prefs.on(this, Flag.AUTO_DRIVE)
        ) { on ->
            Prefs.set(this, Flag.AUTO_DRIVE, on)
            if (on) askBluetooth()
        }
        autoDriveRow = drive
        auto.addView(drive.view)
        auto.addView(Ui.separator(this))
        auto.addView(flagRow(
            Flag.SCREEN_OFF, t.screenOffTitle, t.screenOffSub
        ).view)
        Ui.addSection(root, t.secAuto, auto)

        // Berechtigungen (wird in onResume gefüllt)
        permCard = Ui.card(this)
        Ui.addSection(root, t.secPermissions, permCard)

        // Updates
        val upd = Ui.card(this)
        upd.addView(Ui.switchRow(this, t.updateAutoTitle, t.updateAutoSub, Prefs.on(this, Flag.UPDATE_AUTO)) { on ->
            Prefs.set(this, Flag.UPDATE_AUTO, on)
        }.view)
        upd.addView(Ui.separator(this))
        upd.addView(Ui.actionRow(this, t.updateCheck) { manualUpdateCheck() })
        Ui.addSection(root, t.secUpdates, upd)

        root.addView(Style.label(this, "Private Lock · ${t.version} ${appVersion()}", 13f, Style.SUB).apply {
            gravity = Gravity.CENTER
        }, Ui.lp(dp(28)))

        Ui.animateIn(root)
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.gateSelf(this)) return
        refreshPermissions()
    }

    private fun flagRow(f: Flag, title: String, sub: String): Ui.SwitchRow =
        Ui.switchRow(this, title, sub, Prefs.on(this, f)) { on -> Prefs.set(this, f, on) }

    // ---------------------------------------------------------------- Berechtigungen

    private fun refreshPermissions() {
        permCard.removeAllViews()
        val admin = Admin.isActive(this)
        permCard.addView(Ui.navRow(
            this, t.adminTitle, t.adminSub,
            if (admin) t.granted else t.allow, if (admin) Style.SUB else Style.BLUE,
            onClick = if (admin) null else ({ requestAdmin() })
        ))
        permCard.addView(Ui.separator(this))

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        permCard.addView(Ui.navRow(
            this, t.batteryTitle, t.batterySub,
            if (ignoring) t.batteryDone else t.change, if (ignoring) Style.SUB else Style.BLUE
        ) { openBatterySettings() })

        if (Build.VERSION.SDK_INT >= 33) {
            val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            permCard.addView(Ui.separator(this))
            permCard.addView(Ui.navRow(
                this, t.notificationsTitle, t.notificationsSub,
                if (granted) t.allowed else t.allow, if (granted) Style.SUB else Style.BLUE,
                onClick = if (granted) null else ({ openNotificationSettings() })
            ))
        }

        if (admin) {
            permCard.addView(Ui.separator(this))
            permCard.addView(Ui.actionRow(this, t.uninstallTitle, t.uninstallSub, Style.RED) {
                Prefs.setActive(this, false)
                LockService.stop(this)
                Admin.remove(this)
                Ui.showBanner(frame, t.adminRemoved, 3500L)
                frame.postDelayed({ refreshPermissions() }, 500L)
            })
        }
    }

    private fun manualUpdateCheck() {
        Updater.checkNow(this) { rel, failed ->
            if (isFinishing) return@checkNow
            when {
                rel != null -> {
                    Dialogs.alert(this, t.secUpdates, String.format(t.updateAvailable, rel.version), listOf(
                        Dialogs.Btn(t.updateInstall, strong = true) { Updater.install(this, frame, rel) },
                        Dialogs.Btn(t.cancel)
                    ))
                }
                failed -> Ui.showBanner(frame, t.updateFailed, 3500L)
                else -> Ui.showBanner(frame, t.updateNone)
            }
        }
    }

    private fun requestAdmin() {
        try {
            startActivity(Admin.requestIntent(this))
        } catch (_: Exception) {
            Ui.showBanner(frame, t.adminOpenFail)
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            openAppDetails()
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (_: Exception) {
            openAppDetails()
        }
    }

    private fun openAppDetails() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------------- Sprache

    private fun currentLangName(): String {
        val chosen = Prefs.lang(this)
        if (chosen == Prefs.LANG_AUTO) return t.secAuto
        return L.LANGS.firstOrNull { it.first == chosen }?.second ?: t.languageAuto
    }

    private fun chooseLanguage() {
        val codes = listOf(Prefs.LANG_AUTO) + L.LANGS.map { it.first }
        val names = listOf(t.languageAuto) + L.LANGS.map { it.second }
        val current = codes.indexOf(Prefs.lang(this)).coerceAtLeast(0)
        Dialogs.choose(this, t.languageTitle, names, current, t.cancel) { which ->
            if (codes[which] != Prefs.lang(this)) {
                Prefs.setLang(this, codes[which])
                recreate()
            }
        }
    }

    // ---------------------------------------------------------------- Bluetooth für den Fahrmodus

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQ_BT)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BT) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (!ok) {
                Prefs.set(this, Flag.AUTO_DRIVE, false)
                autoDriveRow?.sw?.setOn(false, animate = true)
                Ui.showBanner(frame, t.btDenied, 3500L)
            } else {
                Ui.showBanner(frame, t.btOk)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    companion object {
        private const val REQ_BT = 20
    }
}

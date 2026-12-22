package at.agar.privatelock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Einstellungen der App-Sperre */
class AppLockActivity : Activity() {

    private lateinit var t: Strings
    private lateinit var frame: FrameLayout
    private var screen: Ui.Screen? = null
    private var first = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = L.of(this)
        Ui.edgeToEdge(this)
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.gateSelf(this)) return
        build()
    }

    private fun build() {
        val scrolled = screen?.scroll?.scrollY ?: 0
        val s = Ui.screen(this, t.secAppLock, onBack = { finish() })
        screen = s
        frame = s.frame
        val root = s.root

        val acc = AppLockService.isEnabled(this)
        root.addView(protectionCard(), Ui.lp(dp(18)))

        // Apps
        val n = AppLock.selected(this).size
        val apps = Ui.card(this)
        apps.addView(Ui.navRow(this, t.chooseApps, String.format(t.appsCount, n.toString()), null) {
            startActivity(Intent(this, AppPickerActivity::class.java))
        })
        root.addView(apps, Ui.lp(dp(18)))
        root.addView(Style.button(this, t.lockAllNow, primary = true) {
            LockSetup.ensure(this, onReady = {
                AppLock.lockAll(this)
                AppLock.selfUnlocked = true // wir sind gerade hier drin
                Feedback.vibrate(this, 40)
                build()
                Ui.showBanner(frame, t.lockedAllMsg)
            })
        }, Ui.lp(dp(12)))

        // Status: alles, was für die Sperre nötig ist
        val diag = Ui.card(this)
        val running = acc && AppLockService.instance != null
        diag.addView(Ui.checkRow(this, t.diagService, running) { if (running) openAccessibility() else askAccessibility() })
        diag.addView(Ui.separator(this))
        diag.addView(Ui.checkRow(this, t.diagScreenLock, AppLock.systemAvailable(this), null))
        diag.addView(Ui.separator(this))
        diag.addView(Ui.checkRow(this, t.diagBiometric, AppLock.biometricReady(this), null))
        diag.addView(Ui.separator(this))
        diag.addView(Ui.actionRow(this, t.testButton) {
            LockSetup.ensure(this, onReady = { AppLock.showTest(this) })
        })
        Ui.addSection(root, t.diagTitle, diag)
        AppLock.lastError?.let { err -> root.addView(Ui.footnote(this, err, Style.RED)) }

        // Wann
        Ui.addSection(root, t.whenTitle, Segmented(
            this, listOf(t.whenAlways, t.whenTheft),
            AppLock.WHENS.indexOf(AppLock.whenMode(this)).coerceAtLeast(0)
        ) { i ->
            AppLock.setWhenMode(this, AppLock.WHENS[i])
            frame.postDelayed({ if (!isFinishing) build() }, 280L) // Anzeige oben mitziehen
        }, t.whenSub)
        Ui.addSection(root, t.relockTitle, Segmented(
            this, listOf(t.delayNow, t.relockMinute, t.relockScreen),
            AppLock.RELOCKS.indexOf(AppLock.relock(this)).coerceAtLeast(0)
        ) { i -> AppLock.setRelock(this, AppLock.RELOCKS[i]) }, t.relockSub)
        val theft = Ui.card(this)
        theft.addView(Ui.switchRow(this, t.theftAppsTitle, t.theftAppsSub, Prefs.on(this, Flag.APPLOCK_THEFT)) { on ->
            Prefs.set(this, Flag.APPLOCK_THEFT, on)
        }.view)
        Ui.addSection(root, null, theft)

        // Entsperren
        Ui.addSection(root, t.methodTitle, Segmented(
            this, listOf(t.methodSystem, t.methodPin),
            AppLock.METHODS.indexOf(AppLock.method(this)).coerceAtLeast(0)
        ) { i ->
            val m = AppLock.METHODS[i]
            AppLock.setMethod(this, m)
            if (m == AppLock.METHOD_PIN && !AppLock.hasPin(this)) {
                LockSetup.askPin(this, onSaved = {
                    build()
                    Ui.showBanner(frame, t.pinSaved)
                }, onCancel = {
                    // ohne PIN zurück auf Fingerabdruck/Code, damit man sich nicht aussperrt
                    AppLock.setMethod(this, AppLock.METHOD_SYSTEM)
                    build()
                })
            }
        }, if (!AppLock.systemAvailable(this)) t.noSecureLock else null)
        val method = Ui.card(this)
        method.addView(Ui.navRow(
            this, t.pinTitle, null, if (AppLock.hasPin(this)) t.pinIsSet else t.pinNotSet
        ) {
            LockSetup.askPin(this, onSaved = {
                build()
                Ui.showBanner(frame, t.pinSaved)
            })
        })
        method.addView(Ui.separator(this))
        lateinit var selfRow: Ui.SwitchRow
        selfRow = Ui.switchRow(this, t.selfTitle, t.selfSub, AppLock.protectSelf(this)) { on ->
            if (on) {
                LockSetup.ensure(this, onReady = {
                    AppLock.setProtectSelf(this, true)
                    AppLock.selfUnlocked = true
                    build()
                }, onCancel = { selfRow.sw.setOn(false, animate = true) })
            } else {
                AppLock.setProtectSelf(this, false)
                frame.postDelayed({ if (!isFinishing) build() }, 280L)
            }
        }
        method.addView(selfRow.view)
        root.addView(method, Ui.lp(dp(16)))

        // Berechtigung + Tipp
        if (acc) {
            val perm = Ui.card(this)
            perm.addView(Ui.navRow(this, t.accTitle, t.accSub, t.granted) { openAccessibility() })
            Ui.addSection(root, t.secPermissions, perm)
        }
        root.addView(Ui.footnote(this, t.settingsHint), Ui.lp(dp(if (acc) 0 else 12)))

        // Beim Neuaufbau an derselben Stelle bleiben
        if (scrolled > 0) s.scroll.post { s.scroll.scrollTo(0, scrolled) }

        if (first) {
            Ui.animateIn(root)
            first = false
        }
    }

    // ---------------------------------------------------------------- Schutz vollständig?

    /** Oben: ist alles dicht? Fehlt etwas, steht es darunter – Antippen führt direkt hin */
    private fun protectionCard(): LinearLayout {
        val missing = Protection.missing(this)
        val total = Protection.values().size
        val card = Ui.card(this)
        card.addView(Ui.navRow(
            this, if (missing.isEmpty()) t.protFull else t.protOpen, null, "${total - missing.size}/$total",
            tile = if (missing.isEmpty()) Style.tile(this, R.drawable.ic_check, Style.GREEN)
            else Style.tile(this, R.drawable.ic_alert, Style.ORANGE), onClick = null
        ))
        for (m in missing) {
            card.addView(Ui.separator(this, 58))
            val row = when (m) {
                Protection.ADMIN -> missingRow(t.adminTitle, t.adminSub) {
                    try {
                        startActivity(Admin.requestIntent(this))
                    } catch (_: Exception) {
                        Ui.showBanner(frame, t.adminOpenFail)
                    }
                }
                Protection.GUARD -> missingRow(t.accTitle, t.accSub) { askAccessibility() }
                Protection.METHOD -> missingRow(t.methodTitle, t.setupMsg) { withMethod {} }
                Protection.SELF -> missingRow(t.selfTitle, t.selfSub) {
                    withMethod { AppLock.setProtectSelf(this, true) }
                }
                Protection.SETTINGS -> missingRow(Protection.settingsLabel(this), t.settingsHint) {
                    withMethod { AppLock.setSelected(this, Protection.settingsPkg(this), true) }
                }
                Protection.ALWAYS -> missingRow("${t.whenTitle}: ${t.whenAlways}", t.whenSub) {
                    AppLock.setWhenMode(this, AppLock.WHEN_ALWAYS)
                    build()
                }
            }
            card.addView(row)
        }
        return card
    }

    private fun missingRow(title: String, sub: String, onClick: () -> Unit) =
        Ui.navRow(this, title, sub, null, onClick = onClick).apply {
            // gleich eingerückt wie die Überschrift mit Symbol
            addView(View(context), 0, LinearLayout.LayoutParams(dp(42), 1))
        }

    /** Erst eine Sperrmethode festlegen (falls noch keine da ist), dann einschalten */
    private fun withMethod(then: () -> Unit) {
        LockSetup.ensure(this, onReady = {
            then()
            AppLock.selfUnlocked = true // wir sind gerade hier drin
            build()
        })
    }

    // ---------------------------------------------------------------- Bedienungshilfe

    private fun askAccessibility() {
        Dialogs.alert(this, t.accTitle, t.accExplain, listOf(
            Dialogs.Btn(t.allow, strong = true) { openAccessibility() },
            Dialogs.Btn(t.cancel)
        ))
    }

    private fun openAccessibility() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
        }
    }
}

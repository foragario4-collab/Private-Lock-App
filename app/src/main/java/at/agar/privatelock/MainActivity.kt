package at.agar.privatelock

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Startseite: Schutz ein/aus, Empfindlichkeit mit Live-Anzeige, Modus, Test */
class MainActivity : Activity(), SensorEventListener {

    private lateinit var frame: FrameLayout
    private lateinit var power: PowerCard
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var warnBox: LinearLayout
    private lateinit var sensWord: TextView
    private lateinit var sensValue: TextView
    private lateinit var graph: SensorGraphView
    private lateinit var modeText: TextView
    private lateinit var appLockBox: LinearLayout
    private lateinit var updateBox: LinearLayout

    private var sm: SensorManager? = null
    private lateinit var t: Strings
    private var langAtCreate = ""
    private val handler = Handler(Looper.getMainLooper())
    private val testDetector = Detector { r -> onTestTrigger(r) }
    private var testUntil = 0L
    private var batchMax = 0f
    private var lastPush = 0L

    private var turnOffAsked = false

    // ---------------------------------------------------------------- Aufbau

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = L.of(this)
        langAtCreate = L.code(this)
        if (savedInstanceState == null) checkTurnOff(intent)
        LockService.createChannels(this)
        sm = getSystemService(SENSOR_SERVICE) as? SensorManager
        Ui.edgeToEdge(this)
        val s = Ui.screen(this, "Private Lock", action = Ui.iconButton(this, R.drawable.ic_settings, t.settings) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        frame = s.frame
        val root = s.root

        // Status unter dem Titel
        val statusLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(4), 0, dp(4), 0)
        }
        statusDot = View(this)
        statusLine.addView(statusDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(7) })
        statusText = Style.label(this, "", 15f, Style.SUB)
        statusLine.addView(statusText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(statusLine, Ui.lp(dp(4)))

        // Hinweis, falls die Sperr-Berechtigung fehlt
        warnBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(warnBox, Ui.lp(0))

        // Hinweis auf neue Version (erscheint nur, wenn es eine gibt)
        updateBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(updateBox, Ui.lp(0))

        // Schutz ein/aus
        power = PowerCard(this)
        power.onToggle = { toggle() }
        root.addView(power, Ui.lp(dp(16)))

        // Empfindlichkeit
        val sensCard = Ui.card(this)
        val sensHead = Ui.row(this).apply { setPaddingRelative(dp(16), dp(12), dp(16), 0) }
        sensWord = Style.label(this, "", 17f)
        sensHead.addView(sensWord, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        sensValue = Style.label(this, "", 17f, Style.SUB)
        sensHead.addView(sensValue)
        sensCard.addView(sensHead)
        sensCard.addView(Ui.slider(this, 9, Prefs.sens(this) - 1) { p, fromUser ->
            if (fromUser) Prefs.setSens(this, p + 1)
            updateSensLabel(p + 1)
            refreshThreshold()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        sensCard.addView(Ui.separator(this))
        graph = SensorGraphView(this)
        sensCard.addView(graph, Ui.lp(dp(14)).apply {
            marginStart = dp(16)
            marginEnd = dp(16)
            bottomMargin = dp(14)
        })
        Ui.addSection(root, t.sensitivity, sensCard, t.graphCaption)

        // Modus
        val modeIdx = Prefs.MODES.indexOf(Prefs.mode(this)).coerceAtLeast(0)
        root.addView(Segmented(this, listOf(t.modeNormal, t.modeDrive, t.modeBag), modeIdx) { i ->
            Prefs.setMode(this, Prefs.MODES[i])
            updateModeText()
            refreshThreshold()
        }, Ui.lp(dp(28)))
        modeText = Ui.footnote(this, "").apply { minLines = 2 }
        root.addView(modeText, Ui.lp(0))

        // App-Sperre
        appLockBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(appLockBox, Ui.lp(dp(20)))

        // Test
        val testCard = Ui.card(this)
        testCard.addView(Ui.actionRow(this, t.testButton) { startTest() })
        Ui.addSection(root, null, testCard, t.testCaption)

        updateSensLabel(Prefs.sens(this))
        updateModeText()
        refreshThreshold()
        refreshStatus(false)
        Ui.animateIn(root)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        checkTurnOff(intent)
    }

    /** „Ausschalten“ aus Benachrichtigung oder Schnellmenü: immer erst entsperren lassen */
    private fun checkTurnOff(i: Intent?) {
        if (i?.action != ACTION_TURN_OFF) return
        i.action = null
        turnOffAsked = true
        AppLock.selfUnlocked = false
    }

    override fun onResume() {
        super.onResume()
        // Sprache in den Einstellungen geändert -> Bildschirm neu aufbauen
        if (L.code(this) != langAtCreate) {
            recreate()
            return
        }
        if (AppLock.gateSelf(this)) return
        if (turnOffAsked) {
            turnOffAsked = false
            if (Prefs.active(this)) toggle()
        }
        refreshAppLock()
        Updater.autoCheck(this) { rel -> showUpdate(rel) }
        sm?.let { m ->
            m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        testDetector.reset()
        refreshThreshold()
        refreshStatus(false)
        // Schutz soll laufen, läuft aber nicht (z. B. nach dem Beenden durch Android) -> neu starten
        if (Prefs.active(this) && !LockService.running) LockService.start(this)
    }

    override fun onPause() {
        super.onPause()
        sm?.unregisterListener(this)
    }

    // ---------------------------------------------------------------- Ein/Aus

    private fun toggle() {
        if (Prefs.active(this)) {
            Prefs.setActive(this, false)
            LockService.stop(this)
            Feedback.vibrate(this, 20)
            refreshStatus(true)
            return
        }
        if (!Admin.isActive(this)) {
            requestAdmin(REQ_ADMIN_ACTIVATE)
            return
        }
        activate()
    }

    private fun activate() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        }
        Prefs.setActive(this, true)
        LockService.start(this)
        Feedback.vibrate(this, 30)
        refreshStatus(true)
    }

    private fun requestAdmin(req: Int) {
        try {
            startActivityForResult(Admin.requestIntent(this), req)
        } catch (_: Exception) {
            Ui.showBanner(frame, t.adminOpenFail)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ADMIN_ACTIVATE || requestCode == REQ_ADMIN_ONLY) {
            if (Admin.isActive(this)) {
                if (requestCode == REQ_ADMIN_ACTIVATE) activate()
                else Ui.showBanner(frame, t.adminGranted)
            } else {
                Ui.showBanner(frame, t.adminDenied, 3800L)
            }
            refreshStatus(false)
        }
    }

    // ---------------------------------------------------------------- Anzeige

    private fun refreshStatus(animate: Boolean) {
        val active = Prefs.active(this)
        val admin = Admin.isActive(this)
        power.show(active, animate)

        val (color, text) = when {
            active && !admin -> Style.ORANGE to t.statusAdminMissing
            active && Prefs.drivingByCar(this) -> Style.GREEN to t.statusDriveCar
            active -> Style.GREEN to t.statusActive
            else -> Style.TER to t.statusOff
        }
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        statusText.text = text

        warnBox.removeAllViews()
        if (!admin) {
            val card = Ui.card(this)
            card.addView(Ui.navRow(
                this, t.statusAdminMissing, t.adminMissingSub,
                t.allow, Style.BLUE, Style.tile(this, R.drawable.ic_alert, Style.ORANGE)
            ) { requestAdmin(REQ_ADMIN_ONLY) })
            warnBox.addView(card, Ui.lp(dp(16)))
        }
    }

    /** Karte "Neue Version verfügbar" */
    private fun showUpdate(rel: Updater.Release) {
        if (isFinishing) return
        updateBox.removeAllViews()
        val card = Ui.card(this)
        card.addView(Ui.navRow(
            this, String.format(t.updateAvailable, rel.version), null, t.updateInstall, Style.BLUE,
            Style.tile(this, R.drawable.ic_download, Style.GREEN)
        ) { Updater.install(this, frame, rel) })
        updateBox.addView(card, Ui.lp(dp(16)))
    }

    /** Karte "App-Sperre": Anzahl geschützter Apps + "Jetzt alle sperren" */
    private fun refreshAppLock() {
        appLockBox.removeAllViews()
        val card = Ui.card(this)
        val n = AppLock.selected(this).size
        val open = Protection.missing(this).isNotEmpty()
        card.addView(Ui.navRow(
            this, t.secAppLock, String.format(t.appsCount, n.toString()) + if (open) " · " + t.protOpen else "",
            null, Style.SUB,
            Style.tile(this, R.drawable.ic_stat_lock, Style.BLUE)
        ) { startActivity(Intent(this, AppLockActivity::class.java)) })
        if (n > 0) {
            card.addView(Ui.separator(this))
            card.addView(Ui.actionRow(this, t.lockAllNow) {
                LockSetup.ensure(this, onReady = {
                    AppLock.lockAll(this)
                    AppLock.selfUnlocked = true
                    Feedback.vibrate(this, 40)
                    Ui.showBanner(frame, t.lockedAllMsg)
                })
            })
        }
        appLockBox.addView(card)
    }

    private fun updateSensLabel(sens: Int) {
        val word = when {
            sens <= 3 -> t.low
            sens <= 7 -> t.medium
            else -> t.high
        }
        sensWord.text = word
        sensValue.text = "$sens/10"
    }

    private fun updateModeText() {
        modeText.text = when (Prefs.mode(this)) {
            Prefs.MODE_DRIVE -> t.modeDriveText
            Prefs.MODE_BAG -> t.modeBagText
            else -> t.modeNormalText
        }
    }

    private fun refreshThreshold() {
        val t = Prefs.threshold(this)
        graph.threshold = t
        testDetector.threshold = t
        testDetector.smart = Prefs.on(this, Flag.SMART)
        testDetector.fall = Prefs.on(this, Flag.FALL)
    }

    // ---------------------------------------------------------------- Sensor (Live-Anzeige + Test)

    override fun onSensorChanged(event: SensorEvent) {
        val t = event.timestamp / 1_000_000L
        testDetector.onAccel(event.values[0], event.values[1], event.values[2], t)
        if (testDetector.lastMagnitude > batchMax) batchMax = testDetector.lastMagnitude
        if (t - lastPush >= 70L) {
            graph.push(batchMax)
            batchMax = 0f
            lastPush = t
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // ---------------------------------------------------------------- Test

    private fun startTest() {
        testUntil = SystemClock.elapsedRealtime() + TEST_MS
        LockService.pausedUntil = testUntil
        testDetector.reset()
        Ui.showBanner(frame, t.testRunning)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ Ui.showBanner(frame, t.testEnded) }, TEST_MS)
    }

    private fun onTestTrigger(r: Detector.Reason) {
        if (SystemClock.elapsedRealtime() > testUntil) return
        Feedback.vibrate(this, 200)
        val what = if (r == Detector.Reason.FALL) t.detectedFall else t.detectedGrab
        Ui.showBanner(frame, "$what ${t.testWouldLock}")
    }

    companion object {
        private const val ACTION_TURN_OFF = "at.agar.privatelock.TURN_OFF"

        fun turnOffIntent(ctx: android.content.Context): Intent = Intent(ctx, MainActivity::class.java)
            .setAction(ACTION_TURN_OFF)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        private const val REQ_ADMIN_ACTIVATE = 10
        private const val REQ_ADMIN_ONLY = 11
        private const val REQ_NOTIFY = 12
        private const val TEST_MS = 15_000L
    }
}

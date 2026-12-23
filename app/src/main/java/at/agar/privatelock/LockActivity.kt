package at.agar.privatelock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** Sperrbildschirm für eine geschützte App */
class LockActivity : Activity() {

    private lateinit var t: Strings
    private lateinit var frame: FrameLayout
    private var pkg = ""
    private var inSystemAuth = false
    private var cancel: CancellationSignal? = null
    private var done = false
    private var userLeft = false      // Home/Übersicht gedrückt
    private var autoPrompted = false  // Fingerabdruck-Abfrage schon automatisch gezeigt
    private var stopped = false
    private var triedFallback = false
    private var test = false
    private var confirming = false    // Code-Seite des Handys ist offen (eigene Activity)
    private var retry: View? = null   // "Entsperren / Abbrechen" ganz unten
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = L.of(this)
        // Inhalt nicht in der "Zuletzt verwendet"-Ansicht oder auf Screenshots zeigen
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        AppLock.authBegin()
        setup(intent)
    }

    /**
     * Weicher Hintergrund aus den Farben des App-Symbols. Bewusst nichts Durchsichtiges: Sonst läuft die
     * gesperrte App dahinter sichtbar weiter und ist in der Übersicht scharf zu sehen.
     */
    private fun backdrop(): View {
        val n = 48
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Style.GROUND)
        appIcon()?.mutate()?.apply {
            setBounds(-n / 4, -n / 4, n + n / 4, n + n / 4)
            draw(c)
        }
        c.drawColor((Style.GROUND and 0x00FFFFFF) or (VEIL shl 24))
        var px = IntArray(n * n)
        bmp.getPixels(px, 0, n, 0, 0, n, n)
        repeat(3) { px = blurRows(blurRows(px, n), n) }
        bmp.setPixels(px, 0, n, 0, 0, n, n)
        return ImageView(this).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.FIT_XY
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    /** Verwischt jede Zeile und dreht das Bild dabei; zweimal angewendet = waagrecht und senkrecht */
    private fun blurRows(src: IntArray, n: Int): IntArray {
        val out = IntArray(src.size)
        val w = 2 * BLUR + 1
        for (y in 0 until n) for (x in 0 until n) {
            var r = 0
            var g = 0
            var b = 0
            for (d in -BLUR..BLUR) {
                val v = src[y * n + (x + d).coerceIn(0, n - 1)]
                r += v shr 16 and 255
                g += v shr 8 and 255
                b += v and 255
            }
            out[x * n + y] = (255 shl 24) or (r / w shl 16) or (g / w shl 8) or (b / w)
        }
        return out
    }

    override fun onResume() {
        super.onResume()
        frontFor = pkg
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        AppLock.authBegin()
        // Gleiche App, Sperrbildschirm ist schon sichtbar -> nichts neu starten (Abfrage läuft weiter)
        val newPkg = intent?.getStringExtra(EXTRA_PKG) ?: packageName
        if (newPkg == pkg && !done && !stopped) return
        cancel?.cancel()
        inSystemAuth = false
        done = false
        setup(intent)
        if (hasWindowFocus()) autoPrompt()
    }

    private fun setup(i: Intent?) {
        pkg = i?.getStringExtra(EXTRA_PKG) ?: packageName
        test = i?.getBooleanExtra(EXTRA_TEST, false) ?: false
        userLeft = false
        autoPrompted = false
        triedFallback = false
        if (!AppLock.canAuthenticate(this)) {
            // Keine Möglichkeit zu entsperren (keine Displaysperre, keine PIN) -> nicht aussperren
            success()
            return
        }
        build()
    }

    /** Erst wenn der Sperrbildschirm wirklich vorne ist, die System-Abfrage starten (sonst bricht Android sie ab) */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) autoPrompt()
    }

    private fun autoPrompt() {
        if (done || inSystemAuth || autoPrompted || AppLock.usesPin(this)) return
        autoPrompted = true
        handler.postDelayed({ if (!done && !stopped) systemAuth() }, 80L)
    }

    /** "Entsperren / Abbrechen" nur zeigen, wenn gerade keine Abfrage des Handys offen ist */
    internal fun showRetry(show: Boolean) {
        val v = retry ?: return
        v.animate().cancel()
        if (show == (v.visibility == View.VISIBLE)) return
        if (show) {
            v.alpha = 0f
            v.visibility = View.VISIBLE
            v.animate().alpha(1f).setDuration(200).start()
        } else {
            v.visibility = View.INVISIBLE
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!confirming) userLeft = true
    }

    /**
     * Home oder Übersicht geöffnet: Sperrbildschirm sofort ganz entfernen, damit er dort nicht als
     * zweite App neben der geschützten App liegt. Die App bleibt gesperrt.
     */
    override fun onPause() {
        super.onPause()
        frontFor = null
        if (userLeft && !confirming && !done && !isFinishing) leave()
    }

    private fun leave() {
        done = true
        cancel?.cancel()
        AppLock.authFinish()
        close()
    }

    /** Schließen, ohne eine Karte in der Übersicht zu hinterlassen */
    private fun close() {
        finishAndRemoveTask()
        noAnimation()
    }

    override fun onStart() {
        super.onStart()
        stopped = false
    }

    /** Sperrbildschirm wurde von der App verdrängt -> schließen und gleich neu darüberlegen */
    private fun coveredByApp() {
        done = true
        cancel?.cancel()
        AppLock.authReset()
        close()
        AppLockService.instance?.recheckSoon()
    }

    private fun build() {
        Ui.edgeToEdge(this)
        val s = Ui.screen(this)
        frame = s.frame
        frame.addView(backdrop(), 0, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val root = s.root
        root.gravity = Gravity.CENTER_HORIZONTAL
        val pinMode = AppLock.usesPin(this)
        root.setPadding(dp(24), dp(24), dp(24), dp(12))
        retry = null

        // Nur die App selbst: Symbol und Name
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val icon = ImageView(this).apply {
            setImageDrawable(appIcon())
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconSize = if (pinMode) dp(64) else dp(88)
        root.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))
        root.addView(Style.label(this, appLabel(), if (pinMode) 24f else 28f, Style.TEXT, Style.Weight.DISPLAY).apply {
            gravity = Gravity.CENTER
        }, Ui.lp(dp(16)))

        if (pinMode) {
            buildPin(root)
            root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
            root.addView(Style.textButton(this, t.cancel) { goHome() }.apply { setTextColor(Style.TEXT) }, Ui.lp(dp(10)))
            return
        }

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 2f))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.INVISIBLE
        }
        val again = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(12), dp(24), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = t.unlock
            setOnClickListener { systemAuth() }
            Style.pressEffect(this)
        }
        val finger = AppLock.biometricReady(this) == true
        again.addView(Style.icon(this, if (finger) R.drawable.ic_fingerprint else R.drawable.ic_lock_big, Style.TEXT),
            LinearLayout.LayoutParams(dp(52), dp(52)))
        again.addView(Style.label(this, t.unlock, 17f, Style.TEXT, Style.Weight.MEDIUM), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        box.addView(again)
        box.addView(Style.textButton(this, t.cancel) { goHome() }.apply { setTextColor(Style.TEXT) })
        root.addView(box, Ui.lp(dp(16)))
        retry = box
        // Falls die Abfrage des Handys gar nicht erscheint, trotzdem einen Knopf anbieten
        handler.postDelayed({ if (!done && !inSystemAuth) showRetry(true) }, 1500L)
    }

    private fun buildPin(root: LinearLayout) {
        lateinit var pad: PinPad
        pad = PinPad(this, AppLock.pinLength(this)) { pin ->
            val wait = lockoutLeft()
            if (wait <= 0 && failed >= MAX_TRIES) failed = 0
            if (wait > 0) {
                pad.fail(t.tooManyTries)
            } else if (AppLock.checkPin(this, pin)) {
                failed = 0
                success()
            } else {
                failed++
                if (failed >= MAX_TRIES) lockoutUntil = SystemClock.elapsedRealtime() + LOCKOUT_MS
                Feedback.vibrate(this, 120)
                pad.fail(if (failed >= MAX_TRIES) t.tooManyTries else t.wrongPin)
            }
        }
        pad.title.text = t.enterPin
        pad.title.setTextColor(Style.TEXT)
        root.addView(pad, Ui.lp(dp(22)))
    }

    private fun lockoutLeft(): Long = lockoutUntil - SystemClock.elapsedRealtime()

    // ---------------------------------------------------------------- System: Fingerabdruck / Handy-Code

    private fun systemAuth() {
        if (done || inSystemAuth) return
        val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isDeviceSecure) {
            success()
            return
        }
        inSystemAuth = true
        showRetry(false)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val b = BiometricPrompt.Builder(this)
                    .setTitle(appLabel())
                if (Build.VERSION.SDK_INT >= 30) {
                    b.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    allowCredentialLegacy(b)
                }
                val c = CancellationSignal()
                cancel = c
                b.build().authenticate(c, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        inSystemAuth = false
                        success()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (done) return
                        inSystemAuth = false
                        showRetry(true)
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                            AppLock.lastError = "BiometricPrompt $errorCode: ${errString ?: ""}"
                        }
                        if (stopped && !userLeft) {
                            coveredByApp()
                        } else if (stopped) {
                            // Während der Abfrage Home gedrückt
                            leave()
                        } else if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                            // Abfrage ließ sich nicht starten -> normale Code-Abfrage des Handys
                            fallbackConfirm(km)
                        }
                    }
                })
            } else {
                legacyConfirm(km)
            }
        } catch (e: Exception) {
            inSystemAuth = false
            AppLock.lastError = "BiometricPrompt: " + e.javaClass.simpleName + " " + (e.message ?: "")
            fallbackConfirm(km)
        }
    }

    /** Notfall-Weg: die gewohnte Entsperr-Seite des Handys (PIN/Muster, je nach Handy auch Fingerabdruck) */
    private fun fallbackConfirm(km: KeyguardManager) {
        if (triedFallback || done) return
        triedFallback = true
        try {
            inSystemAuth = true
            showRetry(false)
            legacyConfirm(km)
        } catch (e: Exception) {
            inSystemAuth = false
            AppLock.lastError = "Confirm: " + e.javaClass.simpleName + " " + (e.message ?: "")
            showRetry(true)
            Ui.showBanner(frame, t.noSecureLock)
        }
    }

    @Suppress("DEPRECATION")
    private fun allowCredentialLegacy(b: BiometricPrompt.Builder) {
        b.setDeviceCredentialAllowed(true)
    }

    @Suppress("DEPRECATION")
    private fun legacyConfirm(km: KeyguardManager) {
        val i = km.createConfirmDeviceCredentialIntent(appLabel(), t.lockedApp)
        if (i == null) {
            inSystemAuth = false
            success()
        } else {
            confirming = true
            try {
                startActivityForResult(i, REQ_CONFIRM)
            } catch (e: Exception) {
                confirming = false
                throw e
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CONFIRM) {
            confirming = false
            inSystemAuth = false
            if (resultCode == RESULT_OK) success() else showRetry(true)
        }
    }

    // ---------------------------------------------------------------- Ende

    private fun success() {
        if (done) return
        done = true
        if (test) {
            AppLock.lastError = null
            android.widget.Toast.makeText(this, "✓ " + t.testOk, android.widget.Toast.LENGTH_LONG).show()
        } else {
            AppLock.markUnlocked(this, pkg)
        }
        AppLock.authFinish()
        close()
    }

    private fun goHome() {
        done = true
        cancel?.cancel()
        AppLock.authFinish()
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        close()
    }

    @Suppress("DEPRECATION")
    private fun noAnimation() {
        overridePendingTransition(0, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHome()
    }

    override fun onStop() {
        super.onStop()
        stopped = true
        if (inSystemAuth || isFinishing || done) return
        if (userLeft) {
            // Home gedrückt: Sperrbildschirm schließen (die App bleibt gesperrt)
            leave()
        } else {
            // Die App hat sich darübergeschoben (z. B. nach dem Ladebildschirm)
            coveredByApp()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        cancel?.cancel()
        if (!done) AppLock.authFinish()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- App-Infos

    private fun appLabel(): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    private fun appIcon(): Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        getDrawable(R.drawable.ic_lock_big)
    }

    companion object {
        /** App, über der der Sperrbildschirm gerade ganz vorne liegt */
        @Volatile
        var frontFor: String? = null

        /** Wie stark die Symbol-Farben abgeschwächt werden (0–255) und wie weit sie verlaufen */
        private const val VEIL = 165
        private const val BLUR = 9

        const val EXTRA_PKG = "pkg"
        const val EXTRA_TEST = "test"
        private const val REQ_CONFIRM = 31
        private const val MAX_TRIES = 5
        private const val LOCKOUT_MS = 30_000L

        // Fehlversuche gelten für alle Apps gemeinsam
        private var failed = 0
        private var lockoutUntil = 0L
    }
}

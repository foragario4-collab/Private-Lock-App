package at.agar.privatelock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Shots {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long = 1500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun save(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("../shots").mkdirs()
        File("../shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun prep(lang: String) {
        Prefs.setLang(ctx, lang)
        Prefs.set(ctx, Flag.UPDATE_AUTO, false)
    }
    private fun find(v: View, text: String): View? {
        if (v is TextView && v.text.toString() == text) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), text)?.let { return it }
        return null
    }
    private fun scrollOf(v: View): ScrollView? {
        if (v is ScrollView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) scrollOf(v.getChildAt(i))?.let { return it }
        return null
    }
    private fun <T : Activity> open(c: Class<T>, i: Intent? = null): T {
        val a = Robolectric.buildActivity(c, i).setup().get()
        idle()
        return a
    }
    private fun set(lang: String, tag: String) {
        prep(lang)
        save(open(SettingsActivity::class.java).window.decorView, "settings-$tag")
        save(open(AppLockActivity::class.java).window.decorView, "applock-$tag")
        val m = open(MainActivity::class.java)
        save(m.window.decorView, "main-$tag")
    }

    private fun lock(tag: String) {
        prep("de")
        shadowOf(ctx.packageManager).setApplicationIcon(ctx.packageName, object : android.graphics.drawable.Drawable() {
            override fun draw(c: Canvas) {
                val p = android.graphics.Paint(1).apply { shader = android.graphics.LinearGradient(0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(), 0xFF3D9BFF.toInt(), 0xFFFF5E8A.toInt(), android.graphics.Shader.TileMode.CLAMP) }
                c.drawOval(android.graphics.RectF(bounds), p)
            }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: android.graphics.ColorFilter?) {}
            override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            override fun getIntrinsicWidth() = 176
            override fun getIntrinsicHeight() = 176
        })
        shadowOf(ctx.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).setIsDeviceSecure(true)
        val i = Intent().putExtra(LockActivity.EXTRA_PKG, ctx.packageName)
        val c = Robolectric.buildActivity(LockActivity::class.java, i).setup()
        val a = c.get(); idle(50)
        save(a.window.decorView, "locka-$tag")
        a.showRetry(true); idle()
        save(a.window.decorView, "lockb-$tag")
        c.userLeaving(); c.pause()
        check(a.isFinishing) { "Sperrbildschirm bleibt offen" }
        AppLock.setPin(ctx, "1234"); AppLock.setMethod(ctx, AppLock.METHOD_PIN)
        save(open(LockActivity::class.java, i).window.decorView, "lockpin-$tag")
    }
    @Test @Config(qualifiers = "w411dp-h900dp-xhdpi") fun l() = lock("de")
    @Test @Config(qualifiers = "w411dp-h900dp-night-xhdpi") fun d() = lock("dark")
    @Test @Config(qualifiers = "w360dp-h600dp-xhdpi") fun k() = lock("klein")

    private fun prot(lang: String, tag: String) {
        prep(lang)
        save(open(AppLockActivity::class.java).window.decorView, "prot-$tag")
        save(open(MainActivity::class.java).window.decorView, "main-$tag")
    }
    @Test @Config(qualifiers = "w393dp-h1700dp-xhdpi") fun p1() = prot("de", "de")
    @Test @Config(qualifiers = "w393dp-h1700dp-xhdpi") fun p2() = prot("ar", "ar")

    /** Ausschalten aus der Benachrichtigung darf erst nach dem Entsperren wirken */
    @Test fun turnOffNeedsUnlock() {
        prep("de")
        AppLock.setPin(ctx, "1234"); AppLock.setMethod(ctx, AppLock.METHOD_PIN)
        Prefs.setActive(ctx, true)
        AppLock.selfUnlocked = true
        val c = Robolectric.buildActivity(MainActivity::class.java, MainActivity.turnOffIntent(ctx)).setup()
        check(Prefs.active(ctx)) { "Schutz ohne Entsperren aus" }
        val next = shadowOf(c.get()).nextStartedActivity
        check(next?.component?.className == LockActivity::class.java.name) { "kein Sperrbildschirm: $next" }
        AppLock.markUnlocked(ctx, ctx.packageName)
        c.pause().resume(); idle()
        check(!Prefs.active(ctx)) { "nach Entsperren nicht aus" }
        c.pause().stop()
        check(!AppLock.selfUnlocked) { "nach Verlassen noch offen" }
    }

    /** Fenster „Deinstallieren?“ von außen muss gesperrt werden, unser eigenes Update nicht */
    @Test fun uninstallNeedsUnlock() {
        prep("de")
        AppLock.setPin(ctx, "1234"); AppLock.setMethod(ctx, AppLock.METHOD_PIN)
        val s = Robolectric.setupService(AppLockService::class.java)
        val inst = "com.google.android.packageinstaller"
        fun ev(p: String) {
            val e = android.view.accessibility.AccessibilityEvent.obtain(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            e.packageName = p; e.className = "android.app.AlertDialog"
            s.onAccessibilityEvent(e)
        }
        fun started() = shadowOf(s).nextStartedActivity?.getStringExtra(LockActivity.EXTRA_PKG)
        ev("x.launcher"); check(started() == null)
        ev(inst); check(started() == inst) { "Deinstallieren nicht gesperrt" }
        AppLock.markUnlocked(ctx, inst)
        ev(inst); check(started() == null) { "nach Entsperren wieder gesperrt" }
        ev("x.launcher"); check(started() == null)
        ev(inst); check(started() == inst) { "zweites Mal nicht gesperrt" }
        ev("x.launcher")
        AppLock.ownUpdateUntil = android.os.SystemClock.elapsedRealtime() + 1000
        ev(inst); check(started() == null) { "eigenes Update gesperrt" }
        AppLock.ownUpdateUntil = 0
    }
}

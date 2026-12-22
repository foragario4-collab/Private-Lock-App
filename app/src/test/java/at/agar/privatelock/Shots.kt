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

    @Test @Config(qualifiers = "w393dp-h1500dp-xhdpi") fun tall() = set("de", "de")
    @Test @Config(qualifiers = "w393dp-h1500dp-night-xhdpi") fun tallDark() = set("de", "dark")
    @Test @Config(qualifiers = "w393dp-h1500dp-xhdpi") fun tallAr() = set("ar", "ar")
    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun tallVi() = set("ru", "ru")

    @Test @Config(qualifiers = "w393dp-h800dp-xhdpi") fun picker() {
        prep("de")
        val pm = shadowOf(ctx.packageManager)
        for (n in listOf("Banking", "Fotos", "Mail", "Signal", "Einstellungen")) {
            val c = android.content.ComponentName("x." + n.lowercase(), "x.Main")
            pm.addActivityIfNotPresent(c)
            pm.addIntentFilterForActivity(c, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        AppLock.setSelected(ctx, "x.mail", true)
        val a = open(AppPickerActivity::class.java)
        Thread.sleep(1500); idle()
        save(a.window.decorView, "picker")
        val v = android.widget.ImageView(a).apply { setImageDrawable(a.getDrawable(R.mipmap.ic_launcher)); layout(0, 0, 400, 400) }
        v.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 400, 400)
        save(v, "icon")
    }

    private fun small(tag: String) {
        prep("de")
        Prefs.setActive(ctx, true)
        val m = open(MainActivity::class.java)
        Ui.showBanner(m.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as android.widget.FrameLayout, L.of(ctx).testRunning)
        idle(400)
        scrollOf(m.window.decorView)!!.scrollTo(0, 60)
        idle(200)
        save(m.window.decorView, "active-$tag")
        val s = open(SettingsActivity::class.java)
        scrollOf(s.window.decorView)!!.scrollTo(0, 500)
        idle(400)
        save(s.window.decorView, "scrolled-$tag")
        var p: View = find(s.window.decorView, L.of(ctx).languageTitle)!!
        while (!p.isClickable) p = p.parent as View
        p.performClick(); idle()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "sheet-$tag")
        val l = open(AppLockActivity::class.java)
        LockSetup.ensure(l, {}); idle()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "alert-$tag")
        Dialogs.alert(l, L.of(ctx).secUpdates, "Version 3.1 ist verfügbar", listOf(Dialogs.Btn(L.of(ctx).updateInstall, true), Dialogs.Btn(L.of(ctx).cancel))); idle()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "alert2-$tag")
        LockSetup.askPin(l, {}); idle()
        save(ShadowDialog.getLatestDialog().window!!.decorView, "pin-$tag")
        AppLock.setPin(ctx, "1234"); AppLock.setMethod(ctx, AppLock.METHOD_PIN)
        save(open(LockActivity::class.java, Intent().putExtra(LockActivity.EXTRA_PKG, ctx.packageName)).window.decorView, "lock-$tag")
    }
    @Test @Config(qualifiers = "w393dp-h800dp-xhdpi") fun smallLight() = small("de")
    @Test @Config(qualifiers = "w393dp-h800dp-night-xhdpi") fun smallDark() = small("dark")
}

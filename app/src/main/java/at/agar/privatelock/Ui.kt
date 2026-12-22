package at.agar.privatelock

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

/** Bausteine für die Bildschirme: Titel, Karten, Zeilen, Meldungen */
object Ui {

    class Screen(val frame: FrameLayout, val root: LinearLayout, val scroll: ScrollView)

    class SwitchRow(val view: LinearLayout, val sw: IosSwitch)

    private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    fun edgeToEdge(a: Activity) {
        Style.load(a)
        edgeToEdge(a.window)
    }

    /** Inhalt bis unter Status- und Navigationsleiste, Symbole dort passend hell/dunkel */
    @Suppress("DEPRECATION")
    fun edgeToEdge(w: Window) {
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!Style.dark) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 27) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        w.decorView.systemUiVisibility = flags
    }

    /** Abstände der Systemleisten melden: links, oben, rechts, unten (unten inkl. Tastatur) */
    @Suppress("DEPRECATION")
    fun onInsets(v: View, apply: (Int, Int, Int, Int) -> Unit) {
        v.setOnApplyWindowInsetsListener { _, i ->
            apply(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
    }

    /**
     * Bildschirm mit scrollbarer Spalte. Mit [title]: großer Titel, der beim Scrollen klein in die
     * Leiste oben wandert. [onBack] zeigt links „‹ Zurück“, [action] ist ein Knopf rechts oben.
     */
    fun screen(a: Activity, title: String? = null, onBack: (() -> Unit)? = null, action: View? = null): Screen {
        val frame = FrameLayout(a)
        frame.setBackgroundColor(Style.GROUND)
        // Arabisch, Persisch, Urdu, Hebräisch: alles von rechts nach links
        frame.layoutDirection = if (L.isRtl(a)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), 0, a.dp(16), a.dp(36))
        }
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            isFillViewport = title == null
            addView(root, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        var bar: FrameLayout? = null
        if (title != null) {
            val big = Style.label(a, title, 34f, Style.TEXT, Style.Weight.DISPLAY).apply {
                setPaddingRelative(a.dp(4), a.dp(3), a.dp(4), 0)
                if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }
            root.addView(big)
            bar = bar(a, title, onBack, action, scroll, big)
            frame.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        }
        val barView = bar
        onInsets(frame) { l, top, r, bottom ->
            frame.setPadding(l, 0, r, 0)
            barView?.setPadding(0, top, 0, 0)
            scroll.setPadding(0, top + if (barView != null) a.dp(44) else 0, 0, bottom)
        }
        a.setContentView(frame)
        return Screen(frame, root, scroll)
    }

    private fun bar(a: Activity, title: String, onBack: (() -> Unit)?, action: View?, scroll: ScrollView, big: View): FrameLayout {
        val bar = FrameLayout(a)
        val bg = LayerDrawable(arrayOf(ColorDrawable(Style.SEP), ColorDrawable(Style.BAR))).apply {
            setLayerGravity(0, Gravity.BOTTOM)
            setLayerHeight(0, hairline(a))
            setLayerInset(1, 0, 0, 0, hairline(a))
            alpha = 0
        }
        bar.background = bg
        val small = Style.label(a, title, 17f, Style.TEXT, Style.Weight.SEMIBOLD).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        bar.addView(small, FrameLayout.LayoutParams(MATCH, a.dp(44)).apply {
            leftMargin = a.dp(104)
            rightMargin = a.dp(104)
        })
        if (onBack != null) {
            bar.addView(backButton(a, onBack), FrameLayout.LayoutParams(WRAP, a.dp(44), Gravity.START))
        }
        if (action != null) {
            bar.addView(action, FrameLayout.LayoutParams(a.dp(52), a.dp(44), Gravity.END))
        }
        var shown = false
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            bg.alpha = (y * 255 / a.dp(12)).coerceIn(0, 255)
            val now = y > big.bottom - a.dp(8)
            if (now != shown) {
                shown = now
                small.animate().alpha(if (now) 1f else 0f).setDuration(180).start()
            }
        }
        return bar
    }

    /** Abschnitte blenden beim Öffnen weich ein */
    fun animateIn(root: LinearLayout) {
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i)
            v.alpha = 0f
            v.translationY = root.context.dp(10).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(18L * i).setDuration(280)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
    }

    fun lp(top: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = top }

    private fun hairline(ctx: Context) = (ctx.resources.displayMetrics.density / 2f).toInt().coerceAtLeast(1)

    /** Weiße Karte; die Zeilen gehen bis an den Rand und werden an den runden Ecken sauber beschnitten */
    fun card(ctx: Context, radiusDp: Int = 12): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = Style.round(ctx, radiusDp, Style.CARD)
        clipToOutline = true
    }

    /** Kleine Überschrift über einer Karte */
    fun section(ctx: Context, s: String) =
        Style.label(ctx, s.uppercase(Locale(L.code(ctx))), 13f, Style.SUB).apply {
            setPaddingRelative(ctx.dp(20), 0, ctx.dp(20), 0)
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }

    /** Überschrift + Inhalt mit den richtigen Abständen */
    fun addSection(root: LinearLayout, title: String?, content: View, foot: String? = null) {
        val ctx = root.context
        if (title != null) root.addView(section(ctx, title), lp(ctx.dp(28)))
        root.addView(content, lp(ctx.dp(if (title != null) 7 else 28)))
        if (foot != null) root.addView(footnote(ctx, foot))
    }

    /** Erklärung unter einer Karte */
    fun footnote(ctx: Context, s: String, color: Int = Style.SUB) = Style.label(ctx, s, 13f, color).apply {
        setLineSpacing(0f, 1.14f)
        setPaddingRelative(ctx.dp(20), ctx.dp(7), ctx.dp(20), 0)
    }

    /** Feine Linie zwischen Zeilen, links eingerückt und rechts bis zum Rand */
    fun separator(ctx: Context, startDp: Int = 16) = View(ctx).apply {
        setBackgroundColor(Style.SEP)
        layoutParams = LinearLayout.LayoutParams(MATCH, hairline(ctx)).apply { marginStart = ctx.dp(startDp) }
    }

    private fun texts(ctx: Context, title: String, sub: String?, titleColor: Int): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(Style.label(ctx, title, 17f, titleColor))
            if (sub != null) addView(Style.label(ctx, sub, 14f, Style.SUB).apply {
                setLineSpacing(0f, 1.06f)
            }, lp(ctx.dp(3)))
        }

    fun row(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ctx.dp(44)
        setPaddingRelative(ctx.dp(16), ctx.dp(11), ctx.dp(16), ctx.dp(11))
    }

    /** Schalter rechts in eine Zeile setzen (sein Schatten-Rand zählt nicht zum Abstand) */
    fun addSwitch(row: LinearLayout, sw: IosSwitch) {
        val air = row.context.dp(IosSwitch.AIR)
        row.addView(sw, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            marginStart = row.context.dp(12) - air
            marginEnd = -air
            topMargin = -air
            bottomMargin = -air
        })
        row.clipChildren = false
        row.clipToPadding = false
    }

    /** Zeile mit Schalter rechts; Tippen auf die ganze Zeile schaltet auch */
    fun switchRow(ctx: Context, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): SwitchRow {
        val r = row(ctx)
        r.addView(texts(ctx, title, sub, Style.TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = IosSwitch(ctx)
        sw.contentDescription = title
        sw.setOn(checked)
        sw.onChange = { v ->
            sw.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onChange(v)
        }
        addSwitch(r, sw)
        r.isClickable = true
        r.setOnClickListener { if (sw.isEnabled) sw.setOn(!sw.isChecked, animate = true, fromUser = true) }
        return SwitchRow(r, sw)
    }

    /** Zeile mit Wert/Pfeil rechts, wahlweise mit Symbol-Kästchen links */
    fun navRow(ctx: Context, title: String, sub: String?, value: String?, valueColor: Int = Style.SUB,
               tile: View? = null, onClick: (() -> Unit)?): LinearLayout {
        val r = row(ctx)
        addTile(r, tile)
        r.addView(texts(ctx, title, sub, Style.TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (value != null) {
            r.addView(Style.label(ctx, value, 17f, valueColor).apply {
                maxWidth = ctx.dp(180)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = ctx.dp(12) })
        }
        if (onClick != null) {
            r.addView(chevron(ctx), LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(14)).apply { marginStart = ctx.dp(10) })
            clickable(r, onClick)
        }
        return r
    }

    /** Zeile mit Häkchen (erfüllt) oder Ausrufezeichen (fehlt); null = unbekannt */
    fun checkRow(ctx: Context, title: String, ok: Boolean?, onClick: (() -> Unit)?): LinearLayout {
        if (ok == null) return navRow(ctx, title, null, "?", onClick = onClick)
        val r = row(ctx)
        r.addView(texts(ctx, title, null, Style.TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(
            Style.icon(ctx, if (ok) R.drawable.ic_check_circle else R.drawable.ic_alert_circle, if (ok) Style.GREEN else Style.ORANGE),
            LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)).apply { marginStart = ctx.dp(12) })
        if (onClick != null) {
            r.addView(chevron(ctx), LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(14)).apply { marginStart = ctx.dp(10) })
            clickable(r, onClick)
        }
        return r
    }

    /** Zeile, die etwas auslöst: Text in Blau (oder Rot) */
    fun actionRow(ctx: Context, title: String, sub: String? = null, color: Int = Style.BLUE, onClick: () -> Unit): LinearLayout {
        val r = row(ctx)
        r.addView(texts(ctx, title, sub, color), LinearLayout.LayoutParams(0, WRAP, 1f))
        clickable(r, onClick)
        return r
    }

    private fun addTile(r: LinearLayout, tile: View?) {
        if (tile == null) return
        val ctx = r.context
        r.addView(tile, LinearLayout.LayoutParams(ctx.dp(30), ctx.dp(30)).apply { marginEnd = ctx.dp(12) })
    }

    private fun clickable(r: LinearLayout, onClick: () -> Unit) {
        r.isClickable = true
        r.isFocusable = true
        r.background = Style.pressable()
        r.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
    }

    private fun chevron(ctx: Context) = Style.icon(ctx, R.drawable.ic_chevron, Style.TER).apply {
        if (L.isRtl(ctx)) scaleX = -1f // Pfeil zeigt bei RTL nach links
    }

    /** Symbol-Knopf in der Leiste oben */
    fun iconButton(ctx: Context, icon: Int, desc: String, onClick: () -> Unit) = Style.icon(ctx, icon, Style.BLUE).apply {
        contentDescription = desc
        setPaddingRelative(ctx.dp(8), ctx.dp(9), ctx.dp(18), ctx.dp(9))
        isClickable = true
        isFocusable = true
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
        Style.pressEffect(this)
    }

    /** „‹ Zurück“ in Blau */
    private fun backButton(ctx: Context, onClick: () -> Unit): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(ctx.dp(9), 0, ctx.dp(16), 0)
        addView(Style.icon(ctx, R.drawable.ic_back, Style.BLUE).apply {
            if (L.isRtl(ctx)) scaleX = -1f // Pfeil zeigt bei RTL nach rechts
        }, LinearLayout.LayoutParams(ctx.dp(12), ctx.dp(21)))
        addView(Style.label(ctx, L.of(ctx).back, 17f, Style.BLUE).apply { maxLines = 1 },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = ctx.dp(5) })
        isClickable = true
        isFocusable = true
        contentDescription = L.of(ctx).back
        setOnClickListener { onClick() }
        Style.pressEffect(this)
    }

    /** Schieberegler: schmale Leiste, runder weißer Knopf */
    fun slider(ctx: Context, max: Int, progress: Int, onChange: (Int, Boolean) -> Unit): SeekBar = SeekBar(ctx).apply {
        val h = ctx.dp(4)
        val fill = ClipDrawable(Style.round(ctx, 2, Style.BLUE), Gravity.LEFT, ClipDrawable.HORIZONTAL)
        progressDrawable = LayerDrawable(arrayOf(Style.round(ctx, 2, Style.FILL), fill)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            for (i in 0..1) {
                setLayerHeight(i, h)
                setLayerGravity(i, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
            }
        }
        thumb = KnobDrawable(ctx)
        thumbOffset = ctx.dp(KnobDrawable.AIR)
        splitTrack = false
        background = null
        setPadding(ctx.dp(16), 0, ctx.dp(16), 0)
        minimumHeight = ctx.dp(44)
        // Bei RTL gespiegelt (Zeichnung und Berührung)
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        if (L.isRtl(ctx)) scaleX = -1f
        this.max = max
        this.progress = progress
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) sb?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onChange(p, fromUser)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private class KnobDrawable(ctx: Context) : Drawable() {
        private val paint = knobPaint(ctx)
        private val size = ctx.dp(28 + 2 * AIR)
        private val rad = ctx.dp(14).toFloat()
        override fun getIntrinsicWidth() = size
        override fun getIntrinsicHeight() = size
        override fun draw(c: Canvas) = c.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), rad, paint)
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        companion object {
            const val AIR = 6
        }
    }

    /** Kurze Meldung unten, gleitet herein und verschwindet nach ein paar Sekunden */
    @Suppress("DEPRECATION")
    fun showBanner(frame: FrameLayout, msg: String, durationMs: Long = 2800L) {
        val ctx = frame.context
        val bannerTag = "banner"
        frame.findViewWithTag<View>(bannerTag)?.let { frame.removeView(it) }
        val tv: TextView = Style.label(ctx, msg, 15f, Color.WHITE, Style.Weight.MEDIUM).apply {
            tag = bannerTag
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.1f)
            setPadding(ctx.dp(20), ctx.dp(13), ctx.dp(20), ctx.dp(13))
            background = Style.round(ctx, 22, if (Style.dark) 0xF23A3A3C.toInt() else 0xF51C1C1E.toInt())
        }
        val bottom = frame.rootWindowInsets?.systemWindowInsetBottom ?: 0
        frame.addView(tv, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(ctx.dp(24), ctx.dp(24), ctx.dp(24), bottom + ctx.dp(24))
        })
        tv.announceForAccessibility(msg)
        val off = ctx.dp(20).toFloat()
        tv.alpha = 0f
        tv.translationY = off
        tv.animate().alpha(1f).translationY(0f).setDuration(260)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
        tv.postDelayed({
            tv.animate().alpha(0f).translationY(off).setDuration(220)
                .withEndAction { frame.removeView(tv) }.start()
        }, durationMs)
    }
}

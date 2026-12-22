package at.agar.privatelock

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Farben, Schrift und Grundbausteine – gleicher Look wie Organizer und Bestell-Kalkulator:
 * ruhiger Hintergrund, weiße Karten, Schrift Inter, hell und dunkel passend zum Handy.
 */
object Style {

    private class Palette(
        val ground: Int, val card: Int, val card2: Int, val text: Int, val sub: Int, val ter: Int,
        val sep: Int, val blue: Int, val red: Int, val orange: Int, val green: Int,
        val fill: Int, val pressed: Int, val tint: Int, val bar: Int
    )

    private val LIGHT = Palette(
        ground = 0xFFF2F2F7.toInt(), card = 0xFFFFFFFF.toInt(), card2 = 0xFFFFFFFF.toInt(),
        text = 0xFF000000.toInt(), sub = 0xFF8A8A8E.toInt(), ter = 0xFFC5C5C7.toInt(), sep = 0x293C3C43,
        blue = 0xFF007AFF.toInt(), red = 0xFFFF3B30.toInt(), orange = 0xFFFF9500.toInt(), green = 0xFF34C759.toInt(),
        fill = 0x1F767680, pressed = 0x12767680, tint = 0x1A007AFF, bar = 0xFFF9F9F9.toInt()
    )

    private val DARK = Palette(
        ground = 0xFF000000.toInt(), card = 0xFF1C1C1E.toInt(), card2 = 0xFF2C2C2E.toInt(),
        text = 0xFFFFFFFF.toInt(), sub = 0xFF8D8D93.toInt(), ter = 0xFF48484A.toInt(), sep = 0x99545458.toInt(),
        blue = 0xFF0A84FF.toInt(), red = 0xFFFF453A.toInt(), orange = 0xFFFF9F0A.toInt(), green = 0xFF30D158.toInt(),
        fill = 0x3D767680, pressed = 0x24767680, tint = 0x2E0A84FF, bar = 0xFF121214.toInt()
    )

    private var p = LIGHT

    /** true = dunkles Design */
    var dark = false
        private set

    /** Hell oder dunkel – so wie das Handy eingestellt ist. Vor dem Aufbau eines Bildschirms aufrufen. */
    fun load(ctx: Context) {
        dark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        p = if (dark) DARK else LIGHT
    }

    val GROUND get() = p.ground
    val CARD get() = p.card
    /** Fläche, die über einer Karte liegt (Auswahl, Dialog) */
    val CARD2 get() = p.card2
    val TEXT get() = p.text
    val SUB get() = p.sub
    val TER get() = p.ter
    val SEP get() = p.sep
    val BLUE get() = p.blue
    val RED get() = p.red
    val ORANGE get() = p.orange
    val GREEN get() = p.green
    val FILL get() = p.fill
    val PRESSED get() = p.pressed
    val TINT get() = p.tint
    val BAR get() = p.bar

    // ---------------------------------------------------------------- Schrift

    enum class Weight(val file: String) {
        REGULAR("Inter-Regular"), MEDIUM("Inter-Medium"), SEMIBOLD("Inter-SemiBold"), DISPLAY("InterDisplay-Bold")
    }

    private val fonts = HashMap<Weight, Typeface>()

    /** Inter; Schriftzeichen, die Inter nicht hat (z. B. Arabisch), nimmt Android aus der System-Schrift */
    fun font(ctx: Context, w: Weight): Typeface = fonts.getOrPut(w) {
        try {
            Typeface.createFromAsset(ctx.applicationContext.assets, "fonts/${w.file}.ttf")
        } catch (_: RuntimeException) {
            if (w == Weight.REGULAR) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
        }
    }

    fun label(ctx: Context, s: String, sizeSp: Float, color: Int = TEXT, weight: Weight = Weight.REGULAR) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            typeface = font(ctx, weight)
            includeFontPadding = false
            // Bei Arabisch & Co. würde Laufweite die verbundenen Buchstaben auseinanderreißen
            // und Texte, die mit „PIN“ o. Ä. beginnen, stünden sonst auf der falschen Seite
            if (L.isRtl(ctx)) textDirection = View.TEXT_DIRECTION_RTL else letterSpacing = -0.011f
        }

    // ---------------------------------------------------------------- Flächen

    fun round(ctx: Context, radiusDp: Int, color: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = ctx.dp(radiusDp).toFloat()
        setColor(color)
    }

    /** Durchsichtig, beim Antippen leicht grau */
    fun pressable(): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(PRESSED))
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        setExitFadeDuration(220)
    }

    /** Knöpfe werden beim Antippen kurz blasser */
    @SuppressLint("ClickableViewAccessibility")
    fun pressEffect(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().alpha(0.55f).setDuration(60).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().alpha(1f).setDuration(220).start()
            }
            false
        }
    }

    fun icon(ctx: Context, res: Int, color: Int): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        scaleType = ImageView.ScaleType.FIT_CENTER
    }

    /** Farbiges Symbol-Kästchen links in einer Zeile */
    fun tile(ctx: Context, res: Int, color: Int): ImageView = icon(ctx, res, Color.WHITE).apply {
        background = round(ctx, 8, color)
        val pad = ctx.dp(5)
        setPadding(pad, pad, pad, pad)
    }

    /** Knopf: blau gefüllt (primary) oder hellblau hinterlegt */
    fun button(ctx: Context, label: String, primary: Boolean = false, onClick: () -> Unit) =
        label(ctx, label, 17f, if (primary) Color.WHITE else BLUE, Weight.SEMIBOLD).apply {
            gravity = Gravity.CENTER
            minimumHeight = ctx.dp(50)
            setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
            background = round(ctx, 12, if (primary) BLUE else TINT)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            pressEffect(this)
        }

    /** Reiner Text-Knopf in Blau */
    fun textButton(ctx: Context, label: String, weight: Weight = Weight.REGULAR, onClick: () -> Unit) =
        label(ctx, label, 17f, BLUE, weight).apply {
            gravity = Gravity.CENTER
            minimumHeight = ctx.dp(44)
            setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            pressEffect(this)
        }

    /** Suchfeld mit Lupe */
    fun search(ctx: Context, hintText: String) = EditText(ctx).apply {
        hint = hintText
        setHintTextColor(SUB)
        setTextColor(TEXT)
        textSize = 17f
        typeface = font(ctx, Weight.REGULAR)
        setSingleLine(true)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        background = round(ctx, 10, FILL)
        setPaddingRelative(ctx.dp(10), 0, ctx.dp(10), 0)
        val glass = ctx.getDrawable(R.drawable.ic_search)?.mutate()
        glass?.setTint(SUB)
        glass?.setBounds(0, 0, ctx.dp(18), ctx.dp(18))
        setCompoundDrawablesRelative(glass, null, null, null)
        compoundDrawablePadding = ctx.dp(8)
        // Platzhalter beim Tippen ausblenden, damit der Cursor nie durch ihn hindurchläuft
        setOnFocusChangeListener { _, has -> hint = if (has) null else hintText }
    }
}

/** Weißer Schalterknopf mit weichem Schatten (Schalter und Schieberegler) */
internal fun knobPaint(ctx: Context) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    setShadowLayer(ctx.dp(1) * 3f, 0f, ctx.dp(1) * 1.5f, 0x33000000)
}

/** Schalter wie in den anderen Apps: 51 × 31, grün wenn an. onChange nur bei Antippen durch den Nutzer. */
class IosSwitch(ctx: Context) : View(ctx) {
    var isChecked = false
        private set
    var onChange: ((Boolean) -> Unit)? = null

    private var pos = 0f
    private var anim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = knobPaint(ctx)
    private val r = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            if (isEnabled) setOn(!isChecked, animate = true, fromUser = true)
        }
    }

    fun setOn(checked: Boolean, animate: Boolean = false, fromUser: Boolean = false) {
        isChecked = checked
        val target = if (checked) 1f else 0f
        anim?.cancel()
        if (animate) {
            anim = ValueAnimator.ofFloat(pos, target).apply {
                duration = 250
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            pos = target
            invalidate()
        }
        if (fromUser) onChange?.invoke(checked)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.4f
    }

    /** Rundherum etwas Luft, damit der Schatten nicht abgeschnitten wird */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(51 + 2 * AIR), context.dp(31 + 2 * AIR))
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val air = AIR * d
        val h = height - 2 * air
        r.set(air, air, width - air, height - air)
        track.color = evaluator.evaluate(pos, Style.FILL, Style.GREEN) as Int
        c.drawRoundRect(r, h / 2, h / 2, track)
        val rad = h / 2 - 2 * d
        val from = air + h / 2
        val to = width - air - h / 2
        val dir = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f - pos else pos
        c.drawCircle(from + (to - from) * dir, height / 2f, rad, knob)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = android.widget.Switch::class.java.name
        info.isCheckable = true
        info.isChecked = isChecked
    }

    companion object {
        /** Luft rundherum in dp */
        const val AIR = 4
    }
}

/** Auswahl-Leiste: das helle Feld gleitet zur gewählten Option */
class Segmented(
    ctx: Context,
    labels: List<String>,
    initial: Int,
    private val onSelect: (Int) -> Unit
) : LinearLayout(ctx) {
    private var current = initial
    private var pos = initial.toFloat()
    private var anim: ValueAnimator? = null
    private val items = ArrayList<TextView>()
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Style.CARD2
        setShadowLayer(ctx.dp(1) * 2f, 0f, ctx.dp(1).toFloat(), 0x24000000)
    }
    private val r = RectF()

    init {
        orientation = HORIZONTAL
        val pad = ctx.dp(2)
        setPadding(pad, pad, pad, pad)
        background = Style.round(ctx, 9, Style.FILL)
        setWillNotDraw(false)
        labels.forEachIndexed { i, s ->
            val t = Style.label(ctx, s, 14f, Style.TEXT, Style.Weight.MEDIUM).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                // Lange Wörter (manche Sprachen) etwas kleiner statt abgeschnitten
                setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
                setPadding(ctx.dp(5), 0, ctx.dp(5), 0)
                isClickable = true
                setOnClickListener { select(i) }
            }
            items.add(t)
            addView(t, LayoutParams(0, ctx.dp(32), 1f))
        }
        mark()
    }

    private fun mark() {
        items.forEachIndexed { k, t ->
            t.typeface = Style.font(context, if (k == current) Style.Weight.SEMIBOLD else Style.Weight.MEDIUM)
            t.isSelected = k == current
        }
    }

    fun select(i: Int) {
        if (i == current) return
        current = i
        anim?.cancel()
        anim = ValueAnimator.ofFloat(pos, i.toFloat()).apply {
            duration = 250
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
        mark()
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onSelect(i)
    }

    override fun dispatchDraw(c: Canvas) {
        val n = items.size
        if (n > 0 && width > 0) {
            val seg = (width - paddingLeft - paddingRight).toFloat() / n
            val p = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) (n - 1) - pos else pos
            val left = paddingLeft + seg * p
            r.set(left, paddingTop.toFloat(), left + seg, (height - paddingBottom).toFloat())
            val rad = context.dp(7).toFloat()
            c.drawRoundRect(r, rad, rad, thumb)
        }
        super.dispatchDraw(c)
    }
}

package at.agar.privatelock

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Große Karte auf der Startseite: Schutz ein- und ausschalten. Grün = aktiv. */
class PowerCard(ctx: Context) : LinearLayout(ctx) {
    var isOn = false
        private set
    var onToggle: (() -> Unit)? = null

    private var level = 0f
    private var anim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val txt = L.of(ctx)
    private val disc = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private val lock: ImageView
    private val state: TextView
    private val hint: TextView

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Style.round(ctx, 16, Style.CARD)
        clipToOutline = true
        foreground = Style.pressable()
        setPadding(ctx.dp(16), ctx.dp(26), ctx.dp(16), ctx.dp(24))
        lock = Style.icon(ctx, R.drawable.ic_lock_open_big, Style.SUB).apply {
            background = disc
            val p = ctx.dp(26)
            setPadding(p, p, p, p)
        }
        addView(lock, LayoutParams(ctx.dp(96), ctx.dp(96)))
        state = Style.label(ctx, "", 24f, Style.TEXT, Style.Weight.DISPLAY).apply { gravity = Gravity.CENTER }
        addView(state, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(16) })
        hint = Style.label(ctx, "", 15f, Style.SUB).apply { gravity = Gravity.CENTER }
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(5) })
        isClickable = true
        isFocusable = true
        setOnClickListener { onToggle?.invoke() }
        paint()
    }

    fun show(on: Boolean, animate: Boolean) {
        isOn = on
        lock.setImageResource(if (on) R.drawable.ic_lock_big else R.drawable.ic_lock_open_big)
        state.text = if (on) txt.orbOn else txt.orbOff
        hint.text = if (on) txt.orbHintOn else txt.orbHintOff
        contentDescription = "${txt.orbDesc}. ${state.text}"
        val target = if (on) 1f else 0f
        anim?.cancel()
        if (animate) {
            anim = ValueAnimator.ofFloat(level, target).apply {
                duration = 260
                interpolator = DecelerateInterpolator()
                addUpdateListener { level = it.animatedValue as Float; paint() }
                start()
            }
        } else {
            level = target
            paint()
        }
    }

    private fun paint() {
        disc.setColor(evaluator.evaluate(level, Style.FILL, Style.GREEN) as Int)
        lock.imageTintList = ColorStateList.valueOf(evaluator.evaluate(level, Style.SUB, Color.WHITE) as Int)
    }
}

/** Live-Anzeige der Bewegung: Balken + gestrichelte Auslöse-Linie */
class SensorGraphView(ctx: Context) : View(ctx) {
    private val values = FloatArray(30)
    private var head = 0
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(1).toFloat() * 1.5f
        color = Style.SUB
        pathEffect = DashPathEffect(floatArrayOf(ctx.dp(5).toFloat(), ctx.dp(4).toFloat()), 0f)
    }
    private val r = RectF()

    var threshold = 12f
        set(v) {
            field = v
            invalidate()
        }

    fun push(v: Float) {
        values[head] = v
        head = (head + 1) % values.size
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(View.MeasureSpec.getSize(widthMeasureSpec), context.dp(56))
    }

    override fun onDraw(c: Canvas) {
        val n = values.size
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = context.dp(3).toFloat()
        val bw = (w - gap * (n - 1)) / n
        val rad = context.dp(2).toFloat()
        for (i in 0 until n) {
            val v = values[(head + i) % n]
            val bh = (v / Detector.SCALE_MAX).coerceIn(0.05f, 1f) * h
            bar.color = if (v >= threshold) Style.BLUE else Style.TER
            val x = i * (bw + gap)
            r.set(x, h - bh, x + bw, h)
            c.drawRoundRect(r, rad, rad, bar)
        }
        // Linie ganz im Bild halten, auch bei der höchsten Schwelle
        val half = line.strokeWidth / 2
        val ty = (h - (threshold / Detector.SCALE_MAX).coerceIn(0f, 1f) * h).coerceIn(half, h - half)
        c.drawLine(0f, ty, w, ty, line)
    }
}

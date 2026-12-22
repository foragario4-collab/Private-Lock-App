package at.agar.privatelock

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Abfragen und Auswahl-Listen im gleichen Stil wie der Rest der App */
object Dialogs {

    class Btn(val text: String, val strong: Boolean = false, val action: () -> Unit = {})

    private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
    private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT

    /** Leerer Dialog über den ganzen Bildschirm mit abgedunkeltem Hintergrund */
    private fun open(a: Activity, cancelable: Boolean): Pair<Dialog, FrameLayout> {
        val d = Dialog(a, R.style.Theme_Sheet)
        val back = FrameLayout(a).apply {
            setBackgroundColor(0x59000000)
            layoutDirection = if (L.isRtl(a)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            if (cancelable) setOnClickListener { d.cancel() }
        }
        d.setCancelable(cancelable)
        d.setContentView(back)
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            Ui.edgeToEdge(w)
        }
        return d to back
    }

    private fun popIn(v: View) {
        v.scaleX = 1.08f
        v.scaleY = 1.08f
        v.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator(1.8f)).start()
    }

    /** Abfrage in der Mitte; Knöpfe nebeneinander, bei Platzmangel untereinander */
    fun alert(a: Activity, title: String, msg: String, buttons: List<Btn>, cancelable: Boolean = true): Dialog {
        val (d, back) = open(a, cancelable)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = Style.round(a, 14, Style.CARD2)
            clipToOutline = true
            isClickable = true
        }
        val text = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(18), a.dp(20), a.dp(18), a.dp(18))
        }
        text.addView(Style.label(a, title, 17f, Style.TEXT, Style.Weight.SEMIBOLD).apply { gravity = Gravity.CENTER }, Ui.lp(0))
        text.addView(Style.label(a, msg, 14f, Style.TEXT).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.1f)
        }, Ui.lp(a.dp(6)))
        box.addView(ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            addView(text)
        }, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
        box.addView(Ui.separator(a, 0))

        val width = a.dp(290)
        val views = buttons.map { b ->
            Style.label(a, b.text, 17f, Style.BLUE, if (b.strong) Style.Weight.SEMIBOLD else Style.Weight.REGULAR).apply {
                gravity = Gravity.CENTER
                minimumHeight = a.dp(46)
                setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8))
                background = Style.pressable()
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    d.dismiss()
                    b.action()
                }
            }
        }
        val fits = views.size == 2 && views.all { it.paint.measureText(it.text.toString()) + a.dp(20) < width / 2 }
        if (fits) {
            val line = LinearLayout(a)
            line.addView(views[1], LinearLayout.LayoutParams(0, WRAP, 1f))
            line.addView(View(a).apply { setBackgroundColor(Style.SEP) },
                LinearLayout.LayoutParams((a.resources.displayMetrics.density / 2).toInt().coerceAtLeast(1), MATCH))
            line.addView(views[0], LinearLayout.LayoutParams(0, WRAP, 1f))
            box.addView(line, Ui.lp(0))
        } else {
            views.forEachIndexed { i, v ->
                if (i > 0) box.addView(Ui.separator(a, 0))
                box.addView(v, Ui.lp(0))
            }
        }
        back.addView(box, FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER).apply {
            topMargin = a.dp(48)
            bottomMargin = a.dp(48)
        })
        d.show()
        popIn(box)
        return d
    }

    /** Feld in der Mitte mit eigenem Inhalt und „Abbrechen“ darunter; schließt nur über die Knöpfe */
    fun panel(a: Activity, title: String, content: View, cancelText: String, onCancel: () -> Unit): Dialog {
        val (d, back) = open(a, false)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Style.round(a, 16, if (Style.dark) Style.CARD else Style.GROUND)
            clipToOutline = true
            setPadding(a.dp(16), a.dp(18), a.dp(16), a.dp(6))
        }
        box.addView(Style.label(a, title, 17f, Style.TEXT, Style.Weight.SEMIBOLD).apply { gravity = Gravity.CENTER }, Ui.lp(0))
        box.addView(content, Ui.lp(a.dp(14)))
        box.addView(Style.textButton(a, cancelText) {
            d.dismiss()
            onCancel()
        }, Ui.lp(a.dp(8)))
        // Auf kleinen Bildschirmen scrollbar
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            addView(box)
        }
        back.addView(scroll, FrameLayout.LayoutParams(a.dp(324), WRAP, Gravity.CENTER))
        Ui.onInsets(back) { _, top, _, bottom -> back.setPadding(0, top, 0, bottom) }
        d.show()
        popIn(box)
        return d
    }

    /** Auswahl-Liste, die von unten hereinfährt; blaues Häkchen beim aktuellen Eintrag */
    fun choose(a: Activity, title: String, items: List<String>, current: Int, cancelText: String, onPick: (Int) -> Unit): Dialog {
        val (d, back) = open(a, true)
        val sheet = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val r = a.dp(16).toFloat()
            background = Style.round(a, 16, if (Style.dark) Style.CARD else Style.GROUND).apply {
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            isClickable = true
        }
        sheet.addView(View(a).apply { background = Style.round(a, 3, Style.TER) },
            LinearLayout.LayoutParams(a.dp(36), a.dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = a.dp(6)
            })
        val head = FrameLayout(a)
        head.addView(Style.label(a, title, 17f, Style.TEXT, Style.Weight.SEMIBOLD).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }, FrameLayout.LayoutParams(MATCH, a.dp(44)))
        head.addView(Style.textButton(a, cancelText) { d.dismiss() }, FrameLayout.LayoutParams(WRAP, a.dp(44), Gravity.START))
        sheet.addView(head, LinearLayout.LayoutParams(MATCH, a.dp(48)))

        val card = Ui.card(a)
        if (Style.dark) card.background = Style.round(a, 12, Style.CARD2)
        var currentRow: View? = null
        items.forEachIndexed { i, s ->
            if (i > 0) card.addView(Ui.separator(a))
            val row = Ui.row(a).apply {
                background = Style.pressable()
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    d.dismiss()
                    onPick(i)
                }
            }
            row.addView(Style.label(a, s, 17f), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (i == current) {
                row.addView(Style.icon(a, R.drawable.ic_check, Style.BLUE), LinearLayout.LayoutParams(a.dp(20), a.dp(20)))
                row.isSelected = true
                currentRow = row
            }
            card.addView(row, Ui.lp(0))
        }
        val holder = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(16))
            addView(card, Ui.lp(0))
        }
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(holder)
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val height = a.resources.displayMetrics.heightPixels
        back.addView(sheet, FrameLayout.LayoutParams(MATCH, (height * 0.8f).toInt(), Gravity.BOTTOM))
        Ui.onInsets(back) { _, _, _, bottom -> scroll.setPadding(0, 0, 0, bottom) }
        d.show()
        scroll.post { currentRow?.let { scroll.scrollTo(0, it.top - scroll.height / 3) } }
        sheet.translationY = height * 0.8f
        sheet.animate().translationY(0f).setDuration(320).setInterpolator(DecelerateInterpolator(2f)).start()
        return d
    }
}

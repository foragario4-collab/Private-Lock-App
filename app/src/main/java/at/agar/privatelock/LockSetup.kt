package at.agar.privatelock

import android.app.Activity
import android.app.Dialog

/**
 * Sorgt dafür, dass vor dem Sperren immer eine Sperrmethode feststeht –
 * sonst könnte man sich aus den eigenen Apps aussperren.
 */
object LockSetup {

    /** Ist eine funktionierende Sperrmethode eingerichtet? */
    fun ready(a: Activity): Boolean = AppLock.canAuthenticate(a)

    /** Führt [onReady] sofort aus, wenn eine Methode da ist – sonst erst nachdem man eine festgelegt hat */
    fun ensure(a: Activity, onReady: () -> Unit, onCancel: () -> Unit = {}) {
        if (ready(a)) {
            onReady()
            return
        }
        val t = L.of(a)
        val system = AppLock.systemAvailable(a)
        val buttons = ArrayList<Dialogs.Btn>()
        if (system) {
            buttons.add(Dialogs.Btn(t.methodSystem, strong = true) {
                AppLock.setMethod(a, AppLock.METHOD_SYSTEM)
                onReady()
            })
        }
        buttons.add(Dialogs.Btn(t.methodPin, strong = !system) {
            askPin(a, onSaved = {
                AppLock.setMethod(a, AppLock.METHOD_PIN)
                onReady()
            }, onCancel = onCancel)
        })
        buttons.add(Dialogs.Btn(t.cancel) { onCancel() })
        Dialogs.alert(
            a, t.methodTitle, if (system) t.setupMsg else t.setupMsg + "\n\n" + t.noSecureLock,
            buttons, cancelable = false
        )
    }

    /** Dialog: eigene PIN zweimal eingeben – mit eigenem Ziffernfeld statt Handy-Tastatur */
    fun askPin(a: Activity, onSaved: () -> Unit, onCancel: () -> Unit = {}) {
        val t = L.of(a)
        var first: String? = null
        lateinit var d: Dialog
        lateinit var pad: PinPad
        pad = PinPad(a, 0) { pin ->
            val f = first
            if (f == null) {
                // Schritt 1: neue PIN
                if (pin.length !in 4..PinPad.MAX) {
                    pad.fail(t.pinTooShort)
                } else {
                    first = pin
                    pad.autoLength = pin.length
                    pad.clear()
                    pad.title.text = t.confirmPin
                }
            } else {
                // Schritt 2: wiederholen
                if (pin == f) {
                    AppLock.setPin(a, pin)
                    d.dismiss()
                    onSaved()
                } else {
                    first = null
                    pad.autoLength = 0
                    pad.fail(t.pinMismatch)
                    pad.title.text = t.newPin
                }
            }
        }
        pad.title.text = t.newPin
        d = Dialogs.panel(a, t.pinTitle, pad, t.cancel, onCancel)
    }
}

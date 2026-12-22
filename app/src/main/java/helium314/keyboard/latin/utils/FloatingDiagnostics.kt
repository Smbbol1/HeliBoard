package helium314.keyboard.latin.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FloatingDiagnostics {
    private val events = ArrayList<String>()
    private var lastTouchBounds = "sin_medir"

    fun logEvent(msg: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        if (events.size >= 25) events.removeAt(0)
        events.add("[$ts] $msg")
    }

    fun setTouchBounds(l: Int, t: Int, r: Int, b: Int) {
        lastTouchBounds = "L=$l T=$t R=$r B=$b (W=${r - l}, H=${b - t})"
    }

    fun logTouch(ev: MotionEvent, f: View, tag: String) {
        if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_UP) {
            val loc = IntArray(2)
            f.getLocationInWindow(loc)
            logEvent("TOUCH[$tag] act=${ev.action} raw=(${ev.rawX.toInt()},${ev.rawY.toInt()}) frameLoc=(${loc[0]},${loc[1]}) size=${f.width}x${f.height}")
        }
    }
    fun exportReport(ctx: Context, f: View?, extra: String) {
        val sb = StringBuilder()
        sb.append("=== AUDITORIA TECLADO FLOTANTE ===\n")
        sb.append("EXTRA: ").append(extra).append("\n")
        sb.append("TOUCH_INSETS: ").append(lastTouchBounds).append("\n")
        if (f != null) {
            val loc = IntArray(2)
            f.getLocationInWindow(loc)
            sb.append("FRAME_WIN: L=").append(loc[0]).append(" T=").append(loc[1]).append(" W=").append(f.width).append(" H=").append(f.height).append("\n")
        }
        sb.append("--- ULTIMOS EVENTOS ---\n")
        events.forEach { sb.append(it).append("\n") }
        val report = sb.toString()
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("HeliBoardDiag", report))
        Toast.makeText(ctx, "Reporte flotante copiado al portapapeles", Toast.LENGTH_SHORT).show()
    }
}

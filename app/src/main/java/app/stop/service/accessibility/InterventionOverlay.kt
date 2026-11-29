package app.stop.service.accessibility

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.content.Context

internal class InterventionOverlay(private val context: Context, private val windowManager: WindowManager) {
    private var root: View? = null

    fun show(appLabel: String, onOpenStop: () -> Unit, onContinue: () -> Unit) {
        if (root != null) return
        val background = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(246, 245, 240))
            setPadding(dp(28), dp(34), dp(28), dp(34))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val mark = label("STOP", 14, Color.rgb(80, 107, 89), true).apply { letterSpacing = 0.16f }
        val title = label("Pause for a moment", 30, Color.rgb(32, 37, 33), true)
        val body = label("You chose a one-hour pause from $appLabel. What would help you right now?", 18, Color.rgb(91, 101, 93), false)
        val pause = Button(context).apply {
            text = "Open my STOP support"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(80, 107, 89))
            setOnClickListener { remove(); onOpenStop() }
        }
        val continueButton = Button(context).apply {
            text = "Pause 1 minute, then continue"
            setTextColor(Color.rgb(80, 107, 89))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { remove(); onContinue() }
        }
        background.addView(mark, params(bottom = 16))
        background.addView(title, params(bottom = 12))
        background.addView(body, params(bottom = 24))
        background.addView(pause, params(bottom = 8))
        background.addView(continueButton, params())
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        try { windowManager.addView(background, layout); root = background } catch (_: WindowManager.BadTokenException) { root = null }
    }

    fun remove() {
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(context).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, Typeface.BOLD)
        contentDescription = text
    }

    private fun params(bottom: Int = 0) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        if (bottom > 0) bottomMargin = dp(bottom)
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
}

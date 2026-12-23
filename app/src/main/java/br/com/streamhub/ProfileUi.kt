package br.com.streamhub

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.ImageView
import android.widget.LinearLayout

/** Formas, estados de foco e ícones usados pelas telas. */
object ProfileUi {
    fun shape(c: Context, fill: Int, radius: Float, stroke: Int = 0, strokeWidth: Float = 1f): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = Ui.dp(c, radius).toFloat()
            if (stroke != 0) setStroke(Ui.dp(c, strokeWidth).coerceAtLeast(1), stroke)
        }

    fun states(
        c: Context, radius: Float, fill: Int, stroke: Int,
        focusFill: Int, focusStroke: Int, selFill: Int, selStroke: Int
    ): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(c, focusFill, radius, focusStroke, 2f))
        addState(intArrayOf(android.R.attr.state_selected), shape(c, selFill, radius, selStroke, 1.5f))
        addState(intArrayOf(), shape(c, fill, radius, stroke))
    }

    fun icon(c: Context, res: Int, size: Float, color: Int): ImageView = ImageView(c).apply {
        setImageResource(res)
        setColorFilter(color)
        layoutParams = LinearLayout.LayoutParams(Ui.dp(c, size), Ui.dp(c, size))
    }
}

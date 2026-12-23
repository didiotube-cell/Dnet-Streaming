package br.com.streamhub

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Rostinho simples de perfil: fundo colorido, dois olhos e um sorriso. */
class AvatarDrawable(private val idx: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        paint.style = Paint.Style.FILL
        paint.color = Ui.AVATARS[idx.mod(Ui.AVATARS.size)].color
        canvas.drawRoundRect(RectF(b), w * 0.12f, w * 0.12f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(b.left + w * 0.32f, b.top + h * 0.38f, w * 0.07f, paint)
        canvas.drawCircle(b.left + w * 0.68f, b.top + h * 0.38f, w * 0.07f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.06f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(RectF(b.left + w * 0.28f, b.top + h * 0.40f, b.left + w * 0.72f, b.top + h * 0.76f), 25f, 130f, false, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

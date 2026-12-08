package se.snc.sign

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * Stor förhandsvisning av en stämpel: på vitt papper, mörkt eller rutmönster (visar vad som är genomskinligt).
 * Öppnas när man trycker på stämpelns lilla bild.
 */
object StampPreview {

    fun show(a: Activity, stamp: Store.Stamp, chooseLabel: String, onChoose: () -> Unit) {
        val d = a.resources.displayMetrics.density
        val bmp = Store.stampBitmap(a, stamp.id)
        val frame = FrameLayout(a).apply { background = ColorDrawable(0xFFFFFFFF.toInt()) }
        val img = ImageView(a).apply {
            setImageBitmap(bmp); scaleType = ImageView.ScaleType.FIT_CENTER
            val p = (18 * d).toInt(); setPadding(p, p, p, p)
            contentDescription = stamp.name
        }
        frame.addView(img, FrameLayout.LayoutParams(-1, (300 * d).toInt()))
        val s = Sheet(a).title(stamp.name, a.getString(if (stamp.other) R.string.other_seal_kind else R.string.stamp_builtin))
        s.view(frame, 4)
        s.view(Kit.segmented(a, listOf(a.getString(R.string.backdrop_paper), a.getString(R.string.backdrop_dark), a.getString(R.string.backdrop_checker)), 0) { i ->
            frame.background = when (i) {
                1 -> ColorDrawable(0xFF0F1A1C.toInt())
                2 -> CheckerDrawable(d)
                else -> ColorDrawable(0xFFFFFFFF.toInt())
            }
        }, 10)
        s.view(s.button(chooseLabel, true) { s.dialog.dismiss(); onChoose() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, (50 * d).toInt())
        }, 14)
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        if (!stamp.builtin) {
            row.addView(s.button("✎  " + a.getString(R.string.edit_logo), false) {
                s.dialog.dismiss()
                a.startActivity(Intent(a, ImportLogoActivity::class.java).putExtra(ImportLogoActivity.EXTRA_STAMP_ID, stamp.id))
            }, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        }
        row.addView(s.button(a.getString(R.string.close), false) { s.dialog.dismiss() }, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f))
        s.view(row, 8)
        s.show()
    }
}

/** Rutmönster som visar vad som är genomskinligt. */
class CheckerDrawable(density: Float) : Drawable() {
    private val paint = Paint().apply {
        val sz = (8 * density).toInt().coerceAtLeast(4)
        val b = Bitmap.createBitmap(sz * 2, sz * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFFFFFFFF.toInt())
        val p = Paint().apply { color = 0xFFD9D9D9.toInt() }
        c.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), p); c.drawRect(sz.toFloat(), sz.toFloat(), 2f * sz, 2f * sz, p)
        shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    override fun draw(canvas: Canvas) { canvas.drawRect(bounds, paint) }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

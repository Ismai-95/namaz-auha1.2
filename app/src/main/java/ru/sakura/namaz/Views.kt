package ru.sakura.namaz
import android.content.Context
import android.graphics.*
import android.view.View

fun wrap(a: Float) = ((a % 360) + 540) % 360 - 180

class Ring(c: Context, val p: IntArray) : View(c) {
    var count = 0; var goal = 33
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 2f; val x = width / 2f; val y = height / 2f; val r = s * .88f
        paint.style = Paint.Style.FILL; paint.color = p[1]; c.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s * .1f; paint.strokeCap = Paint.Cap.ROUND
        paint.color = p[2]; c.drawCircle(x, y, r, paint)
        val part = if (count == 0) 0 else (count - 1) % goal + 1
        paint.color = p[4]; c.drawArc(x - r, y - r, x + r, y + r, -90f, 360f * part / goal, false, paint)
        paint.style = Paint.Style.FILL; paint.color = p[3]; paint.textAlign = Paint.Align.CENTER; paint.textSize = s * .5f
        c.drawText("$count", x, y + s * .17f, paint)
    }
}

class Compass(c: Context, val p: IntArray, val qibla: Float) : View(c) {
    var heading = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 2f; val x = width / 2f; val y = height / 2f; val r = s * .85f
        paint.style = Paint.Style.FILL; paint.color = p[1]; c.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s * .05f
        paint.color = if (Math.abs(wrap(qibla - heading)) < 5) p[4] else p[2]; c.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.FILL; paint.color = p[3]; paint.textSize = s * .13f
        c.drawCircle(x, y - s * .95f, s * .035f, paint)
        c.save(); c.rotate(-heading, x, y)
        listOf("С", "В", "Ю", "З").forEachIndexed { i, t ->
            c.save(); c.rotate(i * 90f, x, y); c.drawText(t, x, y - r * .76f, paint); c.restore()
        }
        c.rotate(qibla, x, y); paint.color = p[4]
        c.drawPath(Path().apply { moveTo(x, y - r * .68f); lineTo(x + s * .13f, y - r * .3f); lineTo(x - s * .13f, y - r * .3f); close() }, paint)
        c.drawRect(x - s * .08f, y - r * .25f, x + s * .08f, y - r * .07f, paint)
        c.restore(); c.drawCircle(x, y, s * .05f, paint)
    }
}

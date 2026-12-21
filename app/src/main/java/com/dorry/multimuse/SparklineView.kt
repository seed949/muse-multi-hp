package com.dorry.multimuse

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Grafik kecil riwayat kuota v0.17 — digambar sendiri di Canvas,
 * tanpa library baru. Sumbu tegak = persen sisa kuota (0 bawah,
 * 100 atas), sumbu datar = waktu. Titik kurang dari dua = kosong.
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var points: List<QuotaPoint> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var lineColor: Int = 0xFFA84A63.toInt()
        set(value) {
            field = value
            invalidate()
        }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val norm = QuotaHistoryLogic.sparkline(points)
        if (norm.size < 2 || width <= 0 || height <= 0) return
        val pad = 3f * resources.displayMetrics.density
        val w = width - pad * 2
        val h = height - pad * 2
        linePaint.color = lineColor
        dotPaint.color = lineColor
        val path = Path()
        norm.forEachIndexed { i, (x, y) ->
            val px = pad + x * w
            val py = pad + (1f - y) * h
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, linePaint)
        val (lx, ly) = norm.last()
        canvas.drawCircle(
            pad + lx * w, pad + (1f - ly) * h,
            2.5f * resources.displayMetrics.density, dotPaint,
        )
    }
}

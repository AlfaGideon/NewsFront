package com.newsfront.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Простой график динамики индекса напряжённости за 24 часа:
 * линия с заливкой и сеткой, без сторонних библиотек.
 */
class TensionTrendView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var values: List<Float> = emptyList()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        strokeWidth = 1f
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1565C0")
        strokeWidth = 4f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1565C0")
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#757575")
        textSize = 11f * resources.displayMetrics.scaledDensity
    }

    private val linePath = Path()
    private val fillPath = Path()

    fun setValues(newValues: List<Float>) {
        values = newValues
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val padL = textPaint.measureText("100") + 12f
        val padR = 12f
        val padT = 14f
        val padB = 14f
        val w = width - padL - padR
        val h = height - padT - padB
        if (w <= 0 || h <= 0) return

        // Сетка: 0 / 50 / 100
        for (i in 0..2) {
            val y = padT + h * i / 2f
            canvas.drawLine(padL, y, padL + w, y, gridPaint)
            val label = (100 - i * 50).toString()
            canvas.drawText(label, 2f, y + textPaint.textSize / 2.5f, textPaint)
        }

        if (values.isEmpty()) {
            canvas.drawText(
                "нет данных", padL + w / 3f, padT + h / 2f, textPaint
            )
            return
        }

        val n = values.size
        fun px(i: Int): Float = padL + w * i / max(1, n - 1).toFloat()
        fun py(v: Float): Float = padT + h * (1f - v.coerceIn(0f, 100f) / 100f)

        linePath.reset()
        fillPath.reset()
        for (i in 0 until n) {
            val x = px(i)
            val y = py(values[i])
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, padT + h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(px(n - 1), padT + h)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, padT, 0f, padT + h,
            Color.parseColor("#661565C0"),
            Color.parseColor("#0D1565C0"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)

        // Точка текущего значения
        canvas.drawCircle(px(n - 1), py(values[n - 1]), 6f, dotPaint)

        // Подписи оси времени
        canvas.drawText("24 ч назад", padL, height - 2f, textPaint)
        val nowLabel = "сейчас"
        canvas.drawText(
            nowLabel,
            padL + w - textPaint.measureText(nowLabel),
            height - 2f,
            textPaint
        )
    }
}

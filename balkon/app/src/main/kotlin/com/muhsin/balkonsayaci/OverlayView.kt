package com.muhsin.balkonsayaci

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Kamera önizlemesinin üstünde izlenen bölgeyi gösterir; çizim modunda parmakla yeni bölge çizilir. */
class OverlayView(context: Context) : View(context) {
    var roi: NormRect? = null
        set(value) { field = value; invalidate() }

    var drawing = false
        set(value) { field = value; dragStart = null; dragRect = null; invalidate() }

    /** Anlık hareket oranı ve vuruş eşiği (0–1); bölgenin altında çubuk olarak gösterilir. */
    var motion = 0f
    var threshold = 0.05f
    var flash = false

    var onRoiDrawn: ((NormRect) -> Unit)? = null

    private var dragStart: Pair<Float, Float>? = null
    private var dragRect: NormRect? = null

    private val dim = Paint().apply { color = Color.argb(110, 0, 0, 0) }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 5f; color = Color.rgb(250, 204, 21)
    }
    private val flashStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 10f; color = Color.rgb(239, 68, 68)
    }
    private val barBg = Paint().apply { color = Color.argb(160, 0, 0, 0) }
    private val barFill = Paint().apply { color = Color.rgb(34, 197, 94) }
    private val barHot = Paint().apply { color = Color.rgb(239, 68, 68) }
    private val barMark = Paint().apply { color = Color.WHITE; strokeWidth = 4f }
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 46f; setShadowLayer(6f, 0f, 0f, Color.BLACK)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = dragRect ?: roi
        if (drawing && r == null) {
            canvas.drawRect(0f, 0f, w, h, dim)
            canvas.drawText("Korkuluğun üstünü ve dışını parmağınla çerçevele", 40f, h / 2, hint)
            return
        }
        if (r == null) return
        val rect = RectF(r.left * w, r.top * h, r.right * w, r.bottom * h)
        canvas.drawRect(0f, 0f, w, rect.top, dim)
        canvas.drawRect(0f, rect.bottom, w, h, dim)
        canvas.drawRect(0f, rect.top, rect.left, rect.bottom, dim)
        canvas.drawRect(rect.right, rect.top, w, rect.bottom, dim)
        canvas.drawRect(rect, if (flash) flashStroke else stroke)
        if (!drawing) {
            // Hareket çubuğu: beyaz çizgi vuruş eşiği. Yeşil çubuk çizgiyi geçince vuruş sayılır.
            val bh = 18f
            val top = (rect.bottom + 10f).coerceAtMost(h - bh - 4f)
            val scale = 4f // çubuğun tamamı %25 hareket
            canvas.drawRect(rect.left, top, rect.right, top + bh, barBg)
            val fill = (motion * scale).coerceIn(0f, 1f) * rect.width()
            canvas.drawRect(rect.left, top, rect.left + fill, top + bh, if (motion >= threshold) barHot else barFill)
            val mx = rect.left + (threshold * scale).coerceIn(0f, 1f) * rect.width()
            canvas.drawLine(mx, top - 4f, mx, top + bh + 4f, barMark)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawing) return false
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val x = (event.x / w).coerceIn(0f, 1f)
        val y = (event.y / h).coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStart = x to y
                dragRect = null
            }
            MotionEvent.ACTION_MOVE -> {
                val s = dragStart ?: return true
                dragRect = NormRect(s.first, s.second, x, y).normalized()
            }
            MotionEvent.ACTION_UP -> {
                val s = dragStart
                val r = if (s != null) NormRect(s.first, s.second, x, y).normalized() else null
                dragStart = null
                dragRect = null
                if (r != null && r.width > 0.02f && r.height > 0.02f) onRoiDrawn?.invoke(r)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragStart = null
                dragRect = null
            }
        }
        invalidate()
        return true
    }
}

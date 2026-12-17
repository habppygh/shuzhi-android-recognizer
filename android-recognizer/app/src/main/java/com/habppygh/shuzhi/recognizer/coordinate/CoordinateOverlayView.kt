package com.habppygh.shuzhi.recognizer.coordinate

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.View
import org.json.JSONObject

/**
 * S5 坐标可视化叠加层：
 * - 青色细线：全部格子边界线（验证识别出的网格线/间距）；
 * - 黄色粗线：每隔 5 格的块分隔线（含外边界）；
 * - 红色圆点：答案为填黑的格子中心；
 * - 蓝色小圆点：答案为留白的格子中心。
 *
 * 仅绘制，不向游戏发送点击事件。
 */
class CoordinateOverlayView(context: Context, coordinates: JSONObject) : View(context) {
    /** 用户按返回键时回调；由 Service 负责移除悬浮层。 */
    var onCloseRequested: (() -> Unit)? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onCloseRequested?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private val rows = coordinates.optInt("rows", 0)
    private val cols = coordinates.optInt("cols", 0)
    private val gridX = readDoubleArray(coordinates.optJSONObject("grid_lines")?.optJSONArray("x"))
    private val gridY = readDoubleArray(coordinates.optJSONObject("grid_lines")?.optJSONArray("y"))
    private val sepX = readDoubleArray(coordinates.optJSONObject("separator_lines")?.optJSONArray("x"))
    private val sepY = readDoubleArray(coordinates.optJSONObject("separator_lines")?.optJSONArray("y"))

    private data class Cell(val x: Float, val y: Float, val filled: Boolean)

    private val cells: List<Cell> = buildList {
        val arr = coordinates.optJSONArray("cells") ?: return@buildList
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            add(
                Cell(
                    x = obj.optDouble("x").toFloat(),
                    y = obj.optDouble("y").toFloat(),
                    filled = obj.optBoolean("filled", false),
                )
            )
        }
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 0, 229, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val separatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 208, 0)
        style = Paint.Style.STROKE
        strokeWidth = 3.0f
    }
    private val filledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(240, 255, 45, 45)
        style = Paint.Style.FILL
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 20, 120, 255)
        style = Paint.Style.FILL
    }
    private val legendBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val legendTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 20f
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (gridX.size < 2 || gridY.size < 2) return

        val top = gridY.first().toFloat()
        val bottom = gridY.last().toFloat()
        val left = gridX.first().toFloat()
        val right = gridX.last().toFloat()

        // 所有格子边界细线
        for (x in gridX) {
            val xf = x.toFloat()
            canvas.drawLine(xf, top, xf, bottom, gridPaint)
        }
        for (y in gridY) {
            val yf = y.toFloat()
            canvas.drawLine(left, yf, right, yf, gridPaint)
        }

        // 每 5 格的粗分隔线
        for (x in sepX) {
            val xf = x.toFloat()
            canvas.drawLine(xf, top, xf, bottom, separatorPaint)
        }
        for (y in sepY) {
            val yf = y.toFloat()
            canvas.drawLine(left, yf, right, yf, separatorPaint)
        }

        // 所有格子中心点
        for (cell in cells) {
            if (cell.filled) {
                canvas.drawCircle(cell.x, cell.y, 4.8f, filledPaint)
            } else {
                canvas.drawCircle(cell.x, cell.y, 3.8f, emptyPaint)
            }
        }

        // 顶部图例（放在游戏调试条下方，双行避免被屏幕右侧裁切）
        val line1 = "S5 坐标验证 N=${rows}x${cols} | 红=填黑 蓝=留空"
        val line2 = "青=网格 黄=每5格分隔线 | 点击/返回关闭"
        val textWidth = maxOf(legendTextPaint.measureText(line1), legendTextPaint.measureText(line2))
        val pad = 12f
        val boxLeft = 20f
        val boxTop = 38f
        val boxHeight = 62f
        val rect = RectF(boxLeft, boxTop, boxLeft + textWidth + pad * 2, boxTop + boxHeight)
        canvas.drawRoundRect(rect, 8f, 8f, legendBgPaint)
        canvas.drawText(line1, boxLeft + pad, boxTop + 25f, legendTextPaint)
        canvas.drawText(line2, boxLeft + pad, boxTop + 51f, legendTextPaint)
    }

    private fun readDoubleArray(arr: org.json.JSONArray?): List<Double> {
        if (arr == null) return emptyList()
        val out = ArrayList<Double>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optDouble(i, Double.NaN)
            if (v.isFinite()) out.add(v)
        }
        return out
    }
}
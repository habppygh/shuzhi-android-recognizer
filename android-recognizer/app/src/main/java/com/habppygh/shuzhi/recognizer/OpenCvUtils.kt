package com.habppygh.shuzhi.recognizer

import org.json.JSONArray
import org.json.JSONObject
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import java.security.MessageDigest

/** 与 Python 字典等价的矩形框（含 OpenCV 连通域统计）。 */
class Box(
    var x: Int,
    var y: Int,
    var w: Int,
    var h: Int,
    var area: Int = w * h
) {
    val x1: Int get() = x + w - 1
    val y1: Int get() = y + h - 1
    var source: String? = null
    var nHint: Int? = null
    var aspect: Double? = null

    fun duplicate(): Box = Box(x, y, w, h, area).also {
        it.source = source
        it.nHint = nHint
        it.aspect = aspect
    }

    fun toJson(withArea: Boolean = false): JSONObject {
        val o = JSONObject()
            .put("x", x).put("y", y).put("w", w).put("h", h)
        if (withArea) o.put("area", area)
        return o
    }

    fun toBboxJson(): JSONObject = JSONObject()
        .put("x", x).put("y", y).put("w", w).put("h", h)
        .put("x1", x1).put("y1", y1)
}

data class Rejected(val box: Box, val why: String)

data class GridResult(
    val ok: Boolean,
    val xs: DoubleArray,
    val ys: DoubleArray,
    val nx: Int,
    val ny: Int,
    val n: Int?,
    val error: String?
) {
    fun toJson(): JSONObject {
        val ox = JSONArray()
        xs.forEach { ox.put(it) }
        val oy = JSONArray()
        ys.forEach { oy.put(it) }
        return JSONObject()
            .put("ok", ok).put("xs", ox).put("ys", oy)
            .put("nx", nx).put("ny", ny)
            .put("n", n ?: JSONObject.NULL)
            .put("error", error ?: JSONObject.NULL)
    }
}

/** Python round(x) / round(x, n) 的“四舍六入五成双”语义。 */
fun pyRoundInt(v: Double): Int = Math.rint(v).toInt()

fun pyRound(v: Double, decimals: Int): Double {
    var p = 1.0
    repeat(decimals) { p *= 10.0 }
    return Math.rint(v * p) / p
}

fun pyBool(b: Boolean): String = if (b) "True" else "False"

object MatUtil {
    /** 连续 Mat 的原始字节（行优先、通道交错）。非连续时先 clone。 */
    fun bytes(mat: Mat): ByteArray {
        var m = mat
        var cloned: Mat? = null
        if (!mat.isContinuous()) {
            cloned = mat.clone()
            m = cloned
        }
        try {
            val n = (m.total() * m.channels()).toInt()
            val out = ByteArray(n)
            m.get(0, 0, out)
            return out
        } finally {
            cloned?.release()
        }
    }

    fun matFromBytes(w: Int, h: Int, channels: Int, data: ByteArray, type: Int = CvType.CV_8UC(channels)): Mat {
        val m = Mat(h, w, type)
        m.put(0, 0, data)
        return m
    }

    fun submat(mat: Mat, x: Int, y: Int, w: Int, h: Int): Mat {
        return mat.submat(Rect(x, y, w, h))
    }

    fun sha256(data: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(data).joinToString("") { "%02x".format(it) }
    }
}

/** 输出 JSON 的公共字段转换辅助。 */
fun boxOrNull(b: Box?, withArea: Boolean = false): Any = if (b == null) JSONObject.NULL else b.toJson(withArea)
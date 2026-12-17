package com.habppygh.shuzhi.recognizer

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc

/** 笔画掩膜与残渣清理：忠实移植原 inkmask.py。 */
object InkMask {
    const val INSET = 2
    const val INK_THRESHOLD = 12
    const val STRIPE_MAX_THIN = 3
    const val STRIPE_MIN_SPAN = 0.5
    const val DEBRIS_MAX_AREA = 40

    data class Residue(val box: Box, val why: String)

    class CleanResult(
        val mask: Mat,
        val residue: List<Residue>,
        val removedPx: Int
    )

    fun rawMask(roi: Mat, threshold: Int = INK_THRESHOLD): Mat {
        val w = roi.cols()
        val h = roi.rows()
        val bytes = MatUtil.bytes(roi)
        val out = ByteArray(w * h)
        var p = 0
        for (i in 0 until w * h) {
            val b = bytes[p].toInt() and 0xFF
            val g = bytes[p + 1].toInt() and 0xFF
            val r = bytes[p + 2].toInt() and 0xFF
            p += 3
            val diff = maxOf(
                Math.abs(b - LayoutDetector.PLATE_BGR[0]),
                Math.abs(g - LayoutDetector.PLATE_BGR[1]),
                Math.abs(r - LayoutDetector.PLATE_BGR[2])
            )
            out[i] = if (diff > threshold) 1 else 0
        }
        return MatUtil.matFromBytes(w, h, 1, out)
    }

    fun comps(mask: Mat): List<Box> {
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, centroids, 8, CvType.CV_32S)
            if (n <= 1) return emptyList()
            val data = IntArray(n * 5)
            stats.get(0, 0, data)
            val out = ArrayList<Box>()
            for (i in 1 until n) {
                val off = i * 5
                out.add(Box(data[off], data[off + 1], data[off + 2], data[off + 3], data[off + 4]))
            }
            return out
        } finally {
            labels.release(); stats.release(); centroids.release()
        }
    }

    fun edgeStripes(mask: Mat): List<Residue> {
        val h = mask.rows()
        val w = mask.cols()
        val out = ArrayList<Residue>()
        for (c in comps(mask)) {
            val horiz = c.h <= STRIPE_MAX_THIN && c.w >= STRIPE_MIN_SPAN * w
            val vert = c.w <= STRIPE_MAX_THIN && c.h >= STRIPE_MIN_SPAN * h
            if (horiz || vert) {
                out.add(Residue(c.duplicate(), if (horiz) "h-stripe" else "v-stripe"))
            }
        }
        return out
    }

    fun edgeDebris(mask: Mat): List<Residue> {
        val h = mask.rows()
        val w = mask.cols()
        val out = ArrayList<Residue>()
        for (c in comps(mask)) {
            if (c.area >= DEBRIS_MAX_AREA) continue
            if (c.x <= 0 || c.y <= 0 || c.x + c.w >= w || c.y + c.h >= h) {
                out.add(Residue(c.duplicate(), "border-debris"))
            }
        }
        return out
    }

    fun cleanMask(roi: Mat, threshold: Int = INK_THRESHOLD, removeStripes: Boolean = true): CleanResult {
        val mask = rawMask(roi, threshold)
        val hits = ArrayList<Residue>()
        if (removeStripes) {
            hits.addAll(edgeStripes(mask))
            hits.addAll(edgeDebris(mask))
        }
        if (hits.isNotEmpty()) {
            val w = mask.cols()
            val h = mask.rows()
            val data = MatUtil.bytes(mask)
            for (r in hits) {
                val c = r.box
                val yStart = maxOf(0, c.y)
                val yEnd = minOf(h, c.y + c.h)
                val xStart = maxOf(0, c.x)
                val xEnd = minOf(w, c.x + c.w)
                for (yy in yStart until yEnd) {
                    java.util.Arrays.fill(data, yy * w + xStart, yy * w + xEnd, 0)
                }
            }
            mask.put(0, 0, data)
        }
        return CleanResult(mask, hits, hits.sumOf { it.box.area })
    }

    /** 取板 bbox 内缩 ROI 并清理残渣；调用方负责释放返回的 Mat。 */
    fun cleanPlate(img: Mat, plate: Box): Pair<CleanResult, IntArray> {
        val x0 = plate.x + INSET
        val y0 = plate.y + INSET
        val x1 = plate.x + plate.w - INSET
        val y1 = plate.y + plate.h - INSET
        val rw = x1 - x0
        val rh = y1 - y0
        if (rw <= 0 || rh <= 0) {
            return Pair(CleanResult(Mat(0, 0, CvType.CV_8UC1), emptyList(), 0), intArrayOf(x0, y0))
        }
        val roi = img.submat(Rect(x0, y0, rw, rh))
        try {
            return Pair(cleanMask(roi), intArrayOf(x0, y0))
        } finally {
            roi.release()
        }
    }
}
package com.habppygh.shuzhi.recognizer

import org.json.JSONArray
import org.json.JSONObject
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** 动态 N×N 布局探测：忠实移植 reference_py/dynamic_layout.py + 原 layout.py 常量。 */
object LayoutDetector {
    val PLATE_BGR = intArrayOf(90, 174, 206)
    val CELL_BGR = intArrayOf(222, 239, 238)
    const val PLATE_TOL = 20
    const val CELL_TOL = 12
    const val MIN_PLATE_AREA = 300
    const val MIN_BOARD_AREA = 20000

    const val OFF_ROW_GAP = 5
    const val OFF_ROW_TOP = 5
    const val OFF_COL_GAP = 2
    const val OFF_COL_BOTTOM = 3

    const val TOL_POS = 4
    const val TOL_BOARD = 6

    fun colorMask(img: Mat, bgr: IntArray, tol: Int): Mat {
        val w = img.cols()
        val h = img.rows()
        val bytes = MatUtil.bytes(img)
        val out = ByteArray(w * h)
        var p = 0
        for (i in 0 until w * h) {
            val b = bytes[p].toInt() and 0xFF
            val g = bytes[p + 1].toInt() and 0xFF
            val r = bytes[p + 2].toInt() and 0xFF
            p += 3
            val d = maxOf(Math.abs(b - bgr[0]), Math.abs(g - bgr[1]), Math.abs(r - bgr[2]))
            out[i] = if (d <= tol) 255.toByte() else 0
        }
        return MatUtil.matFromBytes(w, h, 1, out)
    }

    fun components(mask: Mat, minArea: Int): List<Box> {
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
                val x = data[off]
                val y = data[off + 1]
                val w = data[off + 2]
                val h = data[off + 3]
                val a = data[off + 4]
                if (a < minArea) continue
                out.add(Box(x, y, w, h, a))
            }
            return out
        } finally {
            labels.release(); stats.release(); centroids.release()
        }
    }

    fun detectBoard(img: Mat): Box? {
        val m = colorMask(img, CELL_BGR, CELL_TOL)
        val t1 = Mat()
        val t2 = Mat()
        val k9 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        val k5 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try {
            Imgproc.morphologyEx(m, t1, Imgproc.MORPH_CLOSE, k9)
            Imgproc.morphologyEx(t1, t2, Imgproc.MORPH_OPEN, k5)
            val comps = components(t2, MIN_BOARD_AREA)
            var best: Box? = null
            for (c in comps) {
                if (best == null || c.area > best.area) best = c
            }
            best?.source = "cell-color"
            return best
        } finally {
            m.release(); t1.release(); t2.release(); k9.release(); k5.release()
        }
    }

    fun median(values: List<Double>): Double {
        val s = values.sorted()
        val n = s.size
        if (n == 0) return 0.0
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    fun boardFromColsDynamic(plates: List<Box>): Box? {
        if (plates.isEmpty()) return null
        val ordered = plates.sortedBy { it.y1 }
        val clusters = ArrayList<MutableList<Box>>()
        clusters.add(mutableListOf(ordered[0]))
        for (c in ordered.drop(1)) {
            val last = clusters.last().last()
            if (c.y1 - last.y1 <= TOL_POS) clusters.last().add(c) else clusters.add(mutableListOf(c))
        }
        var best = clusters[0]
        for (g in clusters.drop(1)) {
            val better = if (g.size != best.size) g.size > best.size
            else (g.maxOf { it.x } - g.minOf { it.x }) > (best.maxOf { it.x } - best.minOf { it.x })
            if (better) best = g
        }
        val nHint = best.size
        if (nHint < 2) return null
        val xsAll = best.map { it.x }.sorted()
        val diffs = ArrayList<Double>()
        for (i in 1 until xsAll.size) {
            if (xsAll[i] > xsAll[i - 1]) diffs.add(xsAll[i].toDouble() - xsAll[i - 1].toDouble())
        }
        if (diffs.isEmpty()) return null
        val pitch = median(diffs)
        val x0 = xsAll.min() - OFF_COL_GAP
        val y0 = pyRoundInt(median(best.map { it.y1.toDouble() })) + OFF_COL_BOTTOM
        val w = pyRoundInt(pitch * nHint)
        if (w <= 0) return null
        return Box(x0, y0, w, w, w * w).also {
            it.source = "derived-from-plates"
            it.nHint = nHint
        }
    }

    fun classify(comps: List<Box>, board: Box): Triple<List<Box>, List<Box>, List<Rejected>> {
        val bx0 = board.x
        val by0 = board.y
        val bx1 = board.x1
        val by1 = board.y1
        val cols = ArrayList<Box>()
        val rows = ArrayList<Box>()
        val rejected = ArrayList<Rejected>()
        for (c0 in comps) {
            val c = c0.duplicate()
            val cx1 = c.x + c.w - 1
            val cy1 = c.y + c.h - 1
            val above = cy1 <= by0 + 2 && c.x >= bx0 - 10 && cx1 <= bx1 + 10
            val left = cx1 <= bx0 - 1 && c.y >= by0 - 14 && cy1 <= by1 + 14
            if (above && !left) {
                c.aspect = pyRound(c.h.toDouble() / c.w.toDouble(), 3)
                cols.add(c)
            } else if (left && !above) {
                c.aspect = pyRound(c.h.toDouble() / c.w.toDouble(), 3)
                rows.add(c)
            } else {
                val why = if (above && left) "both-regions"
                else "neither-region(above=${pyBool(above)},left=${pyBool(left)})"
                val rc = c.duplicate()
                rc.aspect = null
                rejected.add(Rejected(rc, why))
            }
        }
        val colsSorted = cols.sortedBy { it.x }.filter { it.h >= 18 && it.w >= 14 }
        val rowsSorted = rows.sortedBy { it.y }.filter { it.w >= 18 && it.h >= 14 }
        return Triple(colsSorted, rowsSorted, rejected)
    }

    fun unionBbox(items: List<Box>): Box? {
        if (items.isEmpty()) return null
        val x0 = items.minOf { it.x }
        val y0 = items.minOf { it.y }
        val x1 = items.maxOf { it.x + it.w - 1 }
        val y1 = items.maxOf { it.y + it.h - 1 }
        return Box(x0, y0, x1 - x0 + 1, y1 - y0 + 1, (x1 - x0 + 1) * (y1 - y0 + 1))
    }

    fun plausibleBoard(b: Box?, w: Int, h: Int): Boolean {
        if (b == null) return false
        if (b.x < 0 || b.y < 0 || b.x1 > w - 1 || b.y1 > h - 1) return false
        if (Math.abs(b.w - b.h) > maxOf(8.0, 0.04 * b.h)) return false
        if (b.w < 0.5 * minOf(w, h)) return false
        return true
    }

    fun lineRuns(score: DoubleArray, loIn: Int, hiIn: Int, thr: Double = 0.55, maxWidth: Int = 11): DoubleArray {
        val lo = maxOf(0, loIn)
        val hi = minOf(score.size - 1, hiIn)
        if (hi < lo) return DoubleArray(0)
        val seg = DoubleArray(hi - lo + 1) { score[lo + it] }
        val out = ArrayList<Double>()
        var start: Int? = null
        for (i in seg.indices) {
            val v = seg[i]
            if (v > thr && start == null) {
                start = i
            } else if (v <= thr && start != null) {
                val end = i
                val st = start
                if (end - st > 0 && end - st <= maxWidth) {
                    var num = 0.0
                    var den = 0.0
                    for (k in st until end) {
                        num += k.toDouble() * seg[k]
                        den += seg[k]
                    }
                    if (den != 0.0) out.add(num / den + lo)
                }
                start = null
            }
        }
        val st = start
        if (st != null) {
            val end = seg.size
            if (end - st > 0 && end - st <= maxWidth) {
                var num = 0.0
                var den = 0.0
                for (k in st until end) {
                    num += k.toDouble() * seg[k]
                    den += seg[k]
                }
                if (den != 0.0) out.add(num / den + lo)
            }
        }
        return out.toDoubleArray()
    }

    fun gridLines(img: Mat, board: Box): GridResult {
        val w = img.cols()
        val h = img.rows()
        val bytes = MatUtil.bytes(img)
        val bx = board.x; val by = board.y; val bx1 = board.x1; val by1 = board.y1
        val ya = maxOf(0, by + 20)
        val yb = minOf(h, by1 - 20)
        val xa = maxOf(0, bx + 20)
        val xb = minOf(w, bx1 - 20)
        if (yb <= ya || xb <= xa) {
            return GridResult(false, DoubleArray(0), DoubleArray(0), 0, 0, null, "board-too-small-for-grid-scan")
        }
        val vs = DoubleArray(w)
        val hs = DoubleArray(h)
        var p = 0
        for (y in 0 until h) {
            val inY = y >= ya && y < yb
            for (x in 0 until w) {
                val b = bytes[p].toInt() and 0xFF
                val g = bytes[p + 1].toInt() and 0xFF
                val r = bytes[p + 2].toInt() and 0xFF
                p += 3
                val brown = (r < 195) && (g < 175) && (b < 175) && ((r - g) >= 10) && ((g - b) >= 10)
                val red = (r > 200) && (g < 90) && (b < 90)
                val e = if (brown || red) 1.0 else 0.0
                if (inY) vs[x] += e
                if (x >= xa && x < xb) hs[y] += e
            }
        }
        val denV = (yb - ya).toDouble()
        val denH = (xb - xa).toDouble()
        for (x in 0 until w) vs[x] /= denV
        for (y in 0 until h) hs[y] /= denH
        val xs = lineRuns(vs, maxOf(0, bx - 25), minOf(w - 1, bx1 + 25))
        val ys = lineRuns(hs, maxOf(0, by - 25), minOf(h - 1, by1 + 25))
        val nx = xs.size
        val ny = ys.size
        val ok = (nx == ny && nx in 3..31)
        val n = if (ok) nx - 1 else null
        val err = if (ok) null else if (nx != ny) "line-count-inconsistent" else "line-count-out-of-range"
        return GridResult(ok, xs, ys, nx, ny, n, err)
    }

    data class PositionResult(
        val colBlock: Box?,
        val rowBlock: Box?,
        val checks: LinkedHashMap<String, Int>,
        val okPos: Boolean
    )

    fun positionChecks(cols: List<Box>, rows: List<Box>, board: Box): PositionResult {
        val colBlock = unionBbox(cols)
        val rowBlock = unionBbox(rows)
        val checks = LinkedHashMap<String, Int>()
        if (colBlock != null) {
            checks["col_left_minus_board_x0"] = colBlock.x - board.x
            checks["col_bottom_to_board_top"] = board.y - colBlock.y1
        }
        if (rowBlock != null) {
            checks["row_right_to_board_x0"] = board.x - rowBlock.x1
            checks["row_top_minus_board_y0"] = rowBlock.y - board.y
        }
        var okPos = true
        if (colBlock != null) {
            okPos = okPos && Math.abs(checks["col_left_minus_board_x0"]!! - OFF_COL_GAP) <= TOL_POS
            okPos = okPos && Math.abs(checks["col_bottom_to_board_top"]!! - OFF_COL_BOTTOM) <= TOL_POS
        }
        if (rowBlock != null) {
            okPos = okPos && Math.abs(checks["row_right_to_board_x0"]!! - OFF_ROW_GAP) <= TOL_POS
            okPos = okPos && Math.abs(checks["row_top_minus_board_y0"]!! - OFF_ROW_TOP) <= TOL_POS
        }
        return PositionResult(colBlock, rowBlock, checks, okPos)
    }

    class Trial(
        val board: Box,
        val cols: List<Box>,
        val rows: List<Box>,
        val rejected: List<Rejected>,
        val grid: GridResult,
        val n: Int?,
        val nGrid: Int?,
        val nPlates: Int?,
        val method: String?,
        val accepted: Boolean,
        val warnings: MutableList<String>,
        val colBlock: Box?,
        val rowBlock: Box?,
        val checks: LinkedHashMap<String, Int>,
        val okPos: Boolean
    ) {
        fun rank(): List<Comparable<*>> = listOf(
            if (accepted) 1 else 0,
            if (method == "grid+plates") 1 else 0,
            if (okPos) 1 else 0,
            if (n != null && cols.size == n && rows.size == n) 1 else 0,
            board.w * board.h,
            -Math.abs(board.w - board.h)
        )

        fun toJson(): JSONObject {
            val b = board.toJson(false)
            val g = JSONObject().put("ok", grid.ok).put("nx", grid.nx).put("ny", grid.ny)
            val p = JSONArray().put(cols.size).put(rows.size)
            val ws = JSONArray()
            warnings.forEach { ws.put(it) }
            return JSONObject()
                .put("source", board.source ?: JSONObject.NULL)
                .put("board", b)
                .put("n", n ?: JSONObject.NULL)
                .put("method", method ?: JSONObject.NULL)
                .put("accepted", accepted)
                .put("ok_pos", okPos)
                .put("grid", g)
                .put("plates", p)
                .put("warnings", ws)
        }
    }

    class LayoutResult(
        val ok: Boolean,
        val n: Int?,
        val error: String?,
        val note: String?,
        val imageW: Int,
        val imageH: Int,
        val board: Box?,
        val cellW: Double?,
        val cellH: Double?,
        val colBlock: Box?,
        val rowBlock: Box?,
        val colPlates: List<Box>,
        val rowPlates: List<Box>,
        val rejected: List<Rejected>,
        val checks: LinkedHashMap<String, Int>,
        val offsetOk: Boolean,
        val positionCheckRelaxed: Boolean,
        val capacityColLines: Int,
        val capacityRowDigits: Int,
        val grid: GridResult?,
        val method: String?,
        val nGrid: Int?,
        val nPlates: Int?,
        val warnings: List<String>,
        val trials: List<Trial>
    ) {
        private fun blockJson(b: Box?): Any {
            if (b == null) return JSONObject.NULL
            return JSONObject().put("x", b.x).put("y", b.y).put("w", b.w).put("h", b.h)
                .put("x1", b.x1).put("y1", b.y1)
        }

        private fun boardJson(): Any {
            val b = board ?: return JSONObject.NULL
            val o = JSONObject().put("x", b.x).put("y", b.y).put("w", b.w).put("h", b.h)
                .put("x1", b.x1).put("y1", b.y1).put("area", b.area)
            b.source?.let { o.put("source", it) }
            b.nHint?.let { o.put("n_hint", it) }
            return o
        }

        private fun bboxArray(items: List<Box>): JSONArray {
            val a = JSONArray()
            items.forEach { p ->
                a.put(JSONObject().put("x", p.x).put("y", p.y).put("w", p.w).put("h", p.h))
            }
            return a
        }

        fun toJson(): JSONObject {
            val o = JSONObject()
                .put("ok", ok)
                .put("error", error ?: JSONObject.NULL)
                .put("n", n ?: JSONObject.NULL)
                .put("board", boardJson())
                .put("cell", if (cellW != null && cellH != null)
                    JSONObject().put("w", cellW).put("h", cellH) else JSONObject.NULL)
                .put("col_block", blockJson(colBlock))
                .put("row_block", blockJson(rowBlock))
            val checksObj = JSONObject()
            checks.forEach { (k, v) -> checksObj.put(k, v) }
            o.put("checks", checksObj)
            o.put("offset_ok", offsetOk)
            o.put("position_check_relaxed", positionCheckRelaxed)
            o.put("capacity", JSONObject().put("col_lines", capacityColLines).put("row_digits", capacityRowDigits))
            o.put("rejected_count", rejected.size)
            o.put("plate_bboxes", JSONObject().put("col", bboxArray(colPlates)).put("row", bboxArray(rowPlates)))
            val nd = JSONObject()
                .put("method", method ?: JSONObject.NULL)
                .put("n", n ?: JSONObject.NULL)
                .put("n_grid", nGrid ?: JSONObject.NULL)
                .put("n_plates", nPlates ?: JSONObject.NULL)
                .put("grid_lines", JSONArray().put(grid?.nx ?: 0).put(grid?.ny ?: 0))
                .put("col_plates", colPlates.size)
                .put("row_plates", rowPlates.size)
            val wa = JSONArray()
            warnings.forEach { wa.put(it) }
            nd.put("warnings", wa)
            o.put("n_detection", nd)
            o.put("grid", grid?.toJson() ?: JSONObject.NULL)
            val ta = JSONArray()
            trials.forEach { ta.put(it.toJson()) }
            o.put("trials", ta)
            if (note != null) o.put("note", note)
            return o
        }
    }

    fun detectLayout(img: Mat, forceFallback: Boolean = false): LayoutResult {
        val h = img.rows()
        val w = img.cols()
        val pm = colorMask(img, PLATE_BGR, PLATE_TOL)
        val pc = Mat()
        val k3 = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        val plateC: List<Box>
        try {
            Imgproc.morphologyEx(pm, pc, Imgproc.MORPH_CLOSE, k3)
            plateC = components(pc, MIN_PLATE_AREA)
        } finally {
            pm.release(); pc.release(); k3.release()
        }

        val cands = ArrayList<Box>()
        if (!forceFallback) {
            val b = detectBoard(img)
            if (plausibleBoard(b, w, h)) cands.add(b!!)
        }
        val b2 = boardFromColsDynamic(plateC)
        if (b2 != null && plausibleBoard(b2, w, h) && cands.all {
                Math.abs(b2.x - it.x) > 2 || Math.abs(b2.y - it.y) > 2
            }) {
            cands.add(b2)
        }
        if (cands.isEmpty()) {
            return LayoutResult(
                ok = false, n = null, error = "board-not-plausible",
                note = "棋盘太小/不成方形/超出画面", imageW = w, imageH = h,
                board = null, cellW = null, cellH = null, colBlock = null, rowBlock = null,
                colPlates = emptyList(), rowPlates = emptyList(),
                rejected = plateC.map { Rejected(it.duplicate(), "no-valid-board") },
                checks = LinkedHashMap(), offsetOk = false, positionCheckRelaxed = false,
                capacityColLines = 0, capacityRowDigits = 0, grid = null,
                method = null, nGrid = null, nPlates = null,
                warnings = listOf("no-valid-board"), trials = emptyList()
            )
        }

        val trials = ArrayList<Trial>()
        for (c in cands) {
            val cls = classify(plateC, c)
            val cols = cls.first
            val rows = cls.second
            val rej = cls.third
            val g = gridLines(img, c)
            val nPlates = if (cols.size == rows.size && cols.size >= 2) cols.size else null
            val nGrid = if (g.ok) g.n else null
            val warnings = ArrayList<String>()
            var accepted = false
            var method: String? = null
            var n: Int? = null
            if (nGrid != null && nPlates != null) {
                if (nGrid == nPlates) {
                    n = nGrid; method = "grid+plates"; accepted = true
                } else {
                    warnings.add("grid-plate-count-mismatch: grid_n=$nGrid plates=${cols.size}+${rows.size}")
                }
            } else if (nPlates != null) {
                n = nPlates; method = "plate-consensus"; accepted = true
                warnings.add("grid-unconfirmed: fall back to plate-consensus")
            } else {
                warnings.add("board-size-unconfirmed: grid_ok=${pyBool(g.ok)} plates=${cols.size}+${rows.size}")
            }
            val pos = positionChecks(cols, rows, c)
            trials.add(Trial(c, cols, rows, rej, g, n, nGrid, nPlates, method, accepted, warnings,
                pos.colBlock, pos.rowBlock, pos.checks, pos.okPos))
        }

        var best = trials[0]
        var bestRank = best.rank()
        for (i in 1 until trials.size) {
            val t = trials[i]
            val r = t.rank()
            var better = false
            for (k in r.indices) {
                @Suppress("UNCHECKED_CAST")
                val cmp = (r[k] as Comparable<Any>).compareTo(bestRank[k] as Any)
                if (cmp != 0) { better = cmp > 0; break }
            }
            if (better) { best = t; bestRank = r }
        }

        val board = best.board
        val cols = best.cols
        val rows = best.rows
        val n = best.n
        var positionOk = best.okPos
        var positionRelaxed = false
        val extraWarnings = ArrayList<String>()
        if (!positionOk && best.accepted && best.method == "grid+plates" &&
            board.source == "derived-from-plates") {
            positionRelaxed = true
            positionOk = true
            extraWarnings.add("derived-board-position-offset-approx: grid+plates confirmed; fallback box is approximate")
        }
        val ok = best.accepted && positionOk && n != null && cols.size == n && rows.size == n
        val allWarnings = ArrayList<String>(best.warnings)
        allWarnings.addAll(extraWarnings)
        val cellW = if (n != null) board.w.toDouble() / n.toDouble() else null
        val cellH = if (n != null) board.h.toDouble() / n.toDouble() else null
        val colBlockForCap = best.colBlock
        val rowBlockForCap = best.rowBlock
        val capCol = if (n != null && colBlockForCap != null)
            pyRoundInt((colBlockForCap.h - 10).toDouble() / 30.0) else 0
        val capRow = if (n != null && rowBlockForCap != null)
            pyRoundInt((rowBlockForCap.w - 8).toDouble() / 20.0) else 0
        val err = when {
            !ok && n == null -> if (allWarnings.isNotEmpty()) allWarnings.joinToString("; ") else "board-size-unconfirmed"
            !best.accepted -> if (allWarnings.isNotEmpty()) allWarnings.joinToString("; ") else "layout-not-confirmed"
            !positionOk -> "position-offset-check-failed"
            else -> null
        }
        return LayoutResult(
            ok = ok, n = n, error = err, note = null, imageW = w, imageH = h,
            board = board, cellW = cellW, cellH = cellH,
            colBlock = best.colBlock, rowBlock = best.rowBlock,
            colPlates = cols, rowPlates = rows, rejected = best.rejected,
            checks = best.checks, offsetOk = best.okPos, positionCheckRelaxed = positionRelaxed,
            capacityColLines = capCol, capacityRowDigits = capRow,
            grid = best.grid, method = best.method, nGrid = best.nGrid, nPlates = best.nPlates,
            warnings = allWarnings, trials = trials
        )
    }
}
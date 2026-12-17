package com.habppygh.shuzhi.recognizer.coordinate

import org.json.JSONArray
import org.json.JSONObject

/**
 * S5：根据棋盘边界/网格线、行列数和唯一解答案矩阵计算格子中心坐标。
 *
 * 几何来源优先级：
 * 1) 识别结果中的 grid.xs / grid.ys（检测到的网格线，数量为 N+1，严格递增）；
 * 2) 退回到 board_bbox，按行列数均匀切分（附带 warning）。
 *
 * 坐标空间与识别截图一致：左上角为原点，单位为截图/屏幕像素。
 */
object CoordinateCalculator {
    const val SOURCE_DETECTED_GRID = "detected_grid"
    const val SOURCE_BBOX_ESTIMATE = "board_bbox_estimate"

    const val ERROR_INVALID_BOARD_SIZE = "invalid_board_size"
    const val ERROR_INVALID_SOLUTION_MATRIX = "invalid_solution_matrix"
    const val ERROR_INVALID_BOARD_GEOMETRY = "invalid_board_geometry"

    fun calculate(
        boardSize: Int,
        boardBbox: JSONObject?,
        grid: JSONObject?,
        solution: List<String>,
    ): CoordinateResult {
        if (boardSize <= 0) {
            throw CoordinateCalculationException(
                ERROR_INVALID_BOARD_SIZE,
                "board_size must be a positive integer, actual=$boardSize",
                "board_size",
            )
        }
        validateSolution(boardSize, solution)

        val detected = parseDetectedGrid(boardSize, grid)
        val source: String
        val xLines: List<Double>
        val yLines: List<Double>
        val warnings: MutableList<String> = ArrayList()
        if (detected != null) {
            source = SOURCE_DETECTED_GRID
            xLines = detected.first
            yLines = detected.second
        } else {
            val estimated = parseBboxEstimate(boardSize, boardBbox)
            source = SOURCE_BBOX_ESTIMATE
            xLines = estimated.first
            yLines = estimated.second
            warnings.add("grid detection unavailable or invalid; using board_bbox uniform estimate")
        }

        val cells = ArrayList<CoordinatePoint>(boardSize * boardSize)
        for (r in 0 until boardSize) {
            val cy = (yLines[r] + yLines[r + 1]) / 2.0
            for (c in 0 until boardSize) {
                val cx = (xLines[c] + xLines[c + 1]) / 2.0
                cells.add(
                    CoordinatePoint(
                        row = r,
                        col = c,
                        x = cx,
                        y = cy,
                        filled = solution[r][c] == '1',
                    )
                )
            }
        }

        val sepX = separatorLines(xLines, boardSize)
        val sepY = separatorLines(yLines, boardSize)
        return CoordinateResult(
            rows = boardSize,
            cols = boardSize,
            source = source,
            boardX = xLines.first(),
            boardY = yLines.first(),
            boardX1 = xLines.last(),
            boardY1 = yLines.last(),
            xLines = xLines,
            yLines = yLines,
            separatorX = sepX,
            separatorY = sepY,
            cells = cells,
            warnings = warnings,
        )
    }

    private fun validateSolution(boardSize: Int, solution: List<String>) {
        if (solution.size != boardSize) {
            throw CoordinateCalculationException(
                ERROR_INVALID_SOLUTION_MATRIX,
                "solution row count ${solution.size} != board_size $boardSize",
                "solver.solution",
            )
        }
        for (r in 0 until boardSize) {
            val line = solution[r]
            if (line.length != boardSize) {
                throw CoordinateCalculationException(
                    ERROR_INVALID_SOLUTION_MATRIX,
                    "solution row $r length ${line.length} != board_size $boardSize",
                    "solver.solution[$r]",
                )
            }
            for (c in 0 until boardSize) {
                val ch = line[c]
                if (ch != '0' && ch != '1') {
                    throw CoordinateCalculationException(
                        ERROR_INVALID_SOLUTION_MATRIX,
                        "solution[$r][$c] must be '0' or '1', actual='$ch'",
                        "solver.solution[$r][$c]",
                    )
                }
            }
        }
    }

    private fun parseDetectedGrid(boardSize: Int, grid: JSONObject?): Pair<List<Double>, List<Double>>? {
        if (grid == null || !grid.optBoolean("ok", false)) return null
        val xs = readStrictlyIncreasing(grid.optJSONArray("xs"), boardSize + 1) ?: return null
        val ys = readStrictlyIncreasing(grid.optJSONArray("ys"), boardSize + 1) ?: return null
        return Pair(xs, ys)
    }

    private fun readStrictlyIncreasing(arr: JSONArray?, expectedSize: Int): List<Double>? {
        if (arr == null || arr.length() != expectedSize) return null
        val out = ArrayList<Double>(expectedSize)
        for (i in 0 until expectedSize) {
            val v = parseFiniteDouble(arr.opt(i)) ?: return null
            if (out.isNotEmpty() && v <= out.last()) return null
            out.add(v)
        }
        return out
    }

    private fun parseBboxEstimate(boardSize: Int, bbox: JSONObject?): Pair<List<Double>, List<Double>> {
        if (bbox == null) {
            throw CoordinateCalculationException(
                ERROR_INVALID_BOARD_GEOMETRY,
                "board_bbox is missing and grid detection is unavailable",
                "board_bbox",
            )
        }
        val x = parseFiniteDouble(bbox.opt("x"))
        val y = parseFiniteDouble(bbox.opt("y"))
        val w = parseFiniteDouble(bbox.opt("w"))
        val h = parseFiniteDouble(bbox.opt("h"))
        val x1Raw = if (bbox.has("x1") && !bbox.isNull("x1")) parseFiniteDouble(bbox.opt("x1")) else null
        val y1Raw = if (bbox.has("y1") && !bbox.isNull("y1")) parseFiniteDouble(bbox.opt("y1")) else null
        val x1 = x1Raw ?: if (x != null && w != null) x + w else null
        val y1 = y1Raw ?: if (y != null && h != null) y + h else null
        if (x == null || y == null || x1 == null || y1 == null || x1 <= x || y1 <= y) {
            throw CoordinateCalculationException(
                ERROR_INVALID_BOARD_GEOMETRY,
                "board_bbox must provide finite x,y and positive x1/y1 (or x+w/y+h)",
                "board_bbox",
            )
        }
        val xs = ArrayList<Double>(boardSize + 1)
        val ys = ArrayList<Double>(boardSize + 1)
        for (i in 0..boardSize) {
            xs.add(x + (x1 - x) * i / boardSize)
            ys.add(y + (y1 - y) * i / boardSize)
        }
        return Pair(xs, ys)
    }

    private fun separatorLines(lines: List<Double>, n: Int): List<Double> {
        val out = ArrayList<Double>()
        for (i in 0..n) {
            if (i % 5 == 0 || i == n) out.add(lines[i])
        }
        return out
    }

    private fun parseFiniteDouble(value: Any?): Double? = when (value) {
        is Number -> {
            val d = value.toDouble()
            if (d.isFinite()) d else null
        }
        is String -> value.toDoubleOrNull()?.takeIf { it.isFinite() }
        else -> null
    }
}
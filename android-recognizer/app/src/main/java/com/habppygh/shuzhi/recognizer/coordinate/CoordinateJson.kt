package com.habppygh.shuzhi.recognizer.coordinate

import org.json.JSONArray
import org.json.JSONObject

/**
 * S5：把坐标结果序列化为响应 JSON 中的独立 `coordinates` 字段。
 */
object CoordinateJson {
    fun toJson(result: CoordinateResult): JSONObject {
        val json = JSONObject()
        json.put("status", "OK")
        json.put("rows", result.rows)
        json.put("cols", result.cols)
        json.put("coordinate_space", "image_pixels")
        json.put("origin", "top_left")
        json.put("source", result.source)

        val w = result.boardX1 - result.boardX
        val h = result.boardY1 - result.boardY
        val board = JSONObject()
        board.put("x", round3(result.boardX))
        board.put("y", round3(result.boardY))
        board.put("x1", round3(result.boardX1))
        board.put("y1", round3(result.boardY1))
        board.put("w", round3(w))
        board.put("h", round3(h))
        board.put("cell_w", round3(w / result.cols))
        board.put("cell_h", round3(h / result.rows))
        json.put("board", board)

        json.put("grid_lines", JSONObject()
            .put("x", doubleArray(result.xLines))
            .put("y", doubleArray(result.yLines)))
        json.put("separator_lines", JSONObject()
            .put("x", doubleArray(result.separatorX))
            .put("y", doubleArray(result.separatorY)))

        val cells = JSONArray()
        result.cells.forEach { cell ->
            cells.put(JSONObject()
                .put("row", cell.row)
                .put("col", cell.col)
                .put("x", round3(cell.x))
                .put("y", round3(cell.y))
                .put("filled", cell.filled))
        }
        json.put("cells", cells)

        val warnings = JSONArray()
        result.warnings.forEach { warnings.put(it) }
        json.put("warnings", warnings)
        return json
    }

    fun error(errorCode: String, errorMessage: String, errorPath: String): JSONObject {
        val json = JSONObject()
        json.put("status", "ERROR")
        json.put("rows", 0)
        json.put("cols", 0)
        json.put("coordinate_space", "image_pixels")
        json.put("origin", "top_left")
        json.put("source", "none")
        json.put("cells", JSONArray())
        val error = JSONObject()
        error.put("error_code", errorCode)
        error.put("error_message", errorMessage)
        error.put("error_path", errorPath)
        json.put("error", error)
        return json
    }

    private fun doubleArray(values: List<Double>): JSONArray {
        val arr = JSONArray()
        values.forEach { arr.put(round3(it)) }
        return arr
    }

    private fun round3(v: Double): Double {
        if (!v.isFinite()) return v
        return Math.round(v * 1000.0) / 1000.0
    }
}
package com.habppygh.shuzhi.recognizer.coordinate

import org.json.JSONArray
import org.json.JSONObject

/**
 * S5：识别 JSON + solver 唯一解 -> 独立 `coordinates` 字段。
 *
 * 安全边界：
 * - coordinates=true 时才会追加该字段；缺省/false 不改变响应；
 * - 只有识别 status == "success"、solver.status == "UNIQUE" 且 solver.validation 通过时才计算坐标；
 * - 不修改识别字段和 solver 字段；不生成任何点击动作。
 */
object CoordinateIntegration {
    const val ERROR_RECOGNITION_NOT_SUCCESS = "recognition_not_success"
    const val ERROR_SOLVER_MISSING = "solver_missing"
    const val ERROR_SOLVER_NOT_UNIQUE = "solver_not_unique"
    const val ERROR_SOLVER_VALIDATION_FAILED = "solver_validation_failed"
    const val ERROR_INVALID_SOLUTION_MATRIX = "invalid_solution_matrix"
    const val ERROR_INTERNAL = "coordinates_internal_error"

    fun attachIfRequested(response: JSONObject, coordinatesRequested: Boolean) {
        if (!coordinatesRequested) return
        val json = try {
            computeFromResponse(response)
        } catch (e: CoordinateCalculationException) {
            CoordinateJson.error(e.errorCode, e.message ?: e.errorCode, e.errorPath)
        } catch (t: Throwable) {
            CoordinateJson.error(
                ERROR_INTERNAL,
                "coordinate integration exception: ${t.javaClass.simpleName}: ${t.message ?: ""}",
                "coordinates",
            )
        }
        response.put("coordinates", json)
    }

    fun computeFromResponse(response: JSONObject): JSONObject {
        val recognitionStatus = response.optString("status", "")
        if (recognitionStatus != "success") {
            return CoordinateJson.error(
                ERROR_RECOGNITION_NOT_SUCCESS,
                "recognition status is '$recognitionStatus'; coordinates not computed",
                "status",
            )
        }

        val solver = response.optJSONObject("solver")
            ?: return CoordinateJson.error(
                ERROR_SOLVER_MISSING,
                "solver result is missing; request solve=true first",
                "solver",
            )
        val solverStatus = solver.optString("status", "")
        if (solverStatus != "UNIQUE") {
            return CoordinateJson.error(
                ERROR_SOLVER_NOT_UNIQUE,
                "solver status is '$solverStatus'; coordinates require UNIQUE",
                "solver.status",
            )
        }
        val validation = solver.optJSONObject("validation")
        val checked = validation?.optBoolean("checked", false) == true
        val rowOk = validation?.optBoolean("row_clues_match", false) == true
        val colOk = validation?.optBoolean("col_clues_match", false) == true
        if (!checked || !rowOk || !colOk) {
            return CoordinateJson.error(
                ERROR_SOLVER_VALIDATION_FAILED,
                "solver validation must be checked=true,row_clues_match=true,col_clues_match=true",
                "solver.validation",
            )
        }

        val boardSize = parsePositiveInt(response.opt("board_size"))
            ?: return CoordinateJson.error(
                CoordinateCalculator.ERROR_INVALID_BOARD_SIZE,
                "board_size is missing or not a positive integer",
                "board_size",
            )
        val solution = parseSolution(solver.optJSONArray("solution"), boardSize)
            ?: return CoordinateJson.error(
                ERROR_INVALID_SOLUTION_MATRIX,
                "solver.solution must be an array of $boardSize strings of length $boardSize with 0/1",
                "solver.solution",
            )

        val result = CoordinateCalculator.calculate(
            boardSize = boardSize,
            boardBbox = response.optJSONObject("board_bbox"),
            grid = response.optJSONObject("grid"),
            solution = solution,
        )
        return CoordinateJson.toJson(result)
    }

    private fun parseSolution(arr: JSONArray?, boardSize: Int): List<String>? {
        if (arr == null || arr.length() != boardSize) return null
        val out = ArrayList<String>(boardSize)
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            if (raw !is String || raw.length != boardSize) return null
            for (c in raw.indices) {
                if (raw[c] != '0' && raw[c] != '1') return null
            }
            out.add(raw)
        }
        return out
    }

    private fun parsePositiveInt(value: Any?): Int? = when (value) {
        is Int -> value.takeIf { it > 0 }
        is Long -> value.toInt().takeIf { it > 0 && value in 1..Int.MAX_VALUE }
        is Number -> {
            val d = value.toDouble()
            if (d.isFinite() && d == Math.floor(d) && d > 0 && d <= Int.MAX_VALUE) d.toInt() else null
        }
        else -> null
    }
}
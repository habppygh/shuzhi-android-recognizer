package com.habppygh.shuzhi.recognizer.solver

import org.json.JSONArray
import org.json.JSONObject

/**
 * S4：识别 JSON -> 求解器输入 -> 独立 solver 字段。
 *
 * 安全边界：
 * - 只有顶层识别 status == "success" 才调用 Solver；
 * - warning / error 不静默当成成功，直接返回结构化 solver 错误；
 * - 不修改识别器原有 status / error / board_size / row_clues / col_clues 等字段；
 * - 不进行点击、坐标转换或游戏流程操作。
 */
object SolverIntegration {
    const val ERROR_RECOGNITION_NOT_SUCCESS = "recognition_not_success"
    const val ERROR_INVALID_BOARD_SIZE = "invalid_board_size"
    const val ERROR_INVALID_CLUE_STRUCTURE = "invalid_clue_structure"

    /**
     * 仅当 solveRequested=true 时在响应中追加 `solver` 字段。
     * solve=false / 旧请求缺少 solve 字段时完全不调用 Solver，也不改变响应内容。
     */
    fun attachIfRequested(response: JSONObject, solveRequested: Boolean) {
        if (!solveRequested) return
        val solverJson = try {
            solveFromRecognition(response)
        } catch (t: Throwable) {
            val (rows, cols) = safeDimensions(response)
            SolverJson.integrationError(
                errorCode = SolverErrorCodes.INTERNAL_ERROR,
                errorMessage = "solver integration exception: ${t.javaClass.simpleName}: ${t.message ?: ""}",
                errorPath = "solver",
                rows = rows,
                cols = cols,
            )
        }
        response.put("solver", solverJson)
    }

    fun solveFromRecognition(
        response: JSONObject,
        budget: SolverBudget = SolverBudget(),
    ): JSONObject {
        val recognitionStatus = response.optString("status", "")
        val (safeRows, safeCols) = safeDimensions(response)
        if (recognitionStatus != "success") {
            return SolverJson.integrationError(
                errorCode = ERROR_RECOGNITION_NOT_SUCCESS,
                errorMessage = "recognition status is '$recognitionStatus'; solver not invoked",
                errorPath = "status",
                rows = safeRows,
                cols = safeCols,
            )
        }

        val boardSize = parseBoardSize(response) ?: return SolverJson.integrationError(
            errorCode = ERROR_INVALID_BOARD_SIZE,
            errorMessage = "board_size is missing or not a positive integer",
            errorPath = "board_size",
            rows = safeRows,
            cols = safeCols,
        )

        val rowClues = when (val parsed = parseClues(response, "row_clues")) {
            is ClueParseResult.Valid -> parsed.clues
            is ClueParseResult.Invalid -> return SolverJson.integrationError(
                errorCode = ERROR_INVALID_CLUE_STRUCTURE,
                errorMessage = parsed.message,
                errorPath = parsed.path,
                rows = boardSize,
                cols = boardSize,
            )
        }
        val colClues = when (val parsed = parseClues(response, "col_clues")) {
            is ClueParseResult.Valid -> parsed.clues
            is ClueParseResult.Invalid -> return SolverJson.integrationError(
                errorCode = ERROR_INVALID_CLUE_STRUCTURE,
                errorMessage = parsed.message,
                errorPath = parsed.path,
                rows = boardSize,
                cols = boardSize,
            )
        }

        // 当前识别器仅支持正方形棋盘：board_size 同时映射为 rows 与 cols。
        val input = SolverInput(
            rows = boardSize,
            cols = boardSize,
            rowClues = rowClues,
            colClues = colClues,
        )
        val output = NonogramSolveFacade.solve(input, budget)
        return SolverJson.toJson(output)
    }

    private sealed class ClueParseResult {
        data class Valid(val clues: List<List<Int>>) : ClueParseResult()
        data class Invalid(val message: String, val path: String) : ClueParseResult()
    }

    private fun parseClues(response: JSONObject, key: String): ClueParseResult {
        if (!response.has(key) || response.isNull(key)) {
            return ClueParseResult.Invalid("missing $key", key)
        }
        val raw = response.opt(key)
        if (raw !is JSONArray) {
            return ClueParseResult.Invalid(
                "$key must be an array of arrays, actual=${raw?.javaClass?.simpleName}",
                key,
            )
        }
        val clues = ArrayList<List<Int>>(raw.length())
        for (r in 0 until raw.length()) {
            val lineRaw = raw.opt(r)
            if (lineRaw !is JSONArray) {
                return ClueParseResult.Invalid(
                    "$key[$r] must be an array of integers",
                    "$key[$r]",
                )
            }
            val line = ArrayList<Int>(lineRaw.length())
            for (c in 0 until lineRaw.length()) {
                val value = parseStrictInt(lineRaw.opt(c))
                if (value == null) {
                    return ClueParseResult.Invalid(
                        "$key[$r][$c] must be an integer, actual=${lineRaw.opt(c)}",
                        "$key[$r][$c]",
                    )
                }
                line.add(value)
            }
            clues.add(line)
        }
        return ClueParseResult.Valid(clues)
    }

    private fun parseBoardSize(response: JSONObject): Int? {
        if (!response.has("board_size") || response.isNull("board_size")) return null
        val value = parseStrictInt(response.opt("board_size")) ?: return null
        return if (value > 0) value else null
    }

    private fun parseStrictInt(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        is Number -> {
            val d = value.toDouble()
            if (!d.isFinite() || d != Math.floor(d) || d < Int.MIN_VALUE || d > Int.MAX_VALUE) {
                null
            } else {
                d.toInt()
            }
        }
        else -> null
    }

    private fun safeDimensions(response: JSONObject): Pair<Int, Int> {
        val size = parseBoardSize(response) ?: return Pair(0, 0)
        return Pair(size, size)
    }
}
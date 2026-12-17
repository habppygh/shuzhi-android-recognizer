package com.habppygh.shuzhi.recognizer.solver

import org.json.JSONArray
import org.json.JSONObject

/**
 * S4：把 Solver 结果序列化为识别 JSON 响应中的独立 `solver` 字段。
 *
 * 字段设计：
 *   status / rows / cols / solution / filled_cells / sample_solutions /
 *   validation { checked, row_clues_match, col_clues_match, errors } /
 *   stats { elapsed_ms, nodes, propagation_rounds, solutions_found, max_depth, limit_reached } /
 *   error (null 或 { error_code, error_message, error_path })
 *
 * 本类只做序列化，不改变顶层识别字段。
 */
object SolverJson {
    fun toJson(output: SolveOutput): JSONObject {
        val json = JSONObject()
        json.put("status", output.status.name)
        json.put("rows", output.rows)
        json.put("cols", output.cols)

        val solutionJson = JSONArray()
        output.solution?.forEach { line -> solutionJson.put(line) }
        json.put("solution", if (output.solution == null) JSONObject.NULL else solutionJson)

        val filledCellsJson = JSONArray()
        output.filledCells.forEach { cell ->
            filledCellsJson.put(JSONObject().put("row", cell.row).put("col", cell.col))
        }
        json.put("filled_cells", filledCellsJson)

        val sampleSolutionsJson = JSONArray()
        output.sampleSolutions.forEach { sample ->
            val sampleJson = JSONArray()
            sample.forEach { line -> sampleJson.put(line) }
            sampleSolutionsJson.put(sampleJson)
        }
        json.put("sample_solutions", sampleSolutionsJson)

        val validationJson = JSONObject()
        validationJson.put("checked", output.validation.checked)
        validationJson.put(
            "row_clues_match",
            if (output.validation.rowCluesMatch == null) JSONObject.NULL else output.validation.rowCluesMatch,
        )
        validationJson.put(
            "col_clues_match",
            if (output.validation.colCluesMatch == null) JSONObject.NULL else output.validation.colCluesMatch,
        )
        val validationErrorsJson = JSONArray()
        output.validation.errors.forEach { validationErrorsJson.put(it) }
        validationJson.put("errors", validationErrorsJson)
        json.put("validation", validationJson)

        val statsJson = JSONObject()
        statsJson.put("elapsed_ms", output.stats.elapsedMs)
        statsJson.put("nodes", output.stats.nodes)
        statsJson.put("propagation_rounds", output.stats.propagationRounds)
        statsJson.put("solutions_found", output.stats.solutionsFound)
        statsJson.put("max_depth", output.stats.maxDepth)
        statsJson.put("limit_reached", output.stats.limitReached)
        json.put("stats", statsJson)

        if (output.status == SolveStatus.ERROR || output.errorCode != null) {
            val errorJson = JSONObject()
            errorJson.put("error_code", output.errorCode ?: SolverErrorCodes.INTERNAL_ERROR)
            errorJson.put("error_message", output.errorMessage ?: "internal solver error")
            errorJson.put("error_path", output.errorPath ?: "solver")
            json.put("error", errorJson)
        } else {
            json.put("error", JSONObject.NULL)
        }
        return json
    }

    /** 识别失败、线索结构非法或求解前转换失败时的结构化 Solver 错误。 */
    fun integrationError(
        errorCode: String,
        errorMessage: String,
        errorPath: String,
        rows: Int = 0,
        cols: Int = 0,
    ): JSONObject = toJson(
        SolveOutput(
            status = SolveStatus.ERROR,
            rows = rows,
            cols = cols,
            validation = ValidationResult.notChecked(listOf(errorMessage)),
            stats = SolverStats(),
            errorCode = errorCode,
            errorMessage = errorMessage,
            errorPath = errorPath,
        ),
    )
}
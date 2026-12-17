package com.habppygh.shuzhi.recognizer.solver

/**
 * 严格校验 SolverInput。
 *
 * 线索合法性公式：
 *   sum(clue) + max(0, clueCount - 1) <= lineLength
 * 其中 clueCount 是该行/列线索数字的数量（不是棋盘尺寸）。
 */
internal sealed class InputValidationResult {
    data class Valid(val input: SolverInput) : InputValidationResult()
    data class Invalid(
        val errorCode: String,
        val errorMessage: String,
        val errorPath: String,
    ) : InputValidationResult()
}

internal object SolverInputValidator {
    const val MAX_DIMENSION = 64

    fun validate(input: SolverInput): InputValidationResult {
        if (input.rows !in 1..MAX_DIMENSION) {
            return invalid(
                "rows must be in 1..$MAX_DIMENSION, got ${input.rows}",
                "rows",
            )
        }
        if (input.cols !in 1..MAX_DIMENSION) {
            return invalid(
                "cols must be in 1..$MAX_DIMENSION, got ${input.cols}",
                "cols",
            )
        }
        if (input.rowClues.size != input.rows) {
            return invalid(
                "row_clues length ${input.rowClues.size} != rows ${input.rows}",
                "row_clues",
            )
        }
        if (input.colClues.size != input.cols) {
            return invalid(
                "col_clues length ${input.colClues.size} != cols ${input.cols}",
                "col_clues",
            )
        }

        for (r in 0 until input.rows) {
            val clueResult = validateClueLine(
                clues = input.rowClues[r],
                lineLength = input.cols,
                pathPrefix = "row_clues[$r]",
            )
            if (clueResult != null) return clueResult
        }
        for (c in 0 until input.cols) {
            val clueResult = validateClueLine(
                clues = input.colClues[c],
                lineLength = input.rows,
                pathPrefix = "col_clues[$c]",
            )
            if (clueResult != null) return clueResult
        }
        return InputValidationResult.Valid(input)
    }

    private fun validateClueLine(
        clues: List<Int>,
        lineLength: Int,
        pathPrefix: String,
    ): InputValidationResult.Invalid? {
        var sum = 0L
        for (i in clues.indices) {
            val value = clues[i]
            if (value <= 0) {
                return invalid(
                    "clue values must be positive integers, got $value at $pathPrefix[$i]",
                    "$pathPrefix[$i]",
                )
            }
            if (value > lineLength) {
                return invalid(
                    "clue $value exceeds line length $lineLength at $pathPrefix[$i]",
                    "$pathPrefix[$i]",
                )
            }
            sum += value.toLong()
        }
        if (clues.isNotEmpty()) {
            val required = sum + (clues.size - 1).toLong()
            if (required > lineLength.toLong()) {
                return invalid(
                    "clues $clues need at least $required cells, but line length is $lineLength",
                    pathPrefix,
                )
            }
        }
        return null
    }

    private fun invalid(message: String, path: String): InputValidationResult.Invalid =
        InputValidationResult.Invalid(
            errorCode = SolverErrorCodes.INVALID_INPUT,
            errorMessage = message,
            errorPath = path,
        )
}
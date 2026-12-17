package com.habppygh.shuzhi.recognizer.solver

/**
 * S2/S3 纯 Kotlin 黑白数织求解器公共数据模型。
 * 本包不依赖 Android / OpenCV / Auto.js / 网络，可在 JVM 单元测试直接调用。
 */

enum class SolveStatus {
    UNIQUE,
    MULTIPLE,
    UNSOLVABLE,
    ERROR,
}

data class Cell(
    val row: Int,
    val col: Int,
)

data class SolverInput(
    val rows: Int,
    val cols: Int,
    val rowClues: List<List<Int>>,
    val colClues: List<List<Int>>,
)

data class SolverBudget(
    val maxSolutions: Int = 2,
    val maxNodes: Int = 200_000,
    val timeoutMs: Long = 3_000L,
    val maxDepth: Int = 512,
)

data class SolverStats(
    val elapsedMs: Long = 0L,
    val nodes: Int = 0,
    val propagationRounds: Int = 0,
    val solutionsFound: Int = 0,
    val maxDepth: Int = 0,
    val limitReached: Boolean = false,
)

data class ValidationResult(
    val checked: Boolean,
    val rowCluesMatch: Boolean?,
    val colCluesMatch: Boolean?,
    val errors: List<String>,
) {
    companion object {
        fun notChecked(errors: List<String> = emptyList()): ValidationResult =
            ValidationResult(
                checked = false,
                rowCluesMatch = null,
                colCluesMatch = null,
                errors = errors,
            )
    }
}

data class SolveOutput(
    val status: SolveStatus,
    val rows: Int,
    val cols: Int,
    val solution: List<String>? = null,
    val filledCells: List<Cell> = emptyList(),
    val sampleSolutions: List<List<String>> = emptyList(),
    val validation: ValidationResult = ValidationResult.notChecked(),
    val stats: SolverStats = SolverStats(),
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val errorPath: String? = null,
)

object SolverErrorCodes {
    const val INVALID_INPUT = "invalid_input"
    const val INVALID_BUDGET = "invalid_budget"
    const val SOLVER_LIMIT_REACHED = "solver_limit_reached"
    const val VALIDATION_FAILED = "validation_failed"
    const val INTERNAL_ERROR = "internal_error"
}

/** 计数/权重上限，避免搜索启发式中的乘法/加法溢出。 */
internal const val WAYS_CAP: Long = 1_000_000_000L

internal fun satAddWays(a: Long, b: Long): Long {
    if (a >= WAYS_CAP || b >= WAYS_CAP) return WAYS_CAP
    val sum = a + b
    return if (sum >= WAYS_CAP) WAYS_CAP else sum
}

internal fun satMulWays(a: Long, b: Long): Long {
    if (a <= 0L || b <= 0L) return 0L
    if (a >= WAYS_CAP || b >= WAYS_CAP) return WAYS_CAP
    return if (a > WAYS_CAP / b) WAYS_CAP else a * b
}
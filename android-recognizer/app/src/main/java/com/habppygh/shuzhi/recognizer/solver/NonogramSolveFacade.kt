package com.habppygh.shuzhi.recognizer.solver

/**
 * 纯 Kotlin Solver 对外门面。
 *
 * 调用者可见状态：UNIQUE / MULTIPLE / UNSOLVABLE / ERROR。
 * 只有搜索完整结束、未触发预算限制、恰好 1 个解且独立答案校验通过时才返回 UNIQUE。
 */
object NonogramSolveFacade {
    fun solve(
        input: SolverInput,
        budget: SolverBudget = SolverBudget(),
    ): SolveOutput = solveInternal(input, budget, System::nanoTime)

    /** 供 JVM 单测注入虚拟时钟，验证“找到第一个解后超时也不能返回 UNIQUE”。 */
    internal fun solveWithClock(
        input: SolverInput,
        budget: SolverBudget,
        timeSourceNanos: () -> Long,
    ): SolveOutput = solveInternal(input, budget, timeSourceNanos)

    private fun solveInternal(
        input: SolverInput,
        budget: SolverBudget,
        timeSourceNanos: () -> Long,
    ): SolveOutput {
        val startNanos = timeSourceNanos()

        fun elapsedMs(): Long {
            val diff = timeSourceNanos() - startNanos
            return if (diff <= 0L) 0L else diff / 1_000_000L
        }

        val budgetError = validateBudget(budget)
        if (budgetError != null) {
            return errorOutput(
                input = input,
                errorCode = SolverErrorCodes.INVALID_BUDGET,
                errorMessage = budgetError,
                errorPath = "budget",
                stats = SolverStats(elapsedMs = elapsedMs()),
            )
        }

        when (val validation = SolverInputValidator.validate(input)) {
            is InputValidationResult.Invalid -> return errorOutput(
                input = input,
                errorCode = validation.errorCode,
                errorMessage = validation.errorMessage,
                errorPath = validation.errorPath,
                stats = SolverStats(elapsedMs = elapsedMs()),
            )
            is InputValidationResult.Valid -> {
                // 继续求解
            }
        }

        val rowClues = Array(input.rows) { input.rowClues[it].toIntArray() }
        val colClues = Array(input.cols) { input.colClues[it].toIntArray() }
        val initialGrid = IntArray(input.rows * input.cols) { UNKNOWN }

        val searchSolver = SearchSolver(
            rows = input.rows,
            cols = input.cols,
            rowClues = rowClues,
            colClues = colClues,
            timeSourceNanos = timeSourceNanos,
        )
        val search = searchSolver.solve(initialGrid, budget)
        val totalElapsedMs = elapsedMs()
        val stats = search.stats.copy(
            elapsedMs = totalElapsedMs,
            solutionsFound = search.stats.solutionsFound,
        )

        return when (search.status) {
            SolveStatus.ERROR -> errorOutput(
                input = input,
                errorCode = search.errorCode ?: SolverErrorCodes.INTERNAL_ERROR,
                errorMessage = search.errorMessage ?: "internal solver error",
                errorPath = search.errorPath,
                stats = stats,
            )

            SolveStatus.UNSOLVABLE -> SolveOutput(
                status = SolveStatus.UNSOLVABLE,
                rows = input.rows,
                cols = input.cols,
                validation = ValidationResult.notChecked(listOf("no-solution")),
                stats = stats,
            )

            SolveStatus.UNIQUE -> {
                val grid = search.solutions.singleOrNull()
                if (grid == null) {
                    return errorOutput(
                        input = input,
                        errorCode = SolverErrorCodes.INTERNAL_ERROR,
                        errorMessage = "unique status without exactly one solution grid",
                        errorPath = "solution",
                        stats = stats,
                    )
                }
                val validation = SolutionValidator.validate(input, grid)
                if (!validation.checked || validation.rowCluesMatch != true || validation.colCluesMatch != true) {
                    return errorOutput(
                        input = input,
                        errorCode = SolverErrorCodes.VALIDATION_FAILED,
                        errorMessage = "solution failed independent clue validation: " +
                            validation.errors.joinToString("; "),
                        errorPath = validation.firstLocator(),
                        validation = validation,
                        stats = stats,
                    )
                }
                SolveOutput(
                    status = SolveStatus.UNIQUE,
                    rows = input.rows,
                    cols = input.cols,
                    solution = SolutionValidator.toSolutionStrings(grid, input.rows, input.cols),
                    filledCells = SolutionValidator.toFilledCells(grid, input.rows, input.cols),
                    validation = validation,
                    stats = stats,
                )
            }

            SolveStatus.MULTIPLE -> {
                val sampleGrids = search.solutions.take(2)
                if (sampleGrids.size < 2) {
                    return errorOutput(
                        input = input,
                        errorCode = SolverErrorCodes.INTERNAL_ERROR,
                        errorMessage = "multiple status requires at least two distinct solutions",
                        errorPath = "solution",
                        stats = stats,
                    )
                }
                val errors = mutableListOf<String>()
                var rowsMatch = true
                var colsMatch = true
                for (i in sampleGrids.indices) {
                    val validation = SolutionValidator.validate(input, sampleGrids[i])
                    if (!validation.checked || validation.rowCluesMatch != true || validation.colCluesMatch != true) {
                        if (validation.rowCluesMatch != true) rowsMatch = false
                        if (validation.colCluesMatch != true) colsMatch = false
                        errors.addAll(validation.errors.map { "sample[$i]: $it" })
                    }
                }
                val combinedValidation = ValidationResult(
                    checked = true,
                    rowCluesMatch = rowsMatch,
                    colCluesMatch = colsMatch,
                    errors = errors,
                )
                if (!rowsMatch || !colsMatch) {
                    return errorOutput(
                        input = input,
                        errorCode = SolverErrorCodes.VALIDATION_FAILED,
                        errorMessage = "sample multiple solutions failed independent clue validation",
                        errorPath = validationPath(errors),
                        validation = combinedValidation,
                        stats = stats,
                    )
                }
                SolveOutput(
                    status = SolveStatus.MULTIPLE,
                    rows = input.rows,
                    cols = input.cols,
                    solution = null,
                    filledCells = emptyList(),
                    sampleSolutions = sampleGrids.map {
                        SolutionValidator.toSolutionStrings(it, input.rows, input.cols)
                    },
                    validation = combinedValidation.copy(errors = emptyList()),
                    stats = stats,
                )
            }
        }
    }

    private fun validateBudget(budget: SolverBudget): String? {
        if (budget.maxSolutions < 2) {
            return "maxSolutions must be >= 2 to distinguish unique from multiple, got ${budget.maxSolutions}"
        }
        if (budget.maxNodes < 1) return "maxNodes must be >= 1, got ${budget.maxNodes}"
        if (budget.timeoutMs < 1L) return "timeoutMs must be >= 1, got ${budget.timeoutMs}"
        if (budget.maxDepth < 1) return "maxDepth must be >= 1, got ${budget.maxDepth}"
        return null
    }

    private fun errorOutput(
        input: SolverInput,
        errorCode: String,
        errorMessage: String,
        errorPath: String?,
        stats: SolverStats,
        validation: ValidationResult = ValidationResult.notChecked(),
    ): SolveOutput = SolveOutput(
        status = SolveStatus.ERROR,
        rows = input.rows,
        cols = input.cols,
        solution = null,
        filledCells = emptyList(),
        sampleSolutions = emptyList(),
        validation = validation,
        stats = stats,
        errorCode = errorCode,
        errorMessage = errorMessage,
        errorPath = errorPath,
    )

    private fun validationPath(errors: List<String>): String =
        errors.firstOrNull()?.substringBefore(":")?.takeIf { it.isNotBlank() } ?: "validation"

    private fun ValidationResult.firstLocator(): String {
        val raw = errors.firstOrNull() ?: return "validation"
        val withoutSample = raw.substringAfter("]: ", raw)
        return withoutSample.substringBefore(":").takeIf { it.isNotBlank() } ?: "validation"
    }

    private const val UNKNOWN = -1
}
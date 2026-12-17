package com.habppygh.shuzhi.recognizer.solver

/**
 * 独立答案校验器：只依赖最终 0/1 答案矩阵与原始线索，不复用求解器的强制格/传播状态。
 * 任何一行或一列线索重算不一致都会记录可定位错误，调用方不得将其作为 UNIQUE 返回。
 */
internal object SolutionValidator {
    fun validate(input: SolverInput, grid: IntArray): ValidationResult {
        val rows = input.rows
        val cols = input.cols
        val errors = mutableListOf<String>()

        if (grid.size != rows * cols) {
            return ValidationResult(
                checked = true,
                rowCluesMatch = false,
                colCluesMatch = false,
                errors = listOf("grid_size: expected ${rows * cols}, actual ${grid.size}"),
            )
        }

        var gridValuesValid = true
        for (i in grid.indices) {
            val v = grid[i]
            if (v != EMPTY && v != FILLED) {
                gridValuesValid = false
                val r = i / cols
                val c = i % cols
                errors.add("cell[$r][$c]: expected 0 or 1, actual $v")
            }
        }
        if (!gridValuesValid) {
            return ValidationResult(
                checked = true,
                rowCluesMatch = false,
                colCluesMatch = false,
                errors = errors,
            )
        }

        var rowCluesMatch = true
        for (r in 0 until rows) {
            val rowValues = IntArray(cols) { c -> grid[r * cols + c] }
            val actual = computeLineClues(rowValues)
            val expected = input.rowClues[r]
            if (actual != expected) {
                rowCluesMatch = false
                errors.add("row_clues[$r]: expected=$expected actual=$actual")
            }
        }

        var colCluesMatch = true
        for (c in 0 until cols) {
            val colValues = IntArray(rows) { r -> grid[r * cols + c] }
            val actual = computeLineClues(colValues)
            val expected = input.colClues[c]
            if (actual != expected) {
                colCluesMatch = false
                errors.add("col_clues[$c]: expected=$expected actual=$actual")
            }
        }

        return ValidationResult(
            checked = true,
            rowCluesMatch = rowCluesMatch,
            colCluesMatch = colCluesMatch,
            errors = errors,
        )
    }

    fun computeLineClues(values: IntArray): List<Int> {
        val result = ArrayList<Int>()
        var run = 0
        for (v in values) {
            if (v == FILLED) {
                run++
            } else if (run > 0) {
                result.add(run)
                run = 0
            }
        }
        if (run > 0) result.add(run)
        return result
    }

    fun toSolutionStrings(grid: IntArray, rows: Int, cols: Int): List<String> =
        List(rows) { r ->
            buildString(cols) {
                for (c in 0 until cols) {
                    append(if (grid[r * cols + c] == FILLED) '1' else '0')
                }
            }
        }

    fun toFilledCells(grid: IntArray, rows: Int, cols: Int): List<Cell> {
        val cells = ArrayList<Cell>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (grid[r * cols + c] == FILLED) cells.add(Cell(r, c))
            }
        }
        return cells
    }

    private const val EMPTY = 0
    private const val FILLED = 1
}
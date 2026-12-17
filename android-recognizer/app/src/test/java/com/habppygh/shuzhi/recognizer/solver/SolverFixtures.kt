package com.habppygh.shuzhi.recognizer.solver

/**
 * S2/S3 测试夹具。真实关卡线索来自已通过识别验证的 10x10 / 15x15 截图结果；
 * 期望答案由第三方开源探针交叉核对后写入测试，仅用于断言，不参与求解。
 */
internal object SolverFixtures {
    val real10x10RowClues: List<List<Int>> = listOf(
        listOf(1, 1),
        listOf(2, 2),
        listOf(2, 2, 3),
        listOf(3, 4),
        listOf(9),
        listOf(6),
        listOf(7),
        listOf(2),
        listOf(10),
        listOf(4, 4),
    )
    val real10x10ColClues: List<List<Int>> = listOf(
        listOf(3, 3),
        listOf(3, 3),
        listOf(1, 4, 2),
        listOf(2, 3, 2),
        listOf(2, 3, 1),
        listOf(1, 4, 2),
        listOf(6, 2),
        listOf(6, 2),
        listOf(3, 1, 2),
        listOf(1),
    )
    val real10x10Expected: List<String> = listOf(
        "0010010000",
        "0001101100",
        "1101101110",
        "1110011110",
        "1111111110",
        "0011111100",
        "0011111110",
        "1100000000",
        "1111111111",
        "1111011110",
    )

    val real15x15Level35RowClues: List<List<Int>> = listOf(
        listOf(5, 2),
        listOf(1, 1, 3),
        listOf(7, 1),
        listOf(1, 1, 1, 1, 3),
        listOf(1, 1, 1, 1, 7),
        listOf(1, 1, 1, 1, 3),
        listOf(1, 1, 1, 1, 4),
        listOf(1, 1, 1, 1, 3),
        listOf(1, 1, 1, 1, 2),
        listOf(6),
        listOf(4, 8),
        listOf(3, 9),
        listOf(1, 1, 7),
        listOf(1, 1),
        listOf(1, 7),
    )
    val real15x15Level35ColClues: List<List<Int>> = listOf(
        listOf(8),
        listOf(3, 2),
        listOf(1, 10),
        listOf(1, 1, 4),
        listOf(1, 10),
        listOf(3, 1),
        listOf(7, 4),
        listOf(2),
        listOf(1, 5),
        listOf(3, 3, 1),
        listOf(3, 3, 1),
        listOf(5, 3, 1),
        listOf(1, 1, 2, 3, 1),
        listOf(2, 1, 3, 3, 1),
        listOf(2, 1, 3, 3, 1),
    )
    val real15x15Level35Expected: List<String> = listOf(
        "011111000000011",
        "010001000000111",
        "111111100001000",
        "101010100111000",
        "101010101111111",
        "101010100111000",
        "101010100001111",
        "101010100000111",
        "101010100000011",
        "111111000000000",
        "011110011111111",
        "001110111111111",
        "000100101111111",
        "000000101000000",
        "000000101111111",
    )

    val example3x4 = SolverInput(
        rows = 3,
        cols = 4,
        rowClues = listOf(listOf(2), listOf(1, 1), listOf(3)),
        colClues = listOf(listOf(1), listOf(3), listOf(1), listOf(2)),
    )
    val example3x4Expected = listOf("1100", "0101", "0111")

    val multiple2x2 = SolverInput(
        rows = 2,
        cols = 2,
        rowClues = listOf(listOf(1), listOf(1)),
        colClues = listOf(listOf(1), listOf(1)),
    )

    val unsolvable2x2 = SolverInput(
        rows = 2,
        cols = 2,
        rowClues = listOf(listOf(2), emptyList()),
        colClues = listOf(emptyList(), listOf(2)),
    )

    val allEmpty2x2 = SolverInput(
        rows = 2,
        cols = 2,
        rowClues = listOf(emptyList(), emptyList()),
        colClues = listOf(emptyList(), emptyList()),
    )

    val allFilled2x2 = SolverInput(
        rows = 2,
        cols = 2,
        rowClues = listOf(listOf(2), listOf(2)),
        colClues = listOf(listOf(2), listOf(2)),
    )

    val extreme1x20 = SolverInput(
        rows = 1,
        cols = 20,
        rowClues = listOf(listOf(20)),
        colClues = List(20) { listOf(1) },
    )

    /** 4x4 唯一解，需要搜索分支；错误分支会触发矛盾剪枝。 */
    val backtracking4x4 = SolverInput(
        rows = 4,
        cols = 4,
        rowClues = listOf(listOf(1, 1), listOf(2), emptyList(), emptyList()),
        colClues = listOf(listOf(1), listOf(1), listOf(1), listOf(1)),
    )
    val backtracking4x4Expected = listOf("1001", "0110", "0000", "0000")

    /** 5x5 唯一解，需要更深一层回溯。 */
    val depth5x5 = SolverInput(
        rows = 5,
        cols = 5,
        rowClues = listOf(listOf(1), listOf(4), listOf(3), listOf(3), listOf(1)),
        colClues = listOf(listOf(1, 1), listOf(2, 1), listOf(3), listOf(3), listOf(1)),
    )
    val depth5x5Expected = listOf("01000", "11110", "00111", "01110", "10000")

    /** 非正方形 3x5 唯一解。 */
    val nonSquare3x5 = SolverInput(
        rows = 3,
        cols = 5,
        rowClues = listOf(listOf(5), listOf(1), emptyList()),
        colClues = listOf(listOf(1), listOf(1), listOf(2), listOf(1), listOf(1)),
    )
    val nonSquare3x5Expected = listOf("11111", "00100", "00000")

    val candidateHeavy20x20 = SolverInput(
        rows = 20,
        cols = 20,
        rowClues = List(20) { listOf(1) },
        colClues = List(20) { listOf(1) },
    )

    fun solutionSetOf(samples: List<List<String>>): Set<List<String>> = samples.toSet()

    fun filledCellCount(solution: List<String>): Int = solution.sumOf { row -> row.count { it == '1' } }

    fun gridFromSolution(solution: List<String>, rows: Int, cols: Int): IntArray {
        val grid = IntArray(rows * cols)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                grid[r * cols + c] = if (solution[r][c] == '1') 1 else 0
            }
        }
        return grid
    }
}
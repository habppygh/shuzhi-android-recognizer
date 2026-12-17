package com.habppygh.shuzhi.recognizer.solver

import java.util.ArrayDeque

internal data class SearchResult(
    val status: SolveStatus,
    val solutions: List<IntArray>,
    val stats: SolverStats,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val errorPath: String? = null,
)

/**
 * 迭代式 DFS（显式栈，避免 JVM 递归过深）+ 行列传播。
 *
 * 不变量：
 * - 分支内传播发现矛盾只剪掉该分支，绝不直接判定整个谜题无解。
 * - 只有完整搜索结束且恰好 1 个不同解时才可能是 UNIQUE。
 * - 找到 2 个不同解立即返回 MULTIPLE。
 * - 节点/时间/深度预算耗尽时返回 ERROR(solver_limit_reached)，即使已找到 1 个解也不返回 UNIQUE。
 */
internal class SearchSolver(
    private val rows: Int,
    private val cols: Int,
    private val rowClues: Array<IntArray>,
    private val colClues: Array<IntArray>,
    private val timeSourceNanos: () -> Long = System::nanoTime,
) {
    private data class Node(
        val grid: IntArray,
        val depth: Int,
    )

    private data class BranchChoice(
        val flatIndex: Int,
        val preferFilledFirst: Boolean,
    )

    fun solve(initialGrid: IntArray, budget: SolverBudget): SearchResult {
        val startNanos = timeSourceNanos()
        val engine = PropagationEngine(rows, cols, rowClues, colClues)
        val stack = ArrayDeque<Node>()
        stack.addLast(Node(initialGrid.copyOf(), 0))

        val solutions = ArrayList<IntArray>()
        val seenSolutions = HashSet<String>()
        var nodes = 0
        var maxDepth = 0
        var propagationRounds = 0
        var limitReached = false

        fun elapsedMs(): Long {
            val diff = timeSourceNanos() - startNanos
            return if (diff <= 0L) 0L else diff / 1_000_000L
        }

        while (stack.isNotEmpty()) {
            if (nodes >= budget.maxNodes || elapsedMs() >= budget.timeoutMs) {
                limitReached = true
                break
            }

            val node = stack.removeLast()
            if (node.depth > budget.maxDepth) {
                limitReached = true
                break
            }
            nodes++
            if (node.depth > maxDepth) maxDepth = node.depth

            val prop = engine.propagate(node.grid)
            propagationRounds += prop.rounds
            if (!prop.valid) {
                // 分支内矛盾：只剪掉当前分支；根节点矛盾则在搜索结束后按 0 个解判 UNSOLVABLE。
                continue
            }

            if (prop.solvedAll) {
                val key = buildString(rows * cols) {
                    for (v in node.grid) append(if (v == FILLED) '1' else '0')
                }
                if (seenSolutions.add(key)) {
                    solutions.add(node.grid.copyOf())
                    if (solutions.size >= 2) break
                }
                continue
            }

            val branch = chooseBranch(node.grid, prop)
            if (branch == null) {
                val stats = SolverStats(
                    elapsedMs = elapsedMs(),
                    nodes = nodes,
                    propagationRounds = propagationRounds,
                    solutionsFound = solutions.size,
                    maxDepth = maxDepth,
                    limitReached = false,
                )
                return SearchResult(
                    status = SolveStatus.ERROR,
                    solutions = emptyList(),
                    stats = stats,
                    errorCode = SolverErrorCodes.INTERNAL_ERROR,
                    errorMessage = "unsolved board has no branchable unknown cell",
                    errorPath = null,
                )
            }

            val nextDepth = node.depth + 1
            if (nextDepth > budget.maxDepth) {
                limitReached = true
                break
            }

            val firstValue = if (branch.preferFilledFirst) FILLED else EMPTY
            val secondValue = if (branch.preferFilledFirst) EMPTY else FILLED
            val secondGrid = node.grid.copyOf().also { it[branch.flatIndex] = secondValue }
            val firstGrid = node.grid.copyOf().also { it[branch.flatIndex] = firstValue }
            // LIFO：先压入第二选择，保证优先分支先被处理。
            stack.addLast(Node(secondGrid, nextDepth))
            stack.addLast(Node(firstGrid, nextDepth))
        }

        val finalElapsedMs = elapsedMs()
        if (solutions.size < 2 && finalElapsedMs >= budget.timeoutMs) {
            limitReached = true
        }

        val stats = SolverStats(
            elapsedMs = finalElapsedMs,
            nodes = nodes,
            propagationRounds = propagationRounds,
            solutionsFound = solutions.size,
            maxDepth = maxDepth,
            limitReached = limitReached,
        )

        if (limitReached) {
            return SearchResult(
                status = SolveStatus.ERROR,
                solutions = emptyList(),
                stats = stats,
                errorCode = SolverErrorCodes.SOLVER_LIMIT_REACHED,
                errorMessage = "search budget reached before uniqueness could be proven " +
                    "(nodes=$nodes, elapsedMs=$finalElapsedMs, solutionsFound=${solutions.size})",
                errorPath = "budget",
            )
        }

        return when (solutions.size) {
            0 -> SearchResult(
                status = SolveStatus.UNSOLVABLE,
                solutions = emptyList(),
                stats = stats,
            )
            1 -> SearchResult(
                status = SolveStatus.UNIQUE,
                solutions = solutions,
                stats = stats,
            )
            else -> SearchResult(
                status = SolveStatus.MULTIPLE,
                solutions = solutions.take(2),
                stats = stats.copy(solutionsFound = 2),
            )
        }
    }

    private fun chooseBranch(
        grid: IntArray,
        prop: PropagationResult,
    ): BranchChoice? {
        val rowAnalyses = prop.rowAnalyses ?: return null
        val colAnalyses = prop.colAnalyses ?: return null
        var bestFlatIndex = -1
        var bestMinScore = Long.MAX_VALUE
        var bestTotalScore = Long.MAX_VALUE
        var bestPreferFilledFirst = true

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val flat = r * cols + c
                if (grid[flat] != UNKNOWN) continue
                val rowAnalysis = rowAnalyses[r]
                val colAnalysis = colAnalyses[c]
                if (!rowAnalysis.valid || !colAnalysis.valid) return null

                val filledScore = satMulWays(rowAnalysis.filledWays[c], colAnalysis.filledWays[r])
                val emptyScore = satMulWays(rowAnalysis.emptyWays[c], colAnalysis.emptyWays[r])
                val minScore = minOf(filledScore, emptyScore)
                val totalScore = satAddWays(filledScore, emptyScore)

                if (minScore < bestMinScore ||
                    (minScore == bestMinScore && totalScore < bestTotalScore)
                ) {
                    bestFlatIndex = flat
                    bestMinScore = minScore
                    bestTotalScore = totalScore
                    bestPreferFilledFirst = filledScore <= emptyScore
                }
            }
        }
        if (bestFlatIndex < 0) return null
        return BranchChoice(bestFlatIndex, bestPreferFilledFirst)
    }

    companion object {
        private const val UNKNOWN = -1
        private const val EMPTY = 0
        private const val FILLED = 1
    }
}
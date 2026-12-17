package com.habppygh.shuzhi.recognizer.solver

import java.util.ArrayDeque

internal data class PropagationResult(
    val valid: Boolean,
    val solvedAll: Boolean,
    val unknownCount: Int,
    val rounds: Int,
    val rowAnalyses: Array<LineAnalysis>?,
    val colAnalyses: Array<LineAnalysis>?,
)

/**
 * 行列约束传播：不断用单行 DP 强制格更新棋盘，直到不再产生新确定格或发现矛盾。
 * 这里发现矛盾只表示当前棋盘/当前搜索分支不成立；是否“整个谜题无解”由 SearchSolver
 * 在完整搜索结束后判断。
 */
internal class PropagationEngine(
    private val rows: Int,
    private val cols: Int,
    private val rowClues: Array<IntArray>,
    private val colClues: Array<IntArray>,
) {
    fun propagate(grid: IntArray): PropagationResult {
        val totalLines = rows + cols
        val rowAnalyses = Array(rows) { placeholderAnalysis(cols) }
        val colAnalyses = Array(cols) { placeholderAnalysis(rows) }

        val queue = ArrayDeque<Int>(totalLines)
        val inQueue = BooleanArray(totalLines)
        for (lineId in 0 until totalLines) {
            queue.addLast(lineId)
            inQueue[lineId] = true
        }

        var unknownCount = 0
        for (value in grid) {
            if (value == UNKNOWN) unknownCount++
        }

        var rounds = 0
        while (queue.isNotEmpty()) {
            rounds++
            val waveSize = queue.size
            var processed = 0
            while (processed < waveSize) {
                processed++
                val lineId = queue.removeFirst()
                inQueue[lineId] = false

                val isRow = lineId < rows
                val index = if (isRow) lineId else lineId - rows
                val length = if (isRow) cols else rows
                val clues = if (isRow) rowClues[index] else colClues[index]
                val lineState = IntArray(length) { pos ->
                    if (isRow) grid[index * cols + pos] else grid[pos * cols + index]
                }
                val analysis = LineSolver.analyze(length, clues, lineState)
                if (isRow) {
                    rowAnalyses[index] = analysis
                } else {
                    colAnalyses[index] = analysis
                }
                if (!analysis.valid) {
                    return PropagationResult(
                        valid = false,
                        solvedAll = false,
                        unknownCount = unknownCount,
                        rounds = rounds,
                        rowAnalyses = null,
                        colAnalyses = null,
                    )
                }

                for (pos in 0 until length) {
                    val forcedValue = analysis.forced[pos]
                    if (forcedValue == UNKNOWN) continue
                    val r = if (isRow) index else pos
                    val c = if (isRow) pos else index
                    val flat = r * cols + c
                    val current = grid[flat]
                    if (current == UNKNOWN) {
                        grid[flat] = forcedValue
                        unknownCount--
                        enqueueLine(r, true, queue, inQueue)
                        enqueueLine(c, false, queue, inQueue)
                    } else if (current != forcedValue) {
                        return PropagationResult(
                            valid = false,
                            solvedAll = false,
                            unknownCount = unknownCount,
                            rounds = rounds,
                            rowAnalyses = null,
                            colAnalyses = null,
                        )
                    }
                }
            }

            // 当前 wave 内新确定的格子可能改变行/列，继续通过队列传播
            // （ArrayDeque 在 wave 内新增的线会在下一 wave 处理；在本 wave 后半段仍会被处理）。
            // 无额外操作。
        }

        return PropagationResult(
            valid = true,
            solvedAll = unknownCount == 0,
            unknownCount = unknownCount,
            rounds = rounds,
            rowAnalyses = rowAnalyses,
            colAnalyses = colAnalyses,
        )
    }

    private fun enqueueLine(
        index: Int,
        isRow: Boolean,
        queue: ArrayDeque<Int>,
        inQueue: BooleanArray,
    ) {
        val lineId = if (isRow) index else rows + index
        if (!inQueue[lineId]) {
            inQueue[lineId] = true
            queue.addLast(lineId)
        }
    }

    private fun placeholderAnalysis(length: Int): LineAnalysis = LineAnalysis(
        valid = false,
        forced = IntArray(length) { UNKNOWN },
        filledWays = LongArray(length),
        emptyWays = LongArray(length),
    )

    companion object {
        const val UNKNOWN = -1
        const val EMPTY = 0
        const val FILLED = 1
    }
}
package com.habppygh.shuzhi.recognizer.solver

/**
 * 单行/单列约束求解器（纯 DP，不枚举完整候选模式）。
 *
 * 状态格：(pos, k) 表示前 pos 个格子已经确定，接下来需要放置第 k 个及后续黑块，
 * 且 pos 位置允许直接开始下一个黑块（前一个格子是白格或处于行首）。
 *
 * 两类转移：
 *  1. 放白格：state[pos] 允许白色 -> (pos + 1, k)
 *  2. 放第 k 个黑块：检查块内非已知白格、块后分隔格（若未到行尾）非已知黑格，
 *     消耗黑块与分隔白格 -> (pos + blockLen (+ 1), k + 1)
 *
 * 通过前向可达性与后向可行性的乘积得到每个格子“可黑/可白”的合法完成数量，
 * 从而同时得到强制格、矛盾判定以及供 DFS 启发式使用的权重。
 */
internal data class LineAnalysis(
    val valid: Boolean,
    /** 长度与线等长；值为 -1=未知/不强制，0=强制白，1=强制黑。 */
    val forced: IntArray,
    /** 每条合法完成路径中该格为黑的路径数（饱和到 WAYS_CAP）。 */
    val filledWays: LongArray,
    /** 每条合法完成路径中该格为白的路径数（饱和到 WAYS_CAP）。 */
    val emptyWays: LongArray,
)

internal object LineSolver {
    private const val UNKNOWN = -1
    private const val EMPTY = 0
    private const val FILLED = 1

    fun analyze(
        length: Int,
        clues: IntArray,
        state: IntArray,
    ): LineAnalysis {
        if (length <= 0 || state.size != length) return invalidAnalysis(maxOf(length, 0))
        val kCount = clues.size
        val stride = kCount + 1
        val stateCount = (length + 1) * stride

        fun idx(pos: Int, k: Int): Int = pos * stride + k

        val forward = LongArray(stateCount)
        val backward = LongArray(stateCount)
        forward[idx(0, 0)] = 1L

        // 前向可达路径数
        for (pos in 0 until length) {
            for (k in 0..kCount) {
                val ways = forward[idx(pos, k)]
                if (ways == 0L) continue
                if (state[pos] != FILLED) {
                    val target = idx(pos + 1, k)
                    forward[target] = satAddWays(forward[target], ways)
                }
                if (k < kCount) {
                    val blockLen = clues[k]
                    val end = pos + blockLen
                    if (canPlaceBlock(state, pos, blockLen, length)) {
                        val nextPos = if (end < length) end + 1 else length
                        val target = idx(nextPos, k + 1)
                        forward[target] = satAddWays(forward[target], ways)
                    }
                }
            }
        }

        // 后向可行完成路径数
        backward[idx(length, kCount)] = 1L
        for (pos in length - 1 downTo 0) {
            for (k in 0..kCount) {
                var total = 0L
                if (state[pos] != FILLED) {
                    total = satAddWays(total, backward[idx(pos + 1, k)])
                }
                if (k < kCount) {
                    val blockLen = clues[k]
                    val end = pos + blockLen
                    if (canPlaceBlock(state, pos, blockLen, length)) {
                        val nextPos = if (end < length) end + 1 else length
                        total = satAddWays(total, backward[idx(nextPos, k + 1)])
                    }
                }
                backward[idx(pos, k)] = total
            }
        }

        val totalWays = backward[idx(0, 0)]
        if (totalWays == 0L) return invalidAnalysis(length)

        val filledWays = LongArray(length)
        val emptyWays = LongArray(length)
        for (pos in 0 until length) {
            for (k in 0..kCount) {
                val prefixWays = forward[idx(pos, k)]
                if (prefixWays == 0L) continue
                if (state[pos] != FILLED) {
                    val suffixWays = backward[idx(pos + 1, k)]
                    if (suffixWays > 0L) {
                        emptyWays[pos] = satAddWays(emptyWays[pos], satMulWays(prefixWays, suffixWays))
                    }
                }
                if (k < kCount) {
                    val blockLen = clues[k]
                    val end = pos + blockLen
                    if (canPlaceBlock(state, pos, blockLen, length)) {
                        val nextPos = if (end < length) end + 1 else length
                        val suffixWays = backward[idx(nextPos, k + 1)]
                        if (suffixWays > 0L) {
                            val contribution = satMulWays(prefixWays, suffixWays)
                            for (i in pos until end) {
                                filledWays[i] = satAddWays(filledWays[i], contribution)
                            }
                            if (end < length) {
                                emptyWays[end] = satAddWays(emptyWays[end], contribution)
                            }
                        }
                    }
                }
            }
        }

        val forced = IntArray(length)
        for (i in 0 until length) {
            val f = filledWays[i]
            val e = emptyWays[i]
            if (f == 0L && e == 0L) return invalidAnalysis(length)
            forced[i] = when {
                e == 0L -> FILLED
                f == 0L -> EMPTY
                else -> UNKNOWN
            }
        }
        return LineAnalysis(
            valid = true,
            forced = forced,
            filledWays = filledWays,
            emptyWays = emptyWays,
        )
    }

    private fun canPlaceBlock(
        state: IntArray,
        start: Int,
        blockLen: Int,
        length: Int,
    ): Boolean {
        val end = start + blockLen
        if (blockLen <= 0 || start < 0 || end > length) return false
        for (i in start until end) {
            if (state[i] == EMPTY) return false
        }
        // 块后需要至少一个白格作为分隔（若块未到行尾）
        return end >= length || state[end] != FILLED
    }

    private fun invalidAnalysis(length: Int): LineAnalysis = LineAnalysis(
        valid = false,
        forced = IntArray(length) { UNKNOWN },
        filledWays = LongArray(length),
        emptyWays = LongArray(length),
    )
}
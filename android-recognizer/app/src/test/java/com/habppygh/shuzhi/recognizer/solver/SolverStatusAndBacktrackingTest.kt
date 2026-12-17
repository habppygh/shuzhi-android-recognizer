package com.habppygh.shuzhi.recognizer.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverStatusAndBacktrackingTest {
    @Test
    fun `T04 unsolvable 2x2 returns unsolvable not error`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.unsolvable2x2)
        assertEquals(SolveStatus.UNSOLVABLE, output.status)
        assertNull(output.solution)
        assertTrue(output.filledCells.isEmpty())
        assertEquals(false, output.validation.checked)
        assertNull(output.validation.rowCluesMatch)
        assertNull(output.validation.colCluesMatch)
        assertTrue(output.validation.errors.contains("no-solution"))
        assertFalse(output.stats.limitReached)
        assertEquals(0, output.stats.solutionsFound)
        assertNull(output.errorCode)
    }

    @Test
    fun `T05 multiple 2x2 returns both distinct solutions with validation`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.multiple2x2)
        assertEquals(SolveStatus.MULTIPLE, output.status)
        assertNull(output.solution)
        assertTrue(output.filledCells.isEmpty())
        assertEquals(2, output.sampleSolutions.size)
        assertEquals(
            setOf(listOf("10", "01"), listOf("01", "10")),
            SolverFixtures.solutionSetOf(output.sampleSolutions),
        )
        assertEquals(true, output.validation.checked)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
        assertTrue(output.validation.errors.isEmpty())
        assertEquals(2, output.stats.solutionsFound)
        assertFalse(output.stats.limitReached)
        assertNull(output.errorCode)
    }

    @Test
    fun `T09 4x4 backtracking unique puzzle handles branch contradiction`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.backtracking4x4)
        println(
            "PERF T09a 4x4 backtracking status=${output.status} elapsedMs=${output.stats.elapsedMs} " +
                "nodes=${output.stats.nodes} depth=${output.stats.maxDepth}",
        )
        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(SolverFixtures.backtracking4x4Expected, output.solution)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
        assertTrue("expected search branching beyond root propagation", output.stats.nodes > 1)
        assertTrue("expected search depth >= 1", output.stats.maxDepth >= 1)
        assertFalse(output.stats.limitReached)

        val deeper = NonogramSolveFacade.solve(SolverFixtures.depth5x5)
        println(
            "PERF T09b 5x5 deeper status=${deeper.status} elapsedMs=${deeper.stats.elapsedMs} " +
                "nodes=${deeper.stats.nodes} depth=${deeper.stats.maxDepth}",
        )
        assertEquals(SolveStatus.UNIQUE, deeper.status)
        assertEquals(SolverFixtures.depth5x5Expected, deeper.solution)
        assertTrue(deeper.stats.nodes > 1)
        assertTrue(deeper.stats.maxDepth >= 1)
    }

    @Test
    fun `T11 node budget exhaustion never returns unique`() {
        val output = NonogramSolveFacade.solve(
            SolverFixtures.multiple2x2,
            SolverBudget(maxNodes = 1, timeoutMs = 3_000L, maxDepth = 512),
        )
        assertEquals(SolveStatus.ERROR, output.status)
        assertEquals(SolverErrorCodes.SOLVER_LIMIT_REACHED, output.errorCode)
        assertNull(output.solution)
        assertTrue(output.stats.limitReached)
        assertEquals(false, output.validation.checked)
        assertNotNull(output.errorMessage)
    }

    @Test
    fun `T11 fake clock timeout after first solution returns error not unique`() {
        var tickNanos = 0L
        val fakeClock: () -> Long = {
            val current = tickNanos
            tickNanos += 10_000_000L // 每次读取时钟前进 10ms
            current
        }
        // 2x2 多解：节点1传播未解；节点2分支得到第1个解；随后节点3前触发超时。
        // 调用顺序（SearchSolver 从自身 start 起算）：
        // facade start=0ms -> solver start=10ms -> node1 check=20ms(diff=10) -> node2 check=30ms(diff=20)
        // -> node2 得到第1个解 -> node3 check=40ms(diff=30) >= 25ms => limitReached。
        val output = NonogramSolveFacade.solveWithClock(
            SolverFixtures.multiple2x2,
            SolverBudget(maxNodes = 200_000, timeoutMs = 25L, maxDepth = 512),
            fakeClock,
        )
        println(
            "PERF T11 timeout status=${output.status} errorCode=${output.errorCode} " +
                "solutionsFound=${output.stats.solutionsFound} limitReached=${output.stats.limitReached}",
        )
        assertEquals(SolveStatus.ERROR, output.status)
        assertEquals(SolverErrorCodes.SOLVER_LIMIT_REACHED, output.errorCode)
        assertNull(output.solution)
        assertTrue(output.stats.limitReached)
        assertEquals(1, output.stats.solutionsFound)
        assertTrue(output.errorMessage!!.contains("solutionsFound=1"))
    }

    @Test
    fun `T12 depth limit exhaustion never returns unique`() {
        // 20x20 全 1 线索需要连续分支（depth 至少 2）；maxDepth=1 时必须在继续分支前报预算错误。
        val output = NonogramSolveFacade.solve(
            SolverFixtures.candidateHeavy20x20,
            SolverBudget(maxNodes = 200_000, timeoutMs = 3_000L, maxDepth = 1),
        )
        println(
            "PERF T12 depthLimit status=${output.status} errorCode=${output.errorCode} " +
                "nodes=${output.stats.nodes} depth=${output.stats.maxDepth}",
        )
        assertEquals(SolveStatus.ERROR, output.status)
        assertEquals(SolverErrorCodes.SOLVER_LIMIT_REACHED, output.errorCode)
        assertNull(output.solution)
        assertTrue(output.stats.limitReached)
    }

    @Test
    fun `T12 candidate heavy 20x20 all ones finds two solutions within budget`() {
        val start = System.nanoTime()
        val output = NonogramSolveFacade.solve(SolverFixtures.candidateHeavy20x20)
        val measuredMs = (System.nanoTime() - start) / 1_000_000L
        println(
            "PERF T12 20x20 candidates status=${output.status} measuredMs=$measuredMs " +
                "elapsedMs=${output.stats.elapsedMs} nodes=${output.stats.nodes} " +
                "rounds=${output.stats.propagationRounds} solutionsFound=${output.stats.solutionsFound}",
        )
        assertEquals(SolveStatus.MULTIPLE, output.status)
        assertEquals(2, output.sampleSolutions.size)
        assertEquals(2, output.stats.solutionsFound)
        assertFalse(output.stats.limitReached)
        assertTrue(output.validation.rowCluesMatch == true)
        assertTrue(output.validation.colCluesMatch == true)
        assertTrue("expected under 3000ms, got ${measuredMs}ms", measuredMs < 3_000L)
    }

    @Test
    fun `T12 line solver handles high candidate count hint pattern`() {
        val analysis = LineSolver.analyze(
            length = 20,
            clues = intArrayOf(2, 2, 2, 2),
            state = IntArray(20) { -1 },
        )
        assertTrue(analysis.valid)
        // 线索 [2,2,2,2] 在长度20下合法摆放很多（独立探针计数为715种），任何单格都不应被强制。
        assertTrue(analysis.forced.all { it == -1 })
        assertTrue(analysis.filledWays.all { it > 0L })
        assertTrue(analysis.emptyWays.all { it > 0L })

        val conflict = LineSolver.analyze(
            length = 4,
            clues = intArrayOf(4),
            state = intArrayOf(0, -1, -1, -1),
        )
        assertFalse(conflict.valid)
    }
}
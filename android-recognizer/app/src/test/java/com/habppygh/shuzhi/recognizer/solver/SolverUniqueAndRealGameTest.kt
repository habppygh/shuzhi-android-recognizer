package com.habppygh.shuzhi.recognizer.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverUniqueAndRealGameTest {
    @Test
    fun `T01 3x4 example returns unique and validates clues`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.example3x4)
        println("PERF T01 status=${output.status} elapsedMs=${output.stats.elapsedMs} nodes=${output.stats.nodes}")

        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(SolverFixtures.example3x4Expected, output.solution)
        assertTrue(output.validation.checked)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
        assertTrue(output.validation.errors.isEmpty())
        assertEquals(
            listOf(
                Cell(0, 0), Cell(0, 1),
                Cell(1, 1), Cell(1, 3),
                Cell(2, 1), Cell(2, 2), Cell(2, 3),
            ),
            output.filledCells,
        )
        assertEquals(1, output.stats.solutionsFound)
        assertFalse(output.stats.limitReached)
        assertEquals(null, output.errorCode)
    }

    @Test
    fun `T02 real 10x10 golden clues return unique expected solution`() {
        val input = SolverInput(
            rows = 10,
            cols = 10,
            rowClues = SolverFixtures.real10x10RowClues,
            colClues = SolverFixtures.real10x10ColClues,
        )
        val output = NonogramSolveFacade.solve(input)
        println(
            "PERF T02 10x10 status=${output.status} elapsedMs=${output.stats.elapsedMs} " +
                "nodes=${output.stats.nodes} rounds=${output.stats.propagationRounds}",
        )

        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(SolverFixtures.real10x10Expected, output.solution)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
        assertTrue(output.validation.errors.isEmpty())
        assertEquals(
            SolverFixtures.filledCellCount(SolverFixtures.real10x10Expected),
            output.filledCells.size,
        )
        assertFalse(output.stats.limitReached)
    }

    @Test
    fun `T03 real 15x15 level 35 clues return unique expected solution`() {
        val input = SolverInput(
            rows = 15,
            cols = 15,
            rowClues = SolverFixtures.real15x15Level35RowClues,
            colClues = SolverFixtures.real15x15Level35ColClues,
        )
        val output = NonogramSolveFacade.solve(input)
        println(
            "PERF T03 15x15 status=${output.status} elapsedMs=${output.stats.elapsedMs} " +
                "nodes=${output.stats.nodes} rounds=${output.stats.propagationRounds}",
        )

        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(SolverFixtures.real15x15Level35Expected, output.solution)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
        assertTrue(output.validation.errors.isEmpty())
        assertEquals(
            SolverFixtures.filledCellCount(SolverFixtures.real15x15Level35Expected),
            output.filledCells.size,
        )
        assertFalse(output.stats.limitReached)
    }

    @Test
    fun `T06 all empty 2x2 returns unique empty board`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.allEmpty2x2)
        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(listOf("00", "00"), output.solution)
        assertTrue(output.filledCells.isEmpty())
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
    }

    @Test
    fun `T07 all filled 2x2 returns unique full board`() {
        val output = NonogramSolveFacade.solve(SolverFixtures.allFilled2x2)
        assertEquals(SolveStatus.UNIQUE, output.status)
        assertEquals(listOf("11", "11"), output.solution)
        assertEquals(4, output.filledCells.size)
        assertEquals(true, output.validation.rowCluesMatch)
        assertEquals(true, output.validation.colCluesMatch)
    }

    @Test
    fun `T08 non square 3x5 unique and extreme 1x20 unique`() {
        val nonSquare = NonogramSolveFacade.solve(SolverFixtures.nonSquare3x5)
        assertEquals(SolveStatus.UNIQUE, nonSquare.status)
        assertEquals(3, nonSquare.rows)
        assertEquals(5, nonSquare.cols)
        assertEquals(SolverFixtures.nonSquare3x5Expected, nonSquare.solution)
        assertEquals(true, nonSquare.validation.rowCluesMatch)
        assertEquals(true, nonSquare.validation.colCluesMatch)

        val extreme = NonogramSolveFacade.solve(SolverFixtures.extreme1x20)
        assertEquals(SolveStatus.UNIQUE, extreme.status)
        assertEquals(1, extreme.rows)
        assertEquals(20, extreme.cols)
        assertEquals(listOf("1".repeat(20)), extreme.solution)
        assertEquals(20, extreme.filledCells.size)
        assertTrue(extreme.filledCells.all { it.row == 0 })
        assertEquals(true, extreme.validation.rowCluesMatch)
        assertEquals(true, extreme.validation.colCluesMatch)
    }

    @Test
    fun `T13 repeated solving of real 15x15 is stable`() {
        val input = SolverInput(
            rows = 15,
            cols = 15,
            rowClues = SolverFixtures.real15x15Level35RowClues,
            colClues = SolverFixtures.real15x15Level35ColClues,
        )
        val durationsMs = ArrayList<Long>()
        var baseline: SolveOutput? = null
        val repeatCount = 20
        for (i in 0 until repeatCount) {
            val start = System.nanoTime()
            val output = NonogramSolveFacade.solve(input)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000L
            durationsMs.add(elapsedMs)
            assertEquals("run=$i status", SolveStatus.UNIQUE, output.status)
            assertEquals("run=$i solution", SolverFixtures.real15x15Level35Expected, output.solution)
            assertEquals("run=$i validation", true, output.validation.rowCluesMatch)
            assertEquals("run=$i validation", true, output.validation.colCluesMatch)
            if (baseline == null) {
                baseline = output
            } else {
                assertEquals("run=$i solution stable", baseline.solution, output.solution)
                assertEquals("run=$i filled stable", baseline.filledCells, output.filledCells)
                assertEquals("run=$i validation stable", baseline.validation, output.validation)
                assertEquals("run=$i status stable", baseline.status, output.status)
            }
        }
        println(
            "PERF T13 repeat=$repeatCount minMs=${durationsMs.minOrNull()} " +
                "maxMs=${durationsMs.maxOrNull()} avgMs=${durationsMs.average()} allMs=$durationsMs",
        )
        assertNotNull(baseline)
        assertTrue(durationsMs.all { it < 3_000L })
    }
}
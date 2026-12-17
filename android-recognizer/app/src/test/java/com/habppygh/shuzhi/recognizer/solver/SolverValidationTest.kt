package com.habppygh.shuzhi.recognizer.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverValidationTest {
    @Test
    fun `T10 invalid inputs return error with locatable path`() {
        val cases = listOf(
            Triple(
                SolverInput(0, 2, emptyList(), listOf(emptyList(), emptyList())),
                "rows",
                "rows must",
            ),
            Triple(
                SolverInput(2, 2, listOf(listOf(1)), listOf(emptyList(), emptyList())),
                "row_clues",
                "row_clues length",
            ),
            Triple(
                SolverInput(2, 2, listOf(emptyList(), emptyList()), listOf(emptyList())),
                "col_clues",
                "col_clues length",
            ),
            Triple(
                SolverInput(2, 2, listOf(listOf(0), emptyList()), listOf(emptyList(), emptyList())),
                "row_clues[0][0]",
                "positive",
            ),
            Triple(
                SolverInput(2, 2, listOf(listOf(3), emptyList()), listOf(emptyList(), emptyList())),
                "row_clues[0][0]",
                "exceeds line length",
            ),
            Triple(
                SolverInput(3, 4, listOf(listOf(2, 2), emptyList(), emptyList()), List(4) { emptyList() }),
                "row_clues[0]",
                "line length is 4",
            ),
            Triple(
                SolverInput(4, 3, List(4) { emptyList() }, listOf(listOf(2, 2), emptyList(), emptyList())),
                "col_clues[0]",
                "line length is 4",
            ),
            Triple(
                SolverInput(3, 4, List(3) { emptyList() }, listOf(listOf(2, 2), emptyList(), emptyList(), emptyList())),
                "col_clues[0]",
                "line length is 3",
            ),
        )
        for ((input, expectedPath, expectedMessagePart) in cases) {
            val output = NonogramSolveFacade.solve(input)
            assertEquals("status for path=$expectedPath", SolveStatus.ERROR, output.status)
            assertEquals(SolverErrorCodes.INVALID_INPUT, output.errorCode)
            assertEquals("errorPath for path=$expectedPath", expectedPath, output.errorPath)
            assertNotNull(output.errorMessage)
            assertTrue(
                "message=${output.errorMessage} should contain $expectedMessagePart",
                output.errorMessage!!.contains(expectedMessagePart),
            )
            assertNull(output.solution)
            assertFalse(output.validation.checked)
        }
    }

    @Test
    fun `T10 clue length formula uses clueCount not board dimension`() {
        // 长度4，线索[2,1]：sum=3, clueCount=2 => 3 + (2-1) = 4 <= 4，合法（不能因为棋盘是4而按clueCount=4算）。
        val validBoundary = SolverInput(
            rows = 4,
            cols = 4,
            rowClues = listOf(listOf(2, 1), emptyList(), emptyList(), emptyList()),
            colClues = listOf(listOf(1), listOf(1), emptyList(), listOf(1)),
        )
        val validResult = SolverInputValidator.validate(validBoundary)
        assertTrue("expected Valid, got $validResult", validResult is InputValidationResult.Valid)

        // 长度3，线索[2,1]：sum=3 + 1 = 4 > 3，非法。
        val invalidLength = SolverInput(
            rows = 2,
            cols = 3,
            rowClues = listOf(listOf(2, 1), emptyList()),
            colClues = listOf(listOf(1), listOf(1), listOf(1)),
        )
        val invalidOutput = NonogramSolveFacade.solve(invalidLength)
        assertEquals(SolveStatus.ERROR, invalidOutput.status)
        assertEquals(SolverErrorCodes.INVALID_INPUT, invalidOutput.errorCode)
        assertEquals("row_clues[0]", invalidOutput.errorPath)
        assertTrue(invalidOutput.errorMessage!!.contains("need at least 4 cells"))
        assertTrue(invalidOutput.errorMessage!!.contains("line length is 3"))
    }

    @Test
    fun `T10 invalid budget returns error`() {
        val output = NonogramSolveFacade.solve(
            SolverFixtures.example3x4,
            SolverBudget(maxSolutions = 1),
        )
        assertEquals(SolveStatus.ERROR, output.status)
        assertEquals(SolverErrorCodes.INVALID_BUDGET, output.errorCode)
        assertEquals("budget", output.errorPath)
        assertNull(output.solution)
    }

    @Test
    fun `T10 independent validator detects corrupted answer matrix`() {
        val input = SolverFixtures.example3x4
        val grid = SolverFixtures.gridFromSolution(
            SolverFixtures.example3x4Expected,
            input.rows,
            input.cols,
        )
        val clean = SolutionValidator.validate(input, grid)
        assertEquals(true, clean.checked)
        assertEquals(true, clean.rowCluesMatch)
        assertEquals(true, clean.colCluesMatch)
        assertTrue(clean.errors.isEmpty())

        // 翻转 (0,0): 1 -> 0，同时破坏第0行与第0列线索
        grid[0] = 0
        val corrupted = SolutionValidator.validate(input, grid)
        assertEquals(true, corrupted.checked)
        assertEquals(false, corrupted.rowCluesMatch)
        assertEquals(false, corrupted.colCluesMatch)
        assertTrue(corrupted.errors.any { it.startsWith("row_clues[0]:") })
        assertTrue(corrupted.errors.any { it.startsWith("col_clues[0]:") })

        // 未填格 (0,0) = -1 必须被识别为非法矩阵，不能当作某一行合法答案
        grid[0] = -1
        val unfilled = SolutionValidator.validate(input, grid)
        assertEquals(true, unfilled.checked)
        assertEquals(false, unfilled.rowCluesMatch)
        assertEquals(false, unfilled.colCluesMatch)
        assertTrue(unfilled.errors.any { it.startsWith("cell[0][0]:") })
    }
}
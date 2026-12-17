package com.habppygh.shuzhi.recognizer.solver

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverIntegrationTest {
    private fun cluesJson(clues: List<List<Int>>): JSONArray {
        val outer = JSONArray()
        clues.forEach { line ->
            val inner = JSONArray()
            line.forEach { inner.put(it) }
            outer.put(inner)
        }
        return outer
    }

    private fun recognitionJson(
        boardSize: Int?,
        rowClues: List<List<Int>>,
        colClues: List<List<Int>>,
        status: String = "success",
        error: Any? = JSONObject.NULL,
    ): JSONObject {
        val json = JSONObject()
        json.put("status", status)
        json.put("board_size", boardSize?.let { it } ?: JSONObject.NULL)
        json.put("row_clues", cluesJson(rowClues))
        json.put("col_clues", cluesJson(colClues))
        json.put("row_clues_text", JSONArray())
        json.put("col_clues_text", JSONArray())
        json.put("warnings", JSONArray())
        json.put("error", error ?: JSONObject.NULL)
        return json
    }

    private fun solutionList(solver: JSONObject): List<String> {
        val arr = solver.getJSONArray("solution")
        return List(arr.length()) { arr.getString(it) }
    }

    private fun samplesList(solver: JSONObject): List<List<String>> {
        val outer = solver.getJSONArray("sample_solutions")
        return List(outer.length()) { i ->
            val inner = outer.getJSONArray(i)
            List(inner.length()) { j -> inner.getString(j) }
        }
    }

    private fun assertSolverSchema(solver: JSONObject) {
        assertTrue(solver.has("status"))
        assertTrue(solver.has("rows"))
        assertTrue(solver.has("cols"))
        assertTrue(solver.has("solution"))
        assertTrue(solver.has("filled_cells"))
        assertTrue(solver.has("sample_solutions"))
        assertTrue(solver.has("validation"))
        assertTrue(solver.has("stats"))
        assertTrue(solver.has("error"))
        val validation = solver.getJSONObject("validation")
        assertTrue(validation.has("checked"))
        assertTrue(validation.has("row_clues_match"))
        assertTrue(validation.has("col_clues_match"))
        assertTrue(validation.has("errors"))
        val stats = solver.getJSONObject("stats")
        assertTrue(stats.has("elapsed_ms"))
        assertTrue(stats.has("nodes"))
        assertTrue(stats.has("propagation_rounds"))
        assertTrue(stats.has("solutions_found"))
        assertTrue(stats.has("max_depth"))
        assertTrue(stats.has("limit_reached"))
        if (!solver.isNull("error")) {
            val error = solver.getJSONObject("error")
            assertTrue(error.has("error_code"))
            assertTrue(error.has("error_message"))
            assertTrue(error.has("error_path"))
            assertFalse(error.optString("error_code").isEmpty())
            assertFalse(error.optString("error_message").isEmpty())
        }
    }

    @Test
    fun `solve false or missing solve keeps response unchanged and does not invoke solver`() {
        val response = recognitionJson(
            boardSize = 10,
            rowClues = SolverFixtures.real10x10RowClues,
            colClues = SolverFixtures.real10x10ColClues,
        )
        val before = response.toString()
        SolverIntegration.attachIfRequested(response, false)
        assertFalse(response.has("solver"))
        assertEquals(before, response.toString())

        // 即使线索非法，solve=false 也不能调用 Solver 或在顶层制造错误
        val invalid = recognitionJson(
            boardSize = 3,
            rowClues = listOf(listOf(2, 2), emptyList(), emptyList()),
            colClues = listOf(listOf(1), listOf(1), listOf(1)),
        )
        val invalidBefore = invalid.toString()
        SolverIntegration.attachIfRequested(invalid, false)
        assertFalse(invalid.has("solver"))
        assertEquals("success", invalid.getString("status"))
        assertEquals(invalidBefore, invalid.toString())
    }

    @Test
    fun `real 10x10 recognition json attaches unique solver with validated answer`() {
        val response = recognitionJson(
            boardSize = 10,
            rowClues = SolverFixtures.real10x10RowClues,
            colClues = SolverFixtures.real10x10ColClues,
            error = "keep-top-error-untouched",
        )
        SolverIntegration.attachIfRequested(response, true)
        assertEquals("success", response.getString("status"))
        assertEquals("keep-top-error-untouched", response.getString("error"))
        assertEquals(10, response.getInt("board_size"))

        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("UNIQUE", solver.getString("status"))
        assertEquals(10, solver.getInt("rows"))
        assertEquals(10, solver.getInt("cols"))
        assertEquals(SolverFixtures.real10x10Expected, solutionList(solver))
        assertEquals(
            SolverFixtures.filledCellCount(SolverFixtures.real10x10Expected),
            solver.getJSONArray("filled_cells").length(),
        )
        assertEquals(0, solver.getJSONArray("sample_solutions").length())
        val validation = solver.getJSONObject("validation")
        assertEquals(true, validation.getBoolean("checked"))
        assertEquals(true, validation.getBoolean("row_clues_match"))
        assertEquals(true, validation.getBoolean("col_clues_match"))
        assertEquals(0, validation.getJSONArray("errors").length())
        assertTrue(solver.isNull("error"))
        val stats = solver.getJSONObject("stats")
        assertEquals(1, stats.getInt("solutions_found"))
        assertFalse(stats.getBoolean("limit_reached"))
    }

    @Test
    fun `real 15x15 level35 recognition json keeps two-digit clue 10 and solves unique`() {
        val response = recognitionJson(
            boardSize = 15,
            rowClues = SolverFixtures.real15x15Level35RowClues,
            colClues = SolverFixtures.real15x15Level35ColClues,
        )
        // 确认结构化线索中的两位数 10 保持为单个整数，没有被拆成 1 和 0
        val col2 = response.getJSONArray("col_clues").getJSONArray(2)
        assertEquals(listOf(1, 10), List(col2.length()) { col2.getInt(it) })
        val row3 = response.getJSONArray("row_clues").getJSONArray(3)
        assertEquals(listOf(1, 1, 1, 1, 3), List(row3.length()) { row3.getInt(it) })

        SolverIntegration.attachIfRequested(response, true)
        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("UNIQUE", solver.getString("status"))
        assertEquals(15, solver.getInt("rows"))
        assertEquals(15, solver.getInt("cols"))
        assertEquals(SolverFixtures.real15x15Level35Expected, solutionList(solver))
        assertEquals(
            SolverFixtures.filledCellCount(SolverFixtures.real15x15Level35Expected),
            solver.getJSONArray("filled_cells").length(),
        )
        assertEquals(true, solver.getJSONObject("validation").getBoolean("row_clues_match"))
        assertEquals(true, solver.getJSONObject("validation").getBoolean("col_clues_match"))
        assertTrue(solver.isNull("error"))
    }

    @Test
    fun `multiple recognition clues serialize multiple with two sample solutions`() {
        val response = recognitionJson(
            boardSize = 2,
            rowClues = listOf(listOf(1), listOf(1)),
            colClues = listOf(listOf(1), listOf(1)),
        )
        SolverIntegration.attachIfRequested(response, true)
        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("MULTIPLE", solver.getString("status"))
        assertTrue(solver.isNull("solution"))
        assertEquals(
            setOf(listOf("10", "01"), listOf("01", "10")),
            samplesList(solver).toSet(),
        )
        assertEquals(0, solver.getJSONArray("filled_cells").length())
        assertEquals(true, solver.getJSONObject("validation").getBoolean("row_clues_match"))
        assertEquals(true, solver.getJSONObject("validation").getBoolean("col_clues_match"))
        assertTrue(solver.isNull("error"))
        assertEquals(2, solver.getJSONObject("stats").getInt("solutions_found"))
    }

    @Test
    fun `unsolvable recognition clues serialize unsolvable not error`() {
        val response = recognitionJson(
            boardSize = 2,
            rowClues = listOf(listOf(2), emptyList()),
            colClues = listOf(emptyList(), listOf(2)),
        )
        SolverIntegration.attachIfRequested(response, true)
        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("UNSOLVABLE", solver.getString("status"))
        assertTrue(solver.isNull("solution"))
        assertTrue(solver.isNull("error"))
        val validation = solver.getJSONObject("validation")
        assertEquals(false, validation.getBoolean("checked"))
        assertTrue(validation.isNull("row_clues_match"))
        assertTrue(validation.isNull("col_clues_match"))
        assertTrue(validation.getJSONArray("errors").toString().contains("no-solution"))
        assertEquals(0, solver.getJSONObject("stats").getInt("solutions_found"))
    }

    @Test
    fun `invalid clues return structured solver error without overwriting recognition success`() {
        val response = recognitionJson(
            boardSize = 3,
            rowClues = listOf(listOf(2, 2), emptyList(), emptyList()),
            colClues = listOf(listOf(1), listOf(1), listOf(1)),
        )
        SolverIntegration.attachIfRequested(response, true)
        assertEquals("success", response.getString("status"))
        assertTrue(response.isNull("error"))

        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("ERROR", solver.getString("status"))
        assertTrue(solver.isNull("solution"))
        val error = solver.getJSONObject("error")
        assertEquals(SolverErrorCodes.INVALID_INPUT, error.getString("error_code"))
        assertEquals("row_clues[0]", error.getString("error_path"))
        assertTrue(error.getString("error_message").contains("need at least"))
    }

    @Test
    fun `budget exhaustion serializes error not unique`() {
        val response = recognitionJson(
            boardSize = 2,
            rowClues = listOf(listOf(1), listOf(1)),
            colClues = listOf(listOf(1), listOf(1)),
        )
        val solver = SolverIntegration.solveFromRecognition(
            response,
            SolverBudget(maxNodes = 1, timeoutMs = 3_000L, maxDepth = 512),
        )
        assertSolverSchema(solver)
        assertEquals("ERROR", solver.getString("status"))
        assertTrue(solver.isNull("solution"))
        assertEquals(SolverErrorCodes.SOLVER_LIMIT_REACHED, solver.getJSONObject("error").getString("error_code"))
        assertFalse(solver.getJSONObject("error").isNull("error_path"))
        assertTrue(solver.getJSONObject("stats").getBoolean("limit_reached"))
    }

    @Test
    fun `recognition error does not call solver and preserves top status and error`() {
        val response = recognitionJson(
            boardSize = null,
            rowClues = listOf(listOf(1), listOf(1)),
            colClues = listOf(listOf(1), listOf(1)),
            status = "error",
            error = "board-not-plausible",
        )
        SolverIntegration.attachIfRequested(response, true)
        assertEquals("error", response.getString("status"))
        assertEquals("board-not-plausible", response.getString("error"))
        val solver = response.getJSONObject("solver")
        assertSolverSchema(solver)
        assertEquals("ERROR", solver.getString("status"))
        assertEquals(SolverIntegration.ERROR_RECOGNITION_NOT_SUCCESS, solver.getJSONObject("error").getString("error_code"))
        assertEquals("status", solver.getJSONObject("error").getString("error_path"))
        assertTrue(solver.isNull("solution"))
        assertEquals(0, solver.getInt("rows"))
        assertEquals(0, solver.getInt("cols"))
    }

    @Test
    fun `recognition warning is not silently treated as success`() {
        val response = recognitionJson(
            boardSize = 2,
            rowClues = listOf(listOf(1), listOf(1)),
            colClues = listOf(listOf(1), listOf(1)),
            status = "warning",
            error = JSONObject.NULL,
        )
        SolverIntegration.attachIfRequested(response, true)
        assertEquals("warning", response.getString("status"))
        val solver = response.getJSONObject("solver")
        assertEquals("ERROR", solver.getString("status"))
        assertEquals(SolverIntegration.ERROR_RECOGNITION_NOT_SUCCESS, solver.getJSONObject("error").getString("error_code"))
        assertTrue(solver.isNull("solution"))
    }

    @Test
    fun `missing or malformed clues and board size return structured errors`() {
        val baseRow = cluesJson(listOf(listOf(1), listOf(1)))
        val baseCol = cluesJson(listOf(listOf(1), listOf(1)))

        fun makeResponse(): JSONObject = JSONObject()
            .put("status", "success")
            .put("board_size", 2)
            .put("row_clues", baseRow)
            .put("col_clues", baseCol)

        val cases = listOf(
            Triple("missing row_clues", makeResponse().apply { remove("row_clues") }, "row_clues"),
            Triple("missing col_clues", makeResponse().apply { remove("col_clues") }, "col_clues"),
            Triple("row_clues not array", makeResponse().put("row_clues", 123), "row_clues"),
            Triple("col_clues not array", makeResponse().put("col_clues", JSONObject()), "col_clues"),
            Triple(
                "row line not array",
                makeResponse().put("row_clues", JSONArray().put(123)),
                "row_clues[0]",
            ),
            Triple(
                "row clue not integer",
                makeResponse().put("row_clues", JSONArray().put(JSONArray().put("1"))),
                "row_clues[0][0]",
            ),
            Triple(
                "col clue boolean",
                makeResponse().put("col_clues", JSONArray().put(JSONArray().put(true))),
                "col_clues[0][0]",
            ),
            Triple("missing board_size", makeResponse().apply { remove("board_size") }, "board_size"),
            Triple("string board_size", makeResponse().put("board_size", "2"), "board_size"),
            Triple("zero board_size", makeResponse().put("board_size", 0), "board_size"),
        )
        for ((name, response, expectedPath) in cases) {
            val solver = try {
                SolverIntegration.solveFromRecognition(response)
            } catch (t: Throwable) {
                throw AssertionError("case=$name should not throw, got $t")
            }
            assertSolverSchema(solver)
            assertEquals("case=$name status", "ERROR", solver.getString("status"))
            val error = solver.getJSONObject("error")
            val expectedCode = when (expectedPath) {
                "board_size" -> SolverIntegration.ERROR_INVALID_BOARD_SIZE
                else -> SolverIntegration.ERROR_INVALID_CLUE_STRUCTURE
            }
            assertEquals("case=$name code", expectedCode, error.getString("error_code"))
            assertEquals("case=$name path", expectedPath, error.getString("error_path"))
            assertTrue("case=$name solution null", solver.isNull("solution"))
        }
    }

    @Test
    fun `clue count mismatch is passed to solver validator as invalid input error`() {
        val response = recognitionJson(
            boardSize = 3,
            rowClues = listOf(listOf(1)),
            colClues = listOf(listOf(1), listOf(1), listOf(1)),
        )
        SolverIntegration.attachIfRequested(response, true)
        val solver = response.getJSONObject("solver")
        assertEquals("ERROR", solver.getString("status"))
        val error = solver.getJSONObject("error")
        assertEquals(SolverErrorCodes.INVALID_INPUT, error.getString("error_code"))
        assertEquals("row_clues", error.getString("error_path"))
        assertNotNull(solver.getJSONObject("error").opt("error_path"))
    }
}
package com.habppygh.shuzhi.recognizer.coordinate

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.habppygh.shuzhi.recognizer.solver.SolverFixtures

class CoordinateCalculatorTest {
    @Test
    fun real10x10GridProducesExpectedCentersAndSeparators() {
        val grid = JSONObject()
            .put("ok", true)
            .put("xs", JSONArray(listOf(114.0, 173.5, 232.0, 290.5, 348.5, 407.5, 466.5, 525.5, 583.5, 641.5, 701.9203)))
            .put("ys", JSONArray(listOf(533.0, 592.5, 650.5, 708.5, 767.5, 826.5, 885.5, 943.5, 1002.0, 1060.5, 1120.0)))
        val result = CoordinateCalculator.calculate(
            boardSize = 10,
            boardBbox = JSONObject().put("x", 117).put("y", 536).put("w", 582).put("h", 582),
            grid = grid,
            solution = SolverFixtures.real10x10Expected,
        )
        assertEquals(CoordinateCalculator.SOURCE_DETECTED_GRID, result.source)
        assertEquals(10, result.rows)
        assertEquals(10, result.cols)
        assertEquals(100, result.cells.size)
        assertEquals(62, result.cells.count { it.filled })
        assertEquals(143.75, result.cells[0].x, 0.001)
        assertEquals(562.75, result.cells[0].y, 0.001)
        assertFalse(result.cells[0].filled)
        // row 0 col 2 is '1' in expected solution
        val cell02 = result.cells[2]
        assertEquals(0, cell02.row)
        assertEquals(2, cell02.col)
        assertTrue(cell02.filled)
        assertEquals(261.25, cell02.x, 0.001)
        assertEquals(listOf(114.0, 407.5, 701.9203), result.separatorX)
        assertEquals(listOf(533.0, 826.5, 1120.0), result.separatorY)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun real15x15Level35GridProduces225Centers() {
        val xs = doubleArrayOf(111.0, 151.5, 190.5, 230.0, 269.0, 309.0, 349.0, 388.0, 427.0, 466.0, 506.0, 546.0, 585.0, 624.0, 663.0, 703.5)
        val ys = doubleArrayOf(502.5, 541.5, 581.0, 620.0, 659.0, 699.0, 739.0, 778.0, 817.0, 856.0, 896.0, 936.0, 975.0, 1014.5, 1053.5, 1093.5)
        val grid = JSONObject().put("ok", true).put("xs", JSONArray(xs.toList())).put("ys", JSONArray(ys.toList()))
        val result = CoordinateCalculator.calculate(
            boardSize = 15,
            boardBbox = JSONObject().put("x", 114).put("y", 504).put("w", 588).put("h", 595).put("x1", 701).put("y1", 1098),
            grid = grid,
            solution = SolverFixtures.real15x15Level35Expected,
        )
        assertEquals(225, result.cells.size)
        assertEquals(115, result.cells.count { it.filled })
        assertEquals(131.25, result.cells[0].x, 0.001)
        assertEquals(522.0, result.cells[0].y, 0.001)
        assertFalse(result.cells[0].filled)
        assertTrue(result.cells[1].filled)
        assertEquals(listOf(111.0, 309.0, 506.0, 703.5), result.separatorX)
        assertEquals(listOf(502.5, 699.0, 896.0, 1093.5), result.separatorY)
    }

    @Test
    fun fallbackToBoardBboxUniformlySpacesCenters() {
        val result = CoordinateCalculator.calculate(
            boardSize = 2,
            boardBbox = JSONObject().put("x", 10).put("y", 20).put("w", 40).put("h", 40),
            grid = null,
            solution = listOf("10", "01"),
        )
        assertEquals(CoordinateCalculator.SOURCE_BBOX_ESTIMATE, result.source)
        assertEquals(listOf("grid detection unavailable or invalid; using board_bbox uniform estimate"), result.warnings)
        assertEquals(listOf(10.0, 30.0, 50.0), result.xLines)
        assertEquals(listOf(20.0, 40.0, 60.0), result.yLines)
        assertEquals(20.0, result.cells[0].x, 0.001)
        assertEquals(30.0, result.cells[0].y, 0.001)
        assertEquals(40.0, result.cells[3].x, 0.001)
        assertEquals(50.0, result.cells[3].y, 0.001)
        assertTrue(result.cells[0].filled)
        assertTrue(result.cells[3].filled)
    }

    @Test
    fun invalidGridFallsBackToBboxWithWarning() {
        val badGrid = JSONObject().put("ok", true).put("xs", JSONArray(listOf(1.0, 2.0))).put("ys", JSONArray(listOf(1.0, 2.0)))
        val result = CoordinateCalculator.calculate(
            boardSize = 2,
            boardBbox = JSONObject().put("x", 0).put("y", 0).put("x1", 20).put("y1", 20),
            grid = badGrid,
            solution = listOf("00", "00"),
        )
        assertEquals(CoordinateCalculator.SOURCE_BBOX_ESTIMATE, result.source)
        assertEquals(1, result.warnings.size)
    }

    @Test
    fun separatorLinesIncludeFinalBoundaryForNonMultipleOfFive() {
        val result = CoordinateCalculator.calculate(
            boardSize = 12,
            boardBbox = JSONObject().put("x", 0).put("y", 0).put("w", 120).put("h", 120),
            grid = null,
            solution = List(12) { "0".repeat(12) },
        )
        assertEquals(listOf(0.0, 50.0, 100.0, 120.0), result.separatorX)
        assertEquals(listOf(0.0, 50.0, 100.0, 120.0), result.separatorY)
    }

    @Test
    fun invalidBoardSizeReturnsStructuredErrorCodeAndPath() {
        val e = runCatching {
            CoordinateCalculator.calculate(0, JSONObject(), null, emptyList())
        }.exceptionOrNull()
        assertTrue(e is CoordinateCalculationException)
        assertEquals(CoordinateCalculator.ERROR_INVALID_BOARD_SIZE, (e as CoordinateCalculationException).errorCode)
        assertEquals("board_size", e.errorPath)
    }

    @Test
    fun invalidSolutionMatrixReturnsErrorCodeAndPath() {
        val rowMismatch = runCatching {
            CoordinateCalculator.calculate(2, JSONObject().put("x", 0).put("y", 0).put("w", 20).put("h", 20), null, listOf("10"))
        }.exceptionOrNull() as CoordinateCalculationException
        assertEquals(CoordinateCalculator.ERROR_INVALID_SOLUTION_MATRIX, rowMismatch.errorCode)
        assertEquals("solver.solution", rowMismatch.errorPath)

        val badChar = runCatching {
            CoordinateCalculator.calculate(2, JSONObject().put("x", 0).put("y", 0).put("w", 20).put("h", 20), null, listOf("1x", "01"))
        }.exceptionOrNull() as CoordinateCalculationException
        assertEquals(CoordinateCalculator.ERROR_INVALID_SOLUTION_MATRIX, badChar.errorCode)
        assertEquals("solver.solution[0][1]", badChar.errorPath)
    }

    @Test
    fun missingGeometryReturnsStructuredError() {
        val e = runCatching {
            CoordinateCalculator.calculate(2, null, null, listOf("10", "01"))
        }.exceptionOrNull() as CoordinateCalculationException
        assertEquals(CoordinateCalculator.ERROR_INVALID_BOARD_GEOMETRY, e.errorCode)
        assertEquals("board_bbox", e.errorPath)
    }

    @Test
    fun integrationAttachesCoordinatesForValidUniqueResponse() {
        val response = validResponse()
        CoordinateIntegration.attachIfRequested(response, true)
        val coords = response.optJSONObject("coordinates")
        assertNotNull(coords)
        assertEquals("OK", coords!!.optString("status"))
        assertEquals(225, coords.optJSONArray("cells")!!.length())
        assertEquals("UNIQUE", response.optJSONObject("solver")!!.optString("status"))
        assertEquals("success", response.optString("status"))
        // 10x10-like 2x2 test uses real 15x15 fixture in validResponse
        assertEquals(15, coords.optInt("rows"))
    }

    @Test
    fun integrationDoesNotTouchResponseWhenNotRequested() {
        val response = validResponse()
        val before = response.toString()
        CoordinateIntegration.attachIfRequested(response, false)
        assertEquals(before, response.toString())
        assertNull(response.optJSONObject("coordinates"))
    }

    @Test
    fun integrationReturnsErrorsForMissingOrNonUniqueSolver() {
        val missing = validResponse()
        missing.remove("solver")
        CoordinateIntegration.attachIfRequested(missing, true)
        assertEquals("solver_missing", missing.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_code"))
        assertEquals("solver", missing.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_path"))

        val multiple = validResponse()
        multiple.optJSONObject("solver")!!.put("status", "MULTIPLE")
        CoordinateIntegration.attachIfRequested(multiple, true)
        assertEquals("solver_not_unique", multiple.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_code"))
        assertEquals("solver.status", multiple.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_path"))
    }

    @Test
    fun integrationRejectsFailedValidationAndFailedRecognition() {
        val badValidation = validResponse()
        badValidation.optJSONObject("solver")!!.optJSONObject("validation")!!.put("row_clues_match", false)
        CoordinateIntegration.attachIfRequested(badValidation, true)
        assertEquals(
            "solver_validation_failed",
            badValidation.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_code"),
        )

        val badRecognition = validResponse().put("status", "error")
        CoordinateIntegration.attachIfRequested(badRecognition, true)
        assertEquals(
            "recognition_not_success",
            badRecognition.optJSONObject("coordinates")!!.optJSONObject("error")!!.optString("error_code"),
        )
        // 顶层识别状态保持原样，不被坐标错误覆盖
        assertEquals("error", badRecognition.optString("status"))
    }

    private fun validResponse(): JSONObject {
        val xs = doubleArrayOf(111.0, 151.5, 190.5, 230.0, 269.0, 309.0, 349.0, 388.0, 427.0, 466.0, 506.0, 546.0, 585.0, 624.0, 663.0, 703.5)
        val ys = doubleArrayOf(502.5, 541.5, 581.0, 620.0, 659.0, 699.0, 739.0, 778.0, 817.0, 856.0, 896.0, 936.0, 975.0, 1014.5, 1053.5, 1093.5)
        val solver = JSONObject()
            .put("status", "UNIQUE")
            .put("validation", JSONObject().put("checked", true).put("row_clues_match", true).put("col_clues_match", true))
            .put("solution", JSONArray(SolverFixtures.real15x15Level35Expected))
        val grid = JSONObject().put("ok", true).put("xs", JSONArray(xs.toList())).put("ys", JSONArray(ys.toList()))
        return JSONObject()
            .put("status", "success")
            .put("board_size", 15)
            .put("board_bbox", JSONObject().put("x", 114).put("y", 504).put("w", 588).put("h", 595).put("x1", 701).put("y1", 1098))
            .put("grid", grid)
            .put("solver", solver)
    }
}
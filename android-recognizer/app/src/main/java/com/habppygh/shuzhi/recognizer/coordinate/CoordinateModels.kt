package com.habppygh.shuzhi.recognizer.coordinate

/**
 * S5：识别棋盘几何 + 唯一解答案矩阵 -> 每个格子的屏幕/图像像素中心坐标。
 *
 * 本阶段只计算坐标和可视化验证数据，不生成任何点击动作。
 */
data class CoordinatePoint(
    val row: Int,
    val col: Int,
    val x: Double,
    val y: Double,
    val filled: Boolean,
)

data class CoordinateResult(
    val rows: Int,
    val cols: Int,
    val source: String,
    val boardX: Double,
    val boardY: Double,
    val boardX1: Double,
    val boardY1: Double,
    val xLines: List<Double>,
    val yLines: List<Double>,
    val separatorX: List<Double>,
    val separatorY: List<Double>,
    val cells: List<CoordinatePoint>,
    val warnings: List<String>,
)

class CoordinateCalculationException(
    val errorCode: String,
    message: String,
    val errorPath: String,
) : RuntimeException(message)
# S5 坐标计算与悬浮验证报告

日期：2026-12-17
范围：识别 → 求解 → 坐标计算 → JSON 输出 → 悬浮验证层。**本阶段不执行自动点击。**

## 1. 修改文件清单

新增（`android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/coordinate/`）：

- `CoordinateModels.kt`：坐标点/结果/计算异常模型。
- `CoordinateCalculator.kt`：棋盘边界与格子中心计算；优先使用识别 `grid.xs/ys`，非法或缺失时回退 `board_bbox` 均匀切分并加 warning。
- `CoordinateJson.kt`：`coordinates` JSON 序列化（3 位小数）。
- `CoordinateIntegration.kt`：仅 `coordinates=true` 时追加坐标字段；要求顶层识别 `success`、`solver.status=UNIQUE`、`validation` 三项均为 true。
- `CoordinateOverlayView.kt`：透明自定义 View（青色全网格细线、黄色每 5 格粗分隔线、红色填黑中心点、蓝色留空中心点、顶部中文图例）。
- `CoordinateOverlayService.kt`：`TYPE_APPLICATION_OVERLAY` 系统悬浮层 Service；不暂停游戏、不发送点击；点击或返回键只移除验证层。

修改：

- `MainActivity.kt`：读取可选 `coordinates` / `overlay`；写出响应后按需启动悬浮 Service；无 `SYSTEM_ALERT_WINDOW` 权限时跳过并提示。
- `AndroidManifest.xml`：新增 `SYSTEM_ALERT_WINDOW` 权限和 `CoordinateOverlayService` 声明。
- `autojs6/recognize_client.js`：新增 `COORDINATES_ENABLED` / `OVERLAY_ENABLED`、坐标日志与汇总字段（`CLICK_ENABLED` 为 S6 配置）。
- `scripts/run_autojs6_ipc.ps1`：固定图回归测试副本强制关闭坐标/悬浮/点击。

测试新增：`CoordinateCalculatorTest.kt`（12 个测试）。
文档：本报告、`docs/S4_FINAL_AUDIT.md`。

## 2. 接口

请求在原字段上追加（全部可选，默认 false，旧请求完全兼容）：

```json
{
  "request_id": "test-solver-001",
  "image_path": "/sdcard/Download/shuzhi/input/test.png",
  "output_path": "/sdcard/Download/shuzhi/out/test.json",
  "debug_mode": true,
  "solve": true,
  "coordinates": true,
  "overlay": true
}
```

响应顶层追加独立 `coordinates` 对象，不修改识别字段和 `solver` 字段：

```json
{
  "coordinates": {
    "status": "OK",
    "rows": 15,
    "cols": 15,
    "coordinate_space": "image_pixels",
    "origin": "top_left",
    "source": "detected_grid",
    "board": {"x": 111, "y": 502.5, "x1": 703.5, "y1": 1093.5, "w": 592.5, "h": 591, "cell_w": 39.5, "cell_h": 39.4},
    "grid_lines": {"x": ["..."], "y": ["..."]},
    "separator_lines": {"x": [111, 309, 506, 703.5], "y": [502.5, 699, 896, 1093.5]},
    "cells": [{"row": 0, "col": 0, "x": 131.25, "y": 522, "filled": false}],
    "warnings": []
  }
}
```

- `cells` 为 `rows*cols` 个格子的中心坐标（0 基行列、左上原点、图像像素坐标；`x/y` 取相邻网格边界的算术平均）。
- `separator_lines` 为每 5 格边界及末尾边界：10×10 共 3 条，15×15 共 4 条。
- 错误结构：`coordinates.status=ERROR`，`error.error_code/error_message/error_path`；错误码包括 `recognition_not_success`、`solver_missing`、`solver_not_unique`、`solver_validation_failed`、`invalid_board_size`、`invalid_solution_matrix`、`invalid_board_geometry`、`coordinates_internal_error`。
- 识别失败不会调用坐标计算；`coordinates` 错误不覆盖顶层识别 `status/error`。

## 3. 悬浮验证层

- 采用系统悬浮窗 `TYPE_APPLICATION_OVERLAY`（而非普通 Activity）：不暂停游戏/不改游戏流程，不发送点击。
- 需要一次性授予“显示在其他应用上层”（`SYSTEM_ALERT_WINDOW`）。MuMu 可通过以下命令授权：
  `adb -s emulator-5554 shell cmd appops set com.habppygh.shuzhi.recognizer SYSTEM_ALERT_WINDOW allow`
- 颜色：青色细线=全部格子边界，黄色粗线=每 5 格分隔线，红点=答案填黑格中心，蓝点=留空格中心；顶部中文图例。
- 点击验证层或按返回键仅移除验证层；由悬浮 View 消费事件，不传给游戏。

## 4. 测试与实测证据

### 4.1 JVM 单元测试

- **42/42 PASS**：`CoordinateCalculatorTest` 12 + `SolverIntegrationTest` 11 + `SolverStatusAndBacktrackingTest` 8 + `SolverUniqueAndRealGameTest` 7 + `SolverValidationTest` 4。
- 日志：`reports/S5/logs/gradle_testDebugUnitTest.log`；XML：`reports/S5/junit-xml/TEST-*.xml`。

### 4.2 17 张 Golden 回归（S5 APK）

- **17/17 PASS, fail=0**；响应均无 `solver`、无 `coordinates` 字段（未请求时不改变旧接口）。
- 证据：`reports/S5/logs/17_golden_regression.log`、`17_golden_compare.log`、`reports/S5/android_results_golden/`。

### 4.3 MuMu 真机坐标与旧接口兼容

| 用例 | 结果 | 证据 |
|---|---|---|
| 真实 10×10 截图 + `solve/coordinates=true` | `status=success`, `solver=UNIQUE`, `coordinates.status=OK`, `source=detected_grid`, cells=100, filled=62 | `android_results/s5/response_s5_overlay_10x10.json` |
| 真实 15×15 第 35 关截图 + `solve/coordinates=true` | `status=success`, `solver=UNIQUE`, `coordinates.status=OK`, `source=detected_grid`, cells=225, filled=115 | `android_results/s5/response_s5_overlay_15x15.json` |
| 旧请求缺 `solve/coordinates/overlay` | `status=success N=15`，无 `solver`、无 `coordinates` | `android_results/s5/response_old_missing_solve.json` |
| 非棋盘白图 + `solve/coordinates/overlay=true` | 顶层 `status=error`；`solver.status=ERROR(recognition_not_success)`；`coordinates.status=ERROR(recognition_not_success)`；未弹出悬浮层 | `android_results/s5/response_bad_image_solve_coords.json` |
| Auto.js 不点击测试副本（固定 15×15 图） | `status=success`, `N=15`, `solver=UNIQUE`, `coordinates=OK`, cells=225, `click.enabled=false`；日志包含行/列线索、答案矩阵、坐标状态/边界/分隔线/中心坐标示例 | `android_results/s5/autojs_s5_noclick_summary.json` |

独立坐标核对（`reports/S5/coordinate_checks.json`）：

- 15×15：225 格、225 个唯一 (row,col)、115 个填黑格与 `solution` 完全一致、全部中心在网格内；`(0,0)=(131.25,522)`、`(0,1)=(171,522)`；分隔线 X=`111,309,506,703.5`、Y=`502.5,699,896,1093.5`。
- 10×10：100 格、100 个唯一 (row,col)、62 个填黑格与 `solution` 完全一致；`(0,0)=(143.75,562.75)`；分隔线 X=`114,407.5,701.92`、Y=`533,826.5,1120`。

### 4.4 悬浮层真机与截图

- 悬浮服务显示日志：`ShuzhiCoordOverlay: overlay shown ... type=2038`；返回键日志：`overlay closed by user` + `overlay removed`。
- 在游戏主界面叠加验证：`android_results/s5/s5_overlay_15x15_over_game.png`（Service 版本，透明背景可见游戏画面；该截图对应蓝点加粗前版本）。
- 最终 APK（蓝点已加粗为半径 3.8、纯蓝）在 MuMu 上复测：`s5_overlay_15x15_service_autojs.png`（15×15，225 格、115 红点 + 110 蓝点）与 `s5_overlay_10x10_service_autojs.png`（10×10，100 格、62 红点 + 38 蓝点）；返回键关闭后焦点回到原应用。
- 用户已目视确认悬浮层：红点/蓝点/分隔线可见，并明确回复“很完美”。

## 5. 已知限制

- 悬浮层是**验证用调试层**，正式点击时不应同时开启（Auto.js 在 `CLICK_ENABLED=true` 时不会请求悬浮层）。
- MuMu 上悬浮层叠加**游戏主界面**已验证；由于进入关卡消耗体力且要求不擅自操作游戏，最终蓝点加粗版未再次在关卡内截图（坐标 JSON 与关卡内几何由真实第 35 关截图离屏计算并校验）。
- 10×10 坐标网格最后一个检测边界为 `701.92`（检测器原始输出），属于识别结果；若游戏实际渲染存在亚像素差异，可由悬浮层肉眼核对。
- 旧版普通 Activity 叠加方案在 Cocos SurfaceView 上会黑底并暂停游戏，已废弃并被系统悬浮 Service 取代。
- APK 已装 MuMu，但用户后续在真机验证点击前无需重新安装；APK 不含点击逻辑，点击由 Auto.js 脚本执行。
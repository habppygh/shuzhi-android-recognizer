# S4：识别与求解集成报告

日期：2026-12-17
基线提交：`27aa835`（S2/S3 独立 Kotlin Solver）
环境：Windows 工具链 + MuMu 模拟器 `emulator-5554`（Android 12 / API 32，x86_64，720×1280，Auto.js 6.8.1）

## 1. 结论

S4 已完成，范围限定为“识别成功后在 APK 内可选调用 Kotlin Solver，并在原响应 JSON 中增加独立的 `solver` 字段”：

- 请求新增可选布尔字段 `solve`，默认 `false`；不传或传 `false` 时不调用 Solver，不修改原有响应结构。
- 只有 `solve=true` 且图像识别顶层 `status == "success"` 时，才将识别输出的 `board_size`、`row_clues`、`col_clues` 交给 `NonogramSolveFacade.solve(...)`。
- 原有识别字段（`status`、`board_size`、`board_bbox`、`row_clues`、`col_clues` 等）名称、类型和语义均未修改；求解结果只放在顶层新增的 `solver` 对象中。
- 未修改 `RecognizerEngine` 的识别算法、模板、阈值或分类逻辑；未修改 Python 基准仓库；未引入 Python、JNI、网络或第二个 APK。
- 未实现、也未执行任何坐标转换、点击或自动操作游戏。S5/S6 留待后续阶段。

实测结果：

| 验证项 | 结果 | 证据 |
|---|---|---|
| JVM 单元测试（含 11 个 S4 集成测试） | **30/30 PASS** | `reports/S4/logs/gradle_testDebugUnitTest.log`、`reports/S4/junit-xml/` |
| 17 张 golden 识别回归 | **17/17 PASS, fail=0** | `reports/S4/logs/17_golden_regression.log`、`android_results/compare_report.json` |
| 真机 10×10 真实截图识别+求解（文件 IPC） | **UNIQUE**，答案独立校验通过 | `android_results/s4/response_solve_true_10x10_*.json` |
| 真机 15×15 第 35 关真实截图识别+求解（文件 IPC） | **UNIQUE**，答案独立校验通过 | `android_results/s4/response_solve_true_15x15_level35_*.json` |
| Auto.js 6 真机固定图 10×10 / 15×15 第 35 关 | **UNIQUE**，请求与完整响应已保存 | `android_results/s4/autojs_*_full_request.json`、`*_full_response.json` |
| Auto.js 6 真机实时截屏（当前第 35 关） | **UNIQUE**，识别线索与答案均与第 35 关一致 | `android_results/s4/live_autojs_*` |
| 旧请求（无 `solve`）/ `solve=false` / Auto.js `-NoSolve` | 兼容旧行为，响应无 `solver` 字段 | `android_results/s4/` 对应请求/响应 |
| 识别失败（缺图/非棋盘图）+ `solve=true` | 顶层 `status=error` 不被覆盖；`solver.status=ERROR`，`error_code=recognition_not_success`，不执行求解 | `android_results/s4/` 对应响应 |

## 2. 修改文件清单

| 文件 | 变更 |
|---|---|
| `android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/SolverJson.kt` | 新增：把 `SolveOutput` 序列化为 `solver` JSON 对象；统一错误对象 `{error_code, error_message, error_path}`；正常时省略 `error`，错误时三字段均为非空字符串 |
| `android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/SolverIntegration.kt` | 新增：`attachIfRequested(response, solveRequested)` 与 `solveFromRecognition(response, budget)`；严格检查顶层 `status=="success"`、`board_size` 和二维整数线索结构；捕获异常不崩溃；不修改原有识别字段 |
| `android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/MainActivity.kt` | 读取 `solve`（Intent extra 优先，其次请求 JSON，默认 `false`）；在识别 try/catch 之后、写响应之前按需追加 `solver`；保留原 `status/error` |
| `android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/SearchSolver.kt` | 仅把 `solver_limit_reached` 的 `errorPath` 从 `null` 改为 `"budget"`，保证错误可定位；S2/S3 求解行为不变 |
| `android-recognizer/app/build.gradle.kts` | 新增 `testImplementation("org.json:json:20240303")` 供 JVM 集成测试使用 |
| `autojs6/recognize_client.js` | 新增 `SOLVE_ENABLED = true`；`recognizeImage` 支持 `options.solve`（默认 `false`），请求 JSON 增加 `solve` 字段；汇总结果增加 `solver`；自测入口用 `log()` 按行打印行列线索文本（如 `5 2`）和答案矩阵，并打印识别状态、求解状态与错误；保留 `CAPTURE_FROM_SCREEN = true`、`START_DELAY_MS = 3000`、全部使用 `let` |
| `scripts/run_autojs6_ipc.ps1` | 新增 `-NoSolve` 开关；测试副本固定图片模式且可按需关闭求解；输出打印 `solver` 状态；未加 `-NoSolve` 时要求 `solver.status == UNIQUE` |
| `android-recognizer/app/src/test/java/com/habppygh/shuzhi/recognizer/solver/SolverIntegrationTest.kt` | 新增：11 个 S4 集成测试 |
| `testdata/screenshots/level35_real_20261217_1509.png` | 新增：真实第 35 关截图（与设备 `/sdcard/Download/shuzhi/input/auto_test.png` 同源，供 S4 实测复现；不改变 17 张 golden 基线） |
| `docs/S4_SOLVER_INTEGRATION.md` | 新增：本报告 |
| `docs/05_autojs6_ipc_interface.md` | 更新：补充 `solve` 请求字段、`solver` 响应字段与兼容性说明 |
| `reports/S4/`、`android_results/s4/`、`dist/` | 新增/更新：测试日志、JUnit XML、真机证据、新 APK 与校验和 |

未修改：`RecognizerEngine.kt`、识别模板与阈值、Python 基准项目、坐标/点击逻辑、现有识别字段语义。

## 3. 接口设计

### 3.1 请求新增字段

在原有请求 JSON 中增加可选字段 `solve`：

```json
{
  "request_id": "test-solver-001",
  "image_path": "/sdcard/Download/shuzhi/input/test.png",
  "output_path": "/sdcard/Download/shuzhi/out/test.json",
  "debug_mode": true,
  "solve": true
}
```

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `solve` | bool | 否 | `false` | 仅当为 `true` 时，识别成功后在响应中追加 `solver` 字段并调用本地 Kotlin Solver；不传或 `false` 时完全保持原有行为 |

Intent extras 同样支持 `--ez solve true`；优先级仍为“显式 Intent extra > 请求文件字段 > 默认值”。

### 3.2 响应新增字段

顶层原有字段全部保留。当 `solve=true` 时新增：

```json
{
  "status": "success",
  "board_size": 10,
  "row_clues": [[1,1],[2,2],[2,2,3],[3,4],[9],[6],[7],[2],[10],[4,4]],
  "col_clues": [[3,3],[3,3],[1,4,2],[2,3,2],[2,3,1],[1,4,2],[6,2],[6,2],[3,1,2],[1]],
  "solver": {
    "status": "UNIQUE",
    "rows": 10,
    "cols": 10,
    "solution": ["0010010000","0001101100","1101101110","1110011110","1111111110","0011111100","0011111110","1100000000","1111111111","1111011110"],
    "filled_cells": [{"row": 0, "col": 2}, {"row": 0, "col": 5}],
    "sample_solutions": [],
    "validation": {
      "checked": true,
      "row_clues_match": true,
      "col_clues_match": true,
      "errors": []
    },
    "stats": {
      "elapsed_ms": 8,
      "nodes": 1,
      "propagation_rounds": 1,
      "solutions_found": 1,
      "max_depth": 0,
      "limit_reached": false
    }
  }
}
```

说明：

- `solver.status` 取值为 `UNIQUE` / `MULTIPLE` / `UNSOLVABLE` / `ERROR`，与 Kotlin 模型一致。
- `solution` 是 `rows` 行字符串数组，每个字符串长度 `cols`，`'1'` 表示填黑，`'0'` 表示留白；`filled_cells` 是 `{row, col}` 的 0 基坐标列表，供后续 S5 使用。
- `solver.error` 仅在错误时出现，结构为 `{"error_code": "...", "error_message": "...", "error_path": "..."}`；正常求解时不出现该字段（`org.json` 会省略 null 值）。
- `validation` 是独立答案校验结果：`checked`、`row_clues_match`、`col_clues_match`、`errors`。
- `stats` 为求解统计；`limit_reached=true` 时不会返回 `UNIQUE`，而是返回 `ERROR`。
- 顶层 `status` 始终表示图像识别状态；`solver.status` 独立表示求解状态。识别失败时即使 `solve=true`，顶层 `status`/`error` 仍保持原值，不会被 Solver 错误覆盖。

实际真机识别失败 + `solve=true` 的 `solver` 示例：

```json
{
  "status": "ERROR",
  "rows": 0,
  "cols": 0,
  "solution": null,
  "filled_cells": [],
  "sample_solutions": [],
  "validation": {
    "checked": false,
    "row_clues_match": null,
    "col_clues_match": null,
    "errors": ["recognition status is 'error'; solver not invoked"]
  },
  "stats": {
    "elapsed_ms": 0,
    "nodes": 0,
    "propagation_rounds": 0,
    "solutions_found": 0,
    "max_depth": 0,
    "limit_reached": false
  },
  "error": {
    "error_code": "recognition_not_success",
    "error_message": "recognition status is 'error'; solver not invoked",
    "error_path": "status"
  }
}
```

### 3.3 Solver 输入转换与错误码

- 仅当顶层 `status == "success"` 才调用 Solver；`warning` 与 `error` 均不调用。
- `rows = board_size`、`cols = board_size`（当前识别器只支持正方形棋盘）。
- `rowClues = row_clues`、`colClues = col_clues`，直接使用结构化二维整数数组，不重新解析 `row_clues_text`；`10~15` 保持为单个整数，不拆分。
- 预算沿用 S2/S3 已验证默认值：`maxSolutions=2`、`maxNodes=200000`、`timeoutMs=3000`、`maxDepth=512`。
- 识别成功但线索/尺寸缺失或畸形时返回结构化 `solver.status=ERROR`，不崩溃；已覆盖 `recognition_not_success`、`invalid_board_size`、`invalid_clue_structure` 等错误码及可定位路径（如 `row_clues[1][0]`）。

## 4. 调用流程

1. Auto.js 6 写请求文件（可选 `solve: true`）并启动识别 Activity。
2. `MainActivity` 读取请求，按原流程执行模板加载、布局定位、字符切分与识别。
3. 识别流程结束后，仅当 `solve=true` 时调用 `SolverIntegration.attachIfRequested(response, true)`。
4. `SolverIntegration.solveFromRecognition` 检查顶层状态，转换 `SolverInput`，调用 `NonogramSolveFacade.solve(input, SolverBudget())`。
5. `SolverJson` 把 `SolveOutput` 序列化为 `solver` 对象并写入响应。
6. 按原原子写入流程写出结果 JSON；Auto.js 读取并校验 `request_id`。
7. 全流程不生成点击动作、不转换屏幕坐标、不操作游戏。

## 5. 单元测试结果

命令：

```powershell
gradle.bat -p android-recognizer :app:testDebugUnitTest --console=plain
```

结果：**30/30 PASS，0 failures，0 errors，0 skipped，BUILD SUCCESSFUL**。

- 原有 S2/S3 测试：19 个全部通过（`SolverValidationTest` 4、`SolverUniqueAndRealGameTest` 7、`SolverStatusAndBacktrackingTest` 8）。
- 新增 S4 集成测试：`SolverIntegrationTest` 11 个全部通过：
  1. `real 10x10 recognition json attaches unique solver with validated answer`
  2. `real 15x15 level35 recognition json keeps two-digit clue 10 and solves unique`
  3. `solve false or missing solve keeps response unchanged and does not invoke solver`
  4. `multiple recognition clues serialize multiple with two sample solutions`
  5. `unsolvable recognition clues serialize unsolvable not error`
  6. `invalid clues return structured solver error without overwriting recognition success`
  7. `budget exhaustion serializes error not unique`
  8. `recognition error does not call solver and preserves top status and error`
  9. `recognition warning is not silently treated as success`
  10. `missing or malformed clues and board size return structured errors`
  11. `clue count mismatch is passed to solver validator as invalid input error`

日志与 XML：`reports/S4/logs/gradle_testDebugUnitTest.log`、`reports/S4/junit-xml/TEST-*.xml`。

说明：多解、无解、非法线索、预算耗尽和 warning 场景通过 JVM 集成单测覆盖（真实游戏识别图均为唯一解，无法稳定构造多解/无解截图）；Windows/JVM 单测不能代替 Android 真机验证，真机部分见第 7 节。

## 6. 17 张 golden 识别回归

使用新 APK 重跑 `scripts/run_android_batch.ps1 -Compare`：

- 结果：**17/17 PASS，fail=0**（4 张 10×10 + 13 张 15×15）。
- 已有识别字段数量与语义未变化；新 APK 输出的 17 个 `android_results/case_*.json` 均**不包含 `solver` 字段**。
- 完整日志：`reports/S4/logs/17_golden_regression.log`；汇总：`android_results/compare_report.json`。

## 7. MuMu 真机实测

测试环境：MuMu `emulator-5554`，Android 12 / API 32，x86_64，720×1280；Auto.js 6.8.1；新 APK `dist/shuzhi-recognizer-0.6.0-s4-x86_64-debug.apk`（与构建产物 `android-recognizer/app/build/outputs/apk/debug/app-debug.apk` 完全相同，SHA256 `9d43b023103de68b9694dd1846031626e04fca91d6bac6e8c2e8252add974ea2`）。

### 7.1 文件 IPC 实测

| 用例 | 请求要点 | 顶层结果 | Solver / 兼容性 | APK/solver 耗时 | 证据（`android_results/s4/`） |
|---|---|---|---|---|---|
| 旧请求缺少 `solve` | 无 `solve` 字段 | `status=success`，N=10 | 无 `solver` 字段，兼容旧行为 | 138 ms / — | `request_old_missing_solve_*.json`、`response_old_missing_solve_*.json` |
| `solve=false` | `solve:false` | `status=success`，N=10 | 无 `solver` 字段，不调用 Solver | 195 ms / — | `request_solve_false_*.json`、`response_solve_false_*.json` |
| 10×10 真实截图 + `solve=true` | `testdata/screenshots/10MuMu-20261216-094514-750.png` 对应设备图 | `status=success`，N=10 | `UNIQUE`，validation 双 true，答案匹配期望，filled=62 | 193 ms / 8 ms | `request_solve_true_10x10_*.json`、`response_solve_true_10x10_*.json` |
| 15×15 第 35 关 + `solve=true` | `testdata/screenshots/level35_real_20261217_1509.png` 对应设备图 | `status=success`，N=15 | `UNIQUE`，validation 双 true，答案匹配期望，filled=115 | 256 ms / 4 ms | `request_solve_true_15x15_level35_*.json`、`response_solve_true_15x15_level35_*.json` |
| 图片不存在 + `solve=true` | 输入路径不存在 | `status=error`，`error=IllegalStateException: input image not found...` | `solver.status=ERROR`，`error_code=recognition_not_success`，`error_path=status`，`solution=null` | — | `request_recognition_error_solve_true_*.json`、`response_recognition_error_solve_true_*.json` |
| 非棋盘图片 + `solve=true` | 设备 `/sdcard/Download/shuzhi/input/bad.png` | `status=error`，`error=board-not-plausible` | `solver.status=ERROR`，`error_code=recognition_not_success`，`error_path=status`，`solution=null` | — | `request_recognition_error_bad_image_*.json`、`response_recognition_error_bad_image_*.json` |

### 7.2 Auto.js 6 实测（固定图片与实时截屏）

通过 ADB 启动 Auto.js 6 `RunIntentActivity` 执行脚本，请求与完整响应均从设备拉回归档：

| 用例 | request_id | 顶层 | Solver 状态与校验 | 答案/线索核对 | 耗时（client / APK / solver） | 证据（`android_results/s4/`） |
|---|---|---|---|---|---|---|
| Auto.js 固定图 10×10（`solve=true`） | `ajs-1797496485678` | `success`，N=10 | `UNIQUE`，validation=true/true，filled=62 | 完整响应 `solver.solution` 与 10×10 期望答案一致；行列线索 10/10 条 | 461 ms / 203 ms / 0 ms | `autojs_10x10_summary.json`、`autojs_10x10_full_request.json`、`autojs_10x10_full_response.json` |
| Auto.js 固定图 15×15 第 35 关（`solve=true`） | `ajs-1797496490721` | `success`，N=15 | `UNIQUE`，validation=true/true，filled=115 | 完整响应 `solver.solution` 与第 35 关期望答案一致；行/列线索各 15 条 | 360 ms / 255 ms / 2 ms | `autojs_15x15_level35_summary.json`、`autojs_15x15_level35_full_request.json`、`autojs_15x15_level35_full_response.json` |
| Auto.js 实时截屏（模拟器当前第 35 关空棋盘，`CAPTURE_FROM_SCREEN=true`，`solve=true`） | `ajs-1797496517113` | `success`，N=15 | `UNIQUE`，validation=true/true，filled=115 | 识别线索与第 35 关完全一致；答案与期望一致；截屏已存档 | 1409 ms / 238 ms / 2 ms | `live_autojs_summary.json`、`live_autojs_summary_meta.json`、`live_autojs_full_request.json`、`live_autojs_full_response.json`、`live_autojs_screen.png` |
| Auto.js `-NoSolve`（`solve=false`） | `ajs-1797496537885` | `success`，N=10 | 请求 `solve=false`；完整响应无 `solver` 字段 | 兼容旧行为 | 256 ms / 160 ms / — | `autojs_10x10_nosolve_summary.json`、`autojs_10x10_nosolve_full_request.json`、`autojs_10x10_nosolve_full_response.json` |

实时截屏文件：`live_autojs_screen.png`（391,009 bytes，SHA256 `f235854fdb9c1b32528007cd25e411258a905077110be74dfaaf48fbaa9779ab`），画面为游戏“主线 - 第2章 第35关”棋盘及 Auto.js 识别调用提示，未执行点击。

### 7.3 答案与耗时核对

- 10×10 真实关卡：`solver.status=UNIQUE`，独立校验 `row_clues_match=true`、`col_clues_match=true`，`filled_cells=62`，`solution` 与 `SolverFixtures.real10x10Expected` 逐行一致。
- 15×15 第 35 关：`solver.status=UNIQUE`，独立校验 `row_clues_match=true`、`col_clues_match=true`，`filled_cells=115`，`solution` 与 `SolverFixtures.real15x15Level35Expected` 逐行一致；两位数线索如 `10` 在识别输出与求解输入中均保持为单个整数。
- 真机单次求解耗时（`solver.stats.elapsed_ms`）：10×10 约 0–8 ms；15×15 第 35 关约 2–4 ms；APK 侧总耗时约 193–256 ms（不含 Auto.js 轮询/启动开销），Auto.js 客户端总耗时约 360–461 ms（实时截屏含 3 秒启动延迟，客户端计时约 1409 ms）。
- 以上均为单次观测，不构成性能基准；Android 真机结果依赖 MuMu 当前环境。

## 8. 兼容性与边界结论

- 旧请求（无 `solve` 字段）、`solve=false`、Auto.js `-NoSolve` 均返回原识别响应，无 `solver` 字段。
- 17 张 golden 识别回归全部通过，原字段未变。
- `solve=true` 仅在识别 `status=="success"` 时执行求解；识别 `warning`/`error` 不调用 Solver，返回结构化 `solver.status=ERROR` 与 `error_code=recognition_not_success`，不覆盖顶层 `status`/`error`。
- Solver 的 `ERROR`、`UNSOLVABLE`、`MULTIPLE` 均不会伪装成 `UNIQUE`；预算耗尽/超时返回 `ERROR`。
- 未实现坐标转换或点击，不修改游戏。

## 9. 已知问题与后续限制

1. 当前只支持正方形识别输出：`rows = cols = board_size`；非正方形棋盘、`board_bbox` 至点击坐标转换留到 S5。
2. 本轮没有实现 S5 坐标转换、S6 Auto.js 点击或通关验证；用户要求在点击部分写好前先由用户核对答案和坐标，后续点击测试另行通知。
3. 多解、无解、非法线索和预算耗尽由 JVM 集成单测覆盖，未在 Android 真机上构造对应截图测试；真机验证覆盖识别回归、真实唯一解、兼容性、识别失败和 Auto.js 全链路。
4. 真机耗时为单次观测，不同启动冷热状态会有波动；`debug_mode=true` 的响应包含完整诊断明细，体积较大。
5. 真实第 35 关截图仅作为 S4 复现素材加入 `testdata/screenshots/`，未改动 17 张 golden 基线。

## 10. 交付物索引

- 源码与测试：见第 2 节文件清单；JUnit XML 与日志：`reports/S4/`。
- 真机证据：`android_results/s4/`（完整请求、完整响应、Auto.js 汇总、实时截屏、`file_ipc_summary.json`、`autojs_summary.json`、`live_autojs_summary_meta.json`、`s4_evidence_index.json`）。
- 识别回归：`android_results/compare_report.json`、`android_results/case_01..17.json`、`reports/S4/logs/17_golden_regression.log`。
- 新 APK：`dist/shuzhi-recognizer-0.6.0-s4-x86_64-debug.apk`（SHA256 `9d43b023103de68b9694dd1846031626e04fca91d6bac6e8c2e8252add974ea2`）；校验和：`dist/SHA256SUMS.txt`。
- Auto.js 示例：`autojs6/recognize_client.js`（当前 SHA256 `44b7f72c298e65efd944084979deb29e0e224f4d9051dfcda97319d233aac991`；自测入口按“标题 + 每行一条线索/每行一条答案”打印到 Auto.js 日志）；复验脚本：`scripts/run_autojs6_ipc.ps1`。
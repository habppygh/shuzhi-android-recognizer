# S4 最终审计（补齐验收证据）

审计日期：2026-12-17
验收基线：S4 实现提交 `6c930af` + Auto.js 逐行日志补充 `49d7394`；本审计复核后续 S5/S6 改动未破坏 S4 行为。

## 结论

**S4 通过。** 用户/评审提出的四项补充项均有 MuMu 真机或 APK 实测证据：

| 验收项 | 结果 | 证据 |
|---|---|---|
| 17 张 Golden 图片识别回归 | **17/17 PASS, fail=0** | `reports/S4/logs/17_golden_regression.log`、`android_results/compare_report.json`；S5 APK 复跑 17/17 见 `reports/S5/logs/17_golden_compare.log` |
| 旧请求不传 `solve` 兼容 | 通过：`status=success N=10/15`，响应**无** `solver`、**无** `coordinates` 字段 | `android_results/s4/request_old_missing_solve_*.json` 及对应 response；`android_results/s5/response_old_missing_solve.json`（S5 APK 复测：N=15, hasSolver=False, hasCoords=False） |
| `solve=false` / Auto.js `-NoSolve` 兼容 | 通过：仅识别，无 `solver` | `android_results/s4/autojs_10x10_nosolve_full_response.json`（request.solve=false，response 无 solver）；`reports/S5/android_results_golden/case_01..17.json` 均无 `solver`/`coordinates` |
| 非棋盘图片按原逻辑处理 | 通过：顶层 `status=error`、`error=board-not-plausible`；`solver` 与 `coordinates` 均为 `ERROR`/`recognition_not_success`，不掩盖识别错误 | `android_results/s4/response_recognition_error_bad_image_s4-badimg-163556.json`；S5 APK 复测 `android_results/s5/response_bad_image_solve_coords.json` |
| APK 内 Solver 在 MuMu Android 实际运行 | 通过：文件 IPC 与 Auto.js 实时截屏均 `UNIQUE`，独立校验 `true/true`，答案与期望一致 | `android_results/s4/response_solve_true_10x10_*.json`（filled=62, solver 8ms, APK 193ms）；`response_solve_true_15x15_level35_*.json`（filled=115, solver 4ms, APK 256ms）；`live_autojs_full_response.json`（第35关，solver 2ms, APK 238ms, client 1409ms） |

## 边界

- S4 不包含坐标转换和点击；S5 的坐标与悬浮验证见 `docs/S5_COORDINATE_OVERLAY.md`，S6 点击脚本见 `docs/S6_CLICK_EXECUTION.md`。
- MuMu 真机未构造多解/无解截图，`MULTIPLE` / `UNSOLVABLE` 由 JVM 单元测试覆盖（`SolverStatusAndBacktrackingTest`）。
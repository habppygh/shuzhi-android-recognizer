# 项目状态（上下文入口）

- 当前阶段：**阶段 3 完成**（Android 完整识别引擎已移植，并与阶段 1 golden baseline 逐步骤对比 **17/17 PASS**）；下一步阶段 4：Auto.js 6 文件 IPC 实际调用与接口文档。
- 文档：
  - `docs/01_audit_and_plan.md`（阶段 0 审计/分步计划）
  - `docs/02_golden_baseline.md`（阶段 1 golden baseline + 动态 N 参考）
  - `docs/03_android_smoke.md`（阶段 2 工具链/最小 APK 实测）
  - `docs/04_parity_step3.md`（阶段 3 完整引擎移植与逐步骤对照报告）
- 新 GitHub 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public）
- Python 基准：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，未修改；`git status` 干净）
- 便携工具链：`C:\Users\946955300\shuzhi-android-toolchain`（JDK 17.0.21.1 / Gradle 8.7 / Android SDK platform-tools + android-34 + build-tools 34.0.0 / OpenCV Android 5.1.0）
- MuMu ADB 固定设备：`emulator-5554`；ADB 路径 `C:\Program Files\Netease\MuMu\nx_main\adb.exe`
- MuMu 环境：Android 12 API 32，x86_64，720×1280@320dpi，约 4GB 内存；AutoJs6 已装；MCP 当前 401，ADB 可用。
- Android 工程：`android-recognizer/`，包名 `com.habppygh.shuzhi.recognizer`，compileSdk 34 / minSdk 24 / targetSdk 32，`abiFilters=x86_64`；debug APK 约 73.66MB；算法版本 `android-0.3.0`。
- 阶段 3 实测结果（2026-12-17，最终构建后重跑）：
  - 构建 `scripts\build.ps1` 成功；`scripts\run_android_batch.ps1` 批量真机运行 17 张；`python reference_py\compare_android.py --android-dir android_results` 输出 **17/17 PASS, fail=0**；
  - 覆盖 4 张 10×10（N=10）+ 13 张 15×15（N=15，含带人工标注“副本”图与裁剪图），全部 `status=success`、`method=grid+plates`、117 模板全部加载；
  - 对照字段：布局（board/cell/col_block/row_block/checks/offset_ok/capacity/plate_bboxes/n_detection/grid/trials）、顶层 board_size/board_bbox/cell_size、行列线索文本与结构化数组、每块板 bbox、逐字块 `s/e/w/h/pred/d1/bbox/ink_px/norm_sha256/top3`、advances/edge_gaps/groups/clues/residue 全一致；grid xs/ys 容差 1e-3px；
  - 异常路径：非棋盘图 -> `status=error,error=board-not-plausible,warnings=[no-valid-board]`；缺失图片 -> `status=error` + 明确 error，均原子写 JSON；
  - 耗时（非性能基准）：elapsed_ms 最小 674 / 中位 910 / 平均 953.5 / 最大 1609 ms（含每次 117 模板资源解码、读图、布局+识别、写 JSON；阶段 5 再做缓存/优化与系统测量）；
  - 证据留存：`android_results/case_01..17.json`、`android_results/index.json`、`android_results/compare_report.json`。
- 阶段 4 待办（下一步）：
  1. 新增 `docs/05_autojs6_ipc_interface.md`（请求/响应字段、状态语义、错误处理、文件路径约定、版本字段）；
  2. 编写 Auto.js 6 调用示例（写入/传递请求 -> 启动 ACTION_RECOGNIZE -> 轮询/读取 JSON -> 解析 row_clues/col_clues -> 异常与超时处理）；
  3. 在 MuMu Auto.js 6 中真机验证（若 MCP/helper 不可用，用 ADB 启动 Auto.js 脚本/验证脚本文件与日志，记录证据）；
  4. 提交推送并更新状态。
- 关键移植约束（已保持）：BGR 阈值、INSET=2、INK_THRESHOLD=12、残渣清理、投影切分、N1_h24_center（32 画布/目标高 24/INTER_LINEAR/阈值 128）、Hamming 1024、并列按 (distance,digit,index)、ADV_MERGE_MAX=16.0；10~15 整块模板不拆；银行家舍入 `Math.rint`；关键链路无硬编码 15。
- 最近测试：阶段 3 对比 17/17 PASS（2026-12-17）。
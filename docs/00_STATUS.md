# 项目状态（上下文入口）

- 当前阶段：**阶段 4 完成**（Auto.js 6 文件 IPC 接口 + 真机端到端验证 + 接口文档）；下一步阶段 5：性能与异常鲁棒性（模板缓存、冷/热启动、内存、异常截图），再做阶段 6 全量回归与最终交付包。
- 文档：
  - `docs/01_audit_and_plan.md`（阶段 0 审计/分步计划）
  - `docs/02_golden_baseline.md`（阶段 1 golden baseline + 动态 N 参考）
  - `docs/03_android_smoke.md`（阶段 2 工具链/最小 APK 实测）
  - `docs/04_parity_step3.md`（阶段 3 完整引擎移植与逐步骤对照报告）
  - `docs/05_autojs6_ipc_interface.md`（阶段 4 文件 IPC 接口与 Auto.js 6 实测）
- 新 GitHub 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public）
- Python 基准：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，未修改；`git status` 干净）
- 便携工具链：`C:\Users\946955300\shuzhi-android-toolchain`（JDK 17.0.21.1 / Gradle 8.7 / Android SDK platform-tools + android-34 + build-tools 34.0.0 / OpenCV Android 5.1.0）
- MuMu ADB 固定设备：`emulator-5554`；ADB 路径 `C:\Program Files\Netease\MuMu\nx_main\adb.exe`
- MuMu 环境：Android 12 API 32，x86_64，720×1280@320dpi，约 4GB 内存；Auto.js 6 实测版本 6.8.1；MCP 端点 401，采用 ADB 启动 Auto.js 脚本（`RunIntentActivity`）。
- Android 工程：`android-recognizer/`，包名 `com.habppygh.shuzhi.recognizer`，compileSdk 34 / minSdk 24 / targetSdk 32，`abiFilters=x86_64`；debug APK 约 73.66MB；算法版本 `android-0.4.0`；模板版本 `digits-117-f03ffb4`。
- 阶段 4 实测结果（2026-12-17）：
  - APK 新增 `request_path` JSON 文件请求入口（保留 Intent extras 兼容；extras 优先）；结果仍 `.tmp` + 原子重命名写入；
  - `autojs6/recognize_client.js`：Auto.js 6 写请求 → 启动识别 Activity → 轮询读取结果 → 校验 `request_id` → 解析线索；使用 `let`，无 `const`；
  - 真机端到端（ADB 启动 Auto.js 6 脚本）：10×10 `status=success N=10 warnings=0`、行列线索与 golden 完全一致（APK 505ms / 客户端 757ms）；15×15 `status=success N=15 warnings=0`、线索与 golden 完全一致（APK 529ms / 客户端 657ms）；
  - 复验脚本 `scripts/run_autojs6_ipc.ps1` 实测通过（10×10：N=10，client_ms=677，apk_ms=356）；
  - 用 `android-0.4.0` APK 重跑阶段 3 全量回归：`scripts/run_android_batch.ps1 -Compare` → **17/17 PASS, fail=0**；
  - 证据：`android_results/autojs6_ipc_10x10.json`、`android_results/autojs6_ipc_15x15.json`、`android_results/autojs6_request_sample.json`、`android_results/compare_report.json`。
- 阶段 5 待办：
  1. 模板一次性加载/缓存（避免每次识别重复解码 117 模板），输出冷启动/热启动、10×10/15×15、峰值内存等真实测量；
  2. Auto.js 直接截屏（`requestScreenCapture`）到 APK 的集成验证；
  3. 异常/边界鲁棒性检查与记录。
- 关键移植约束（已保持）：BGR 阈值、INSET=2、INK_THRESHOLD=12、残渣清理、投影切分、N1_h24_center（32 画布/目标高 24/INTER_LINEAR/阈值 128）、Hamming 1024、并列按 (distance,digit,index)、ADV_MERGE_MAX=16.0；10~15 整块模板不拆；银行家舍入 `Math.rint`；关键链路无硬编码 15。
- 最近测试：阶段 4 Auto.js 6 端到端 10×10/15×15 均成功，阶段 3 回归 17/17 PASS（2026-12-17）。
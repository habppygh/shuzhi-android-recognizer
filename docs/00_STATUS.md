# 项目状态（上下文入口）

- 当前阶段：**阶段 2 完成**（便携工具链 + Android 最小冒烟 APK 在 MuMu 实测通过）；下一步进入阶段 3：算法移植与逐步对照。
- 文档：
  - `docs/01_audit_and_plan.md`（阶段 0 审计/分步计划）
  - `docs/02_golden_baseline.md`（阶段 1 golden baseline + 动态 N 参考）
  - `docs/03_android_smoke.md`（阶段 2 工具链/最小 APK 实测）
- 新 GitHub 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public）
- Python 基准：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，未修改；`git status` 干净）
- 便携工具链：`C:\Users\946955300\shuzhi-android-toolchain`（JDK 17.0.21.1 / Gradle 8.7 / Android SDK platform-tools + android-34 + build-tools 34.0.0 / OpenCV Android 5.1.0）
- MuMu ADB 固定设备：`emulator-5554`；ADB 路径 `C:\Program Files\Netease\MuMu\nx_main\adb.exe`
- MuMu 环境：Android 12 API 32，x86_64（支持 arm64-v8a 等），720×1280@320dpi，约 4GB 内存；AutoJs6 已装；MCP 当前 401，ADB 可用。
- Android 工程：`android-recognizer/`，包名 `com.habppygh.shuzhi.recognizer`，compileSdk 34 / minSdk 24 / targetSdk 32，当前 `abiFilters=x86_64`；debug APK 约 73.61MB。
- 阶段 2 实测结果（2026-12-17）：
  - `powershell -File scripts\build.ps1` 构建成功；`scripts\sync_templates.ps1` 同步 117 份模板 + manifest；`scripts\smoke_test.ps1` 在 MuMu 安装并运行成功；
  - OpenCV 5.1.0 加载成功（与 Python OpenCV 5.1.0 同版本），APK 内确认 `lib/x86_64/libopencv_java5.so`；
  - 117 模板全部从 assets 解码为 32×32（bad=0）；
  - 冒烟输入 720×1280 解码成功；输出 `/sdcard/Download/shuzhi/results/smoke.json` 原子写成功；`cmd appops set ... MANAGE_EXTERNAL_STORAGE allow` 有效；
  - `elapsed_ms` 398ms（首次）/657ms（复验，含 117 模板+图片解码的冒烟流程，不是完整识别耗时）；冷启动 `am start -W` 2467ms（首次）。
- 阶段 1 已验收（保持）：17/17 动态 N 通过；原 6 样本 150/150 线索一致；原仓干净。
- 阶段 3 待办（按顺序，小步提交）：
  1. 移植并单测 InkMask / CharBands / TemplateNormalizer / TemplateClassifier / AdvanceGrouper；
  2. 移植动态 N LayoutDetector（网格投影 + 板数仲裁 + 结构化错误）；
  3. 编排 RecognizerEngine，输出与 `baseline/golden/*.json` 同字段 JSON（debug 模式导出中间结果）；
  4. 17 张图逐项对比（棋盘 bbox/N、cell、板 bbox、字块切分、norm hash、pred/d1、分组、最终线索），差异必须归因到步骤；
  5. 更新 `docs/04_parity_step3.md` 并提交推送。
- 关键移植约束：BGR 阈值、INSET=2、INK_THRESHOLD=12、残渣清理、投影切分、N1_h24_center（32 画布/目标高 24/INTER_LINEAR/阈值 128）、Hamming 1024、并列按 `(distance, digit)`、ADV_MERGE_MAX=16.0；10~15 整块模板不拆；Python `round` 用银行家舍入（用 `Math.rint` 语义）；列板 `img_bbox` 原字段宽高颠倒已记录，Android 输出真实 bbox。
- 最近测试：阶段 2 冒烟 PASS（2026-12-17）；阶段 1 `verify_baseline.py` PASS。

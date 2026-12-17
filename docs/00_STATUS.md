# 项目状态（上下文入口）

- 当前阶段：**阶段 1 完成**（Python golden baseline + 动态 N 参考实现）；下一步进入阶段 2：本机便携 Android 工具链 + 最小 APK 验证。
- 文档：
  - `docs/01_audit_and_plan.md`（阶段 0 审计/分步计划）
  - `docs/02_golden_baseline.md`（阶段 1 golden baseline）
- 新 GitHub 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public）
- Python 基准：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，未修改；`git status` 干净）
- 用户确认构建方式：本机便携工具链（JDK 17 + Android cmdline-tools + platform/build-tools）
- MuMu ADB 固定设备：`emulator-5554`；ADB 路径 `C:\Program Files\Netease\MuMu\nx_main\adb.exe`
- 环境要点：Windows；Python 3.13.16 / OpenCV 5.1.0 / NumPy 2.5.5；本机暂缺 JDK/Android SDK/Gradle；MuMu Android 12 API 32，ABI `x86_64,arm64-v8a,x86,armeabi-v7a,armeabi`，720×1280@320dpi，约 4GB 内存；AutoJs6 已装，MCP 当前 401，ADB 可用。
- 测试数据：`testdata/screenshots/` 17 张（慢图浏览 16 张截图 + 1 张裁剪样本），`testdata/manifest.json` 含 SHA256。
- 阶段 1 验收结果：
  - 模板 117 份（类 0~15），全部加载；
  - 动态 N 参考 17/17 `ok=True`、`method=grid+plates`；10×10 四张 N=10，15×15 十三张 N=15；
  - 动态参考与冻结识别线索 17/17 一致；原 6 张样本与 `results/v2_results.json` 150/150 一致；
  - 逐字块重算差异 0；强制兜底路径 16/16 非标注图通过；原 Python 仓库保持干净。
- 复现：`python reference_py\export_baseline.py` → `python reference_py\verify_baseline.py`
- 阶段 2 待办：
  1. 下载/配置便携 JDK 17 + Android cmdline-tools + platform-tools + build-tools/platform；
  2. 建 `android-recognizer/` Gradle 工程，确认 OpenCV Android SDK 含 `x86_64` native 库；
  3. `scripts/sync_templates.ps1` 同步 117 模板到 assets + manifest；
  4. 最小 APK 安装到 `emulator-5554`，验证 OpenCV 加载、读图、写最小 JSON；
  5. 更新 `docs/03_android_design.md` 并提交推送。
- 最近测试：阶段 1 `verify_baseline.py` PASS（2026-12-17）。

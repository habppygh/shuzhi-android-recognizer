# 项目状态（上下文入口）

- 当前阶段：**阶段 0 完成待确认**（审计 + 分步计划已完成）
- 文档：`docs/01_audit_and_plan.md`
- Python 基准：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，不改源码/模板/参数）
- 新项目路径（待建 GitHub 仓库）：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat-3\shuzhi-android-recognizer`
- MuMu ADB 固定设备：`emulator-5554`（ADB 路径 `C:\Program Files\Netease\MuMu\nx_main\adb.exe`）
- 环境要点：Windows；Python 3.13.16 / OpenCV 5.1.0 / NumPy 2.5.5；本机缺 JDK/Android SDK/Gradle；MuMu Android 12 API 32，ABI `x86_64,arm64-v8a,x86,armeabi-v7a,armeabi`，720×1280@320dpi，约 4GB 内存；AutoJs6 已装，MCP 当前 401，ADB 可用。
- 测试图片来源：MuMu“慢图浏览”（`com.shanjiancaofu.gallery.preview`，RelaxPic 0.1.59）显示 16 张照片，均在 `/sdcard/Screenshots`，Windows 镜像 `D:\我的文档\MuMu共享文件夹\Screenshots`。
- 当前阻塞/待确认：
  1. 新 GitHub 仓库名/可见性（默认 `shuzhi-android-recognizer` public）
  2. APK 构建环境（本机便携 JDK17+Android SDK，或 GitHub Actions，或用户提供已有路径）
- 阶段 1 待办（确认后执行）：创建新仓库 → 建 `testdata/` 与 SHA256 manifest → `reference_py/` golden baseline → 动态 N 参考实现（不修改原仓）→ 15×15/10×10 回归 → 提交推送。
- 最近测试：本轮仅只读审计与环境探测；未修改原仓库，未生成业务代码/APK。
- 新 GitHub 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public，已创建）
- 用户确认构建方式：本机便携工具链（JDK 17 + Android cmdline-tools + platform/build-tools）

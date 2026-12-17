# shuzhi-android-recognizer

数织提示识别 Android 轻量模块（Kotlin + OpenCV Android SDK，复用 Python 项目的 117 份 32×32 模板 1-NN）。

- 原 Python 基准：`habppygh/shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，不修改）
- 目标：APK 负责图像读取、棋盘/提示板定位、字符切分、模板 1-NN、分组与 JSON 输出；Auto.js 6 负责游戏操作、流程与异常处理
- 当前阶段：阶段 3 完成（完整识别引擎移植，golden 逐步骤对照 17/17 PASS），详见 `docs/04_parity_step3.md`
- 状态入口：`docs/00_STATUS.md`

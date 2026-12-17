# 交付清单与验收对照

## 1. 最终交付

- 交付包：`数织Android识别_Android轻量识别模块_最终交付_20261217.zip`
- 仓库：https://github.com/habppygh/shuzhi-android-recognizer （public，`main` 分支）
- 交付包内顶层目录：`shuzhi-android-recognizer/`
- 原 Python 基准（只读冻结）：`habppygh/shuzhi-hint-recognition-v2` @ `f03ffb4`，未修改、`git status` 干净

## 2. 核心产物

| 产物 | 包内路径 | 说明 |
|---|---|---|
| 可安装 APK | `dist/shuzhi-recognizer-0.5.0-x86_64-debug.apk` | 77,243,102 字节（73.66MB），SHA256 `5900c80ec158876a50e196ee3d2b404592435e01bfbb36ba723568475a11c6ce`；仅 x86_64，适用于本机 MuMu Android 12 |
| APK 校验文件 | `dist/SHA256SUMS.txt` | APK SHA256 |
| Auto.js 6 调用示例 | `autojs6/recognize_client.js` | 文件 IPC 请求/轮询/校验/解析；含 `recognizeImage`、`recognizeScreen`、`captureScreenTo`、`extractClues` |
| 状态入口 | `docs/00_STATUS.md` | 当前状态与阶段总览 |
| 阶段 0 审计/计划 | `docs/01_audit_and_plan.md` | 算法审计、Android 方案与分阶段计划 |
| 阶段 1 golden/动态 N | `docs/02_golden_baseline.md` | 17 图 golden baseline 与动态 N 参考 |
| 阶段 2 工具链/冒烟 | `docs/03_android_smoke.md` | 便携工具链与最小 APK 实测 |
| 阶段 3 逐步骤对照 | `docs/04_parity_step3.md` | 完整引擎移植与逐字段对照 |
| 阶段 4 IPC 接口 | `docs/05_autojs6_ipc_interface.md` | 请求/响应字段、状态语义、Auto.js 6 实测 |
| 阶段 5 性能报告 | `docs/06_performance_robustness.md` | 模板缓存、冷/热启动、内存、截屏验证 |
| 阶段 6 回归报告 | `docs/07_final_regression.md` | 最终验收结果与负例证据 |
| 安装/模板更新说明 | `docs/08_install_and_template_update.md` | MuMu 安装授权、Auto.js 6 用法、模板更新流程、FAQ |
| 本清单 | `docs/09_delivery_manifest.md` | 交付清单与验收对照 |
| Android 源码 | `android-recognizer/` | Gradle 工程 + Kotlin 源码 + 117 模板 assets + manifest |
| Python 参考/对照 | `reference_py/` | 动态 N 参考、golden 生成/校验、Android 对照脚本 |
| 基准与测试图 | `baseline/`、`testdata/` | 17 张截图、golden JSON、manifest/SHA256 |
| 实测证据 | `android_results/` | 17 张对照结果、compare_report、perf_benchmark、Auto.js IPC、负例 |
| 复验脚本 | `scripts/` | build / sync_templates / run_android_batch / run_autojs6_ipc / perf_benchmark |

## 3. 需求验收对照

| 要求 | 落实情况 | 证据 |
|---|---|---|
| Android 原生 APK（Kotlin/Java + OpenCV Android SDK） | Kotlin + `org.opencv:opencv:5.1.0`，包名 `com.habppygh.shuzhi.recognizer` | `android-recognizer/`、`docs/03` |
| 复用 117 份 32×32 模板与 1-NN Hamming | assets 117 模板，manifest 校验，每次识别模板 `expected=117 loaded=117 bad=0`；进程内只解码一次 | `android-recognizer/app/src/main/assets/templates/digits/`、`docs/04`、`docs/06` |
| 不引入 OCR/大型模型/网络/服务器 | 纯本地 OpenCV + 模板 1-NN；无 OCR/网络/服务 | 源码与构建依赖 |
| 保留原参数与行为 | INSET=2、INK_THRESHOLD=12、N1_h24_center 32/24/INTER_LINEAR/128、Hamming 1024、ADV_MERGE_MAX=16、10~15 整块、银行家舍入等 | `docs/04`、`compare_report.json` 17/17 PASS |
| 动态支持 10×10 与 15×15，关键链路不硬编码 15 | 布局/棋盘/行列板数量/棋盘尺寸动态；17 张含 4 张 10×10 + 13 张 15×15 | `docs/02`、`docs/04`、`android_results/compare_report.json` |
| 结构化 JSON 与异常处理 | 返回 status/error/warnings/board_size/board_bbox/cell_size/row_clues/col_clues 等；坏输入/非棋盘返回 error 不猜测 | `docs/05`、`android_results/neg_*.json` |
| 结果原子写 | `.tmp` + `fsync` + rename；失败回退 fallback 路径 | `MainActivity.kt`、`android_results/` |
| Auto.js 6 文件 IPC 调用 | 写 request JSON → 启动 `MainActivity` → APK 读请求 → 原子写响应 → Auto.js 轮询校验 request_id | `docs/05`、`autojs6/recognize_client.js`、`autojs6_ipc_*.json` |
| Auto.js 6 截屏可用 | `requestScreenCapture(false)=true`，720×1280 PNG 保存成功；截屏→IPC→结构化错误验证 | `docs/06`、`android_results/autojs6_capture_screen_launcher_error.json` |
| 性能测量 | 冷/热启动、模板加载、10×10/15×15、VmHWM/VmRSS/PSS 实测 | `docs/06`、`android_results/perf_benchmark.json` |
| 每阶段上传 GitHub | 阶段 0–6 分阶段提交并推送至 `habppygh/shuzhi-android-recognizer` | GitHub 提交历史 |
| 原 Python 基准不被破坏 | 原仓库 HEAD `f03ffb4`，`git status` 干净 | 最终检查记录 |
| 不伪造测试结果 | 所有 PASS/耗时均有 JSON 证据文件；限制与未验证项在 `docs/07` 第 7 节明确列出 | `android_results/`、`docs/07` |

## 4. 推荐验收步骤（MuMu + Auto.js 6）

1. 按 `docs/08_install_and_template_update.md` 安装 `dist/` 内 APK 并授权；
2. 推送 `autojs6/recognize_client.js` 到 `/sdcard/autojs6/`；
3. 在 Auto.js 6 中打开游戏关卡，运行 `recognizeScreen()`（或把当前截图保存后调用 `recognizeImage()`）；
4. 检查返回 JSON：`status=success`、`board_size=10/15`、`row_clues` 与 `col_clues` 各 N 条；
5. 如需 PC 端复验：运行 `scripts\run_autojs6_ipc.ps1`、`scripts\run_android_batch.ps1 -Compare`、`scripts\perf_benchmark.ps1`。

## 5. 校验

- APK SHA256：`5900c80ec158876a50e196ee3d2b404592435e01bfbb36ba723568475a11c6ce`
- 最终 zip 的 SHA256 由随附的 `.zip.sha256` 文件给出（压缩包自身不能包含自身哈希）。
- 解压后可在根目录执行 `Get-FileHash dist\shuzhi-recognizer-0.5.0-x86_64-debug.apk -Algorithm SHA256` 校验与 `dist\SHA256SUMS.txt` 一致。
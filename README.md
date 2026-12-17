# shuzhi-android-recognizer

数织（Nonogram）提示识别 Android 轻量模块：Kotlin + OpenCV Android SDK，复用 Python 基准项目的 117 份 32×32 模板 1-NN，不引入 OCR、大型模型、网络或服务器。

- 原 Python 基准：`habppygh/shuzhi-hint-recognition-v2` @ `f03ffb4`（保持冻结，未修改）
- 架构：Auto.js 6 截屏/请求 → 文件 IPC → Android 识别 APK（OpenCV 处理 + 模板 1-NN + 动态 N×N 布局）→ 原子写 JSON → Auto.js 6 读取
- 当前阶段：**S4 识别与求解集成完成**（在原有识别 APK 内可选调用纯 Kotlin Solver，旧接口完全兼容；尚未做坐标转换与点击）
- 算法版本：`android-0.5.0`；模板版本：`digits-117-f03ffb4`
- 离线回归：17 张截图（4 张 10×10 + 13 张 15×15）逐步骤对照 **17/17 PASS, fail=0**

## 交付物（最终 zip 内）

| 交付物 | 路径 |
|---|---|
| 可安装 APK（x86_64 debug，适配本机 MuMu，含 S4 可选求解） | `dist/shuzhi-recognizer-0.6.0-s4-x86_64-debug.apk` |
| 旧版识别 APK（阶段 6 交付，保留兼容） | `dist/shuzhi-recognizer-0.5.0-x86_64-debug.apk` |
| Auto.js 6 调用示例（含截屏 + 文件 IPC） | `autojs6/recognize_client.js` |
| 状态与文档索引 | `docs/00_STATUS.md` |
| JSON/文件 IPC 接口文档 | `docs/05_autojs6_ipc_interface.md` |
| 性能与鲁棒性报告 | `docs/06_performance_robustness.md` |
| S4 识别与求解集成报告 | `docs/S4_SOLVER_INTEGRATION.md` |
| 最终回归验收报告 | `docs/07_final_regression.md` |
| 安装、MuMu 配置与模板更新说明 | `docs/08_install_and_template_update.md` |
| 交付清单与校验 | `docs/09_delivery_manifest.md` |
| 全量源码（Gradle 工程 + Kotlin + 117 模板） | `android-recognizer/` |
| 基准/证据/复验脚本 | `baseline/`、`testdata/`、`android_results/`、`reference_py/`、`scripts/` |

## 快速使用

```powershell
# 1) 安装 APK 并授权（详见 docs/08）
adb -s emulator-5554 install -r dist\shuzhi-recognizer-0.6.0-s4-x86_64-debug.apk

# 2) 推送 Auto.js 6 示例脚本
adb -s emulator-5554 push autojs6\recognize_client.js /sdcard/autojs6/recognize_client.js

# 3) PC 端复验一键流程（推图 -> 启动 Auto.js 6 -> 读取结果）
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_autojs6_ipc.ps1 -ImagePath <本地截图.png>

# 4) 17 张 golden 全量对照
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_android_batch.ps1 -Compare
```

Auto.js 6 游戏脚本内调用：

```javascript
let res = recognizeImage("/sdcard/Download/shuzhi/input/shot.png", { timeoutMs: 15000, solve: true });
// 或：let res = recognizeScreen({ timeoutMs: 15000, solve: true });
if (res.status === "success") {
  let clues = extractClues(res);
  // clues.rows 从上到下 N 条；clues.cols 从左到右 N 条；每条是数字数组
  // solve:true 时 res.solver.status 为 UNIQUE / MULTIPLE / UNSOLVABLE / ERROR
  // res.solver.solution 为答案矩阵；res.solver.filled_cells 为填黑格坐标（S4 不点击）
}
```

## 文档索引

- `docs/00_STATUS.md` — 上下文入口/当前状态
- `docs/01_audit_and_plan.md` — 阶段 0 审计与分步计划
- `docs/02_golden_baseline.md` — 阶段 1 golden baseline 与动态 N 参考
- `docs/03_android_smoke.md` — 阶段 2 工具链与最小冒烟 APK
- `docs/04_parity_step3.md` — 阶段 3 完整引擎移植与逐步骤对照
- `docs/05_autojs6_ipc_interface.md` — 阶段 4 Auto.js 6 文件 IPC 与接口
- `docs/06_performance_robustness.md` — 阶段 5 模板缓存/性能/截屏实测
- `docs/07_final_regression.md` — 阶段 6 最终回归验收
- `docs/08_install_and_template_update.md` — 安装、MuMu 配置、模板更新
- `docs/09_delivery_manifest.md` — 交付清单与校验
- `docs/S4_SOLVER_INTEGRATION.md` — S4 识别与求解集成报告
- `docs/S1_SOLVER_ALGORITHM_AUDIT.md` — S1 求解算法选型与源码审计
- `docs/S2_S3_IMPLEMENTATION_TEST_REPORT.md` — S2/S3 独立 Kotlin 求解器实现与测试报告

GitHub：https://github.com/habppygh/shuzhi-android-recognizer
## S7 悬浮控制台（游戏画面内调参启动）

- 把 `autojs6/control_panel.js` 推到 `/sdcard/脚本/数织控制台.js`（同时保留 `/sdcard/autojs6/control_panel.js`，识别脚本结束后自动重开用）。
- 在 Auto.js 中运行“数织控制台”，切到关卡画面：悬浮窗可拖动/收起，参数步进调整（默认 点击开 / ±3px / 100ms / 100ms / 30ms），点“开始识别 / 执行点击”后控制台先隐藏再截屏，结束后自动回来显示结果。详见 `docs/S7_CONTROL_PANEL.md`。
# 阶段 6：最终回归验收报告

## 1. 验收结论

| 项目 | 结果 |
|---|---|
| 原 Python 基准仓库 | `C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2`，HEAD `f03ffb4`，`git status` 干净（未修改） |
| Android 算法版本 | `android-0.5.0` |
| 模板版本 | `digits-117-f03ffb4`（117 份 32×32 模板，全部加载 `bad=0`） |
| 17 张 golden 逐步骤对照 | **17/17 PASS, fail=0**（4 张 10×10 + 13 张 15×15） |
| Auto.js 6 真机端到端 | 10×10、15×15 均 `status=success`，行列线索与 golden 完全一致 |
| Auto.js 6 直接截屏 | `requestScreenCapture(false)=true`，输出 720×1280 PNG；截屏→IPC 链路已实测 |
| 负例/异常用例 | 非棋盘图、缺失图片、缺失请求文件、坏请求 JSON 均返回结构化 `status=error`，不崩溃 |
| Python 原版基准未破坏 | 是；Android 对照以阶段 1 golden 为只读基准 |

> 说明：17 张测试截图来自项目实际 MuMu 截图（慢图浏览 16 张 + 1 张裁剪样本），属于同源测试集，**不宣称是独立盲测 100% 准确率**。后续新增真实截图仍可能暴露新错误，按模板补充流程迭代。

## 2. 测试环境

- MuMu：`emulator-5554`，Android 12 / API 32，x86_64，720×1280@320dpi，约 4GB 内存
- Auto.js 6：`org.autojs.autojs6` 版本 6.8.1
- Android 识别 APK：`com.habppygh.shuzhi.recognizer`，compileSdk 34 / minSdk 24 / targetSdk 32，`abiFilters=x86_64`，debug 构建，`android-0.5.0`
- 便携工具链：JDK Temurin 17.0.21.1，Gradle 8.7，Android SDK platform-tools / platforms;android-34 / build-tools;34.0.0，OpenCV Android `org.opencv:opencv:5.1.0`

## 3. 17 张 golden 逐步骤对照

命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_android_batch.ps1 -Compare
```

结果：`SUMMARY: pass=17/17 fail=0`；`android_results/compare_report.json` 中每一行 `pass=true`、`diffs=[]`。

覆盖分布：

- 10×10：`case_01`–`case_04`（4 张，N=10，行 10 / 列 10）
- 15×15：`case_05`–`case_17`（13 张，N=15，行 15 / 列 15；包含带人工标注的 `MuMu-20261216-231028-790 - 副本.png` 和裁剪样本 `repo_level18_crop.png`）
- 全部 `status=success`、`method=grid+plates`、`warnings=[]`、模板 `expected=117 loaded=117 bad=0`

逐字段一致性（与阶段 1 golden 动态参考及原 Python 基准字段对比）：

- 布局：`layout.ok/error/n/board/cell/col_block/row_block/checks/offset_ok/capacity/plate_bboxes/n_detection/grid`；
- 顶层：`layout_ok / board_size / board_bbox / cell_size / n_detection / grid / col_plates / row_plates / col_clues / row_clues / col_clues_text / row_clues_text`；
- 每块提示板：`band_count / glyphs / advances / edge_gaps / old_clues / new_clues / groups / clues / residue`；
- 每个字块：`s / e / start / w / h / pred / d1 / bbox / ink_px / norm_sha256 / top3`；
- 网格线坐标 xs/ys 容差 `1e-3px`，其余字段精确一致；
- 10~15 两位数整块模板未拆分为单个数字；advance 合并阈值 16.0 保持；N1_h24_center 等参数保持。

证据：`android_results/case_01.json` … `case_17.json`、`android_results/index.json`、`android_results/compare_report.json`。

## 4. Auto.js 6 端到端复验（android-0.5.0）

| 用例 | 结果 | board_size | 线索与 golden | APK elapsed_ms | Auto.js 客户端总耗时 |
|---|---|---:|---|---:|---:|
| `10MuMu-20261216-094514-750.png` | `status=success`, `warnings=[]` | 10 | 完全一致 | 443 | 767 |
| `MuMu-20261216-083354-224.png` | `status=success`, `warnings=[]` | 15 | 完全一致 | 590 | 759 |

证据：`android_results/autojs6_ipc_10x10.json`、`android_results/autojs6_ipc_15x15.json`、请求样例 `android_results/autojs6_request_sample.json`。

Auto.js 6 直接截屏验证：

- `requestScreenCapture(false)` 返回 `true`；
- `captureScreen()` 得到 720×1280 图像，`images.save(..., "png", 100)` 保存成功（874596 字节）；
- 将 `CAPTURE_FROM_SCREEN` 置 `true` 在 MuMu 桌面（非棋盘）运行完整链路：Auto.js 截屏 → 写请求文件 → 启动识别 APK → 返回 `status=error, error=board-not-plausible, warnings=["no-valid-board"]`，客户端无崩溃；证据 `android_results/autojs6_capture_screen_launcher_error.json`。

## 5. 负例与异常用例（android-0.5.0 实测）

| 用例 | 证据文件 | 结果 |
|---|---|---|
| 非棋盘图片（MuMu 桌面截图） | `android_results/neg_not_board.json` | `status=error`, `error=board-not-plausible`, `warnings=["no-valid-board"]`, `board_size=null` |
| 输入图片不存在 | `android_results/neg_missing_image.json` | `status=error`, `error=IllegalStateException: input image not found: /sdcard/Download/shuzhi/input/notexist.png` |
| 请求文件不存在 | `android_results/neg_request_missing.json` | `status=error`, `error=IllegalStateException: request file not found: ...` |
| 请求文件坏 JSON | `android_results/neg_request_badjson.json` | `status=error`, `error=IllegalStateException: invalid request json: ...` |
| Auto.js 截屏非棋盘 → IPC | `android_results/autojs6_capture_screen_launcher_error.json` | `status=error`, `error=board-not-plausible`, `apk_elapsed_ms=71`, `client_elapsed_ms=1923` |

所有结果均为原子写入 JSON；客户端读取失败不会得到半截文件（`.tmp` 后重命名）。

## 6. 性能实测摘要（详见 `docs/06_performance_robustness.md`）

- 10×10：冷启动 wall 1662ms / APK 964ms；热启动 wall 400–594ms / APK 195–286ms；
- 15×15：冷启动 wall 1601ms / APK 802ms；热启动 wall 532–620ms / APK 313–380ms；
- 模板缓存：热启动 `template_cache_hit=true`、`template_load_ms=0`、`template_decode_ms=0`、`template_load_count=1`（每进程只解码一次 117 模板）；
- 内存：VmHWM 约 179–184MB（183148–187964kB），热态 TOTAL PSS 约 79–87MB，冷态约 103–107MB；
- 证据：`android_results/perf_benchmark.json`。

## 7. 已知边界与未验证项

- 未进行横屏、不同分辨率、极端缩放截图的测试；当前实测均为 MuMu 720×1280 竖屏截图。
- 未在实际游戏关卡画面中完成“Auto.js 实时截屏 → 识别成功”的正例（截屏 API 和 IPC 分别验证通过；桌面非棋盘验证了截屏→IPC 的完整错误路径）；游戏脚本接入后建议先跑一局实际关卡验证。
- 未做 release 包压缩/多 ABI 打包（当前仅 x86_64 debug APK，适配本机 MuMu）。
- 17 张测试集不是独立盲测；新增样本仍可能需要补充/修正模板。
- 未做长时间循环稳定性/内存泄漏测试。
- 未测试并发请求（设计上一次请求一个输出文件；客户端用唯一 request_id 规避）。

## 8. 最终交付物清单

- 可安装 APK：最终交付 zip 中 `dist/shuzhi-recognizer-0.5.0-x86_64-debug.apk`
- Auto.js 6 调用示例：`autojs6/recognize_client.js`
- 文档：`README.md`、`docs/00_STATUS.md`、`docs/01`–`docs/09`
- 复验脚本：`scripts/build.ps1`、`scripts/sync_templates.ps1`、`scripts/run_android_batch.ps1`、`scripts/run_autojs6_ipc.ps1`、`scripts/perf_benchmark.ps1`
- 证据与基准：`baseline/`、`testdata/`、`android_results/`、`reference_py/`
- 完整源码：`android-recognizer/`（Gradle 工程、Kotlin 源码、117 模板 assets）
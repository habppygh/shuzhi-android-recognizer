# 阶段 3：完整识别引擎移植与逐步骤对照

日期：2026-12-17

## 1. 本阶段完成内容

将阶段 1 的动态 N 参考实现（`reference_py/dynamic_layout.py`）与原 Python 冻结算法（`layout.py`、`inkmask.py`、`char_bands.py`、`m3_templates.py`、`tools/run_recognize_v2.py`）完整移植到 Android Kotlin + OpenCV 5.1.0：

- 动态 N×N 布局探测：颜色掩膜、形态学闭/开运算、8 连通域、列板底边聚类反推棋盘、网格线投影 `_line_runs`、`grid+plates` 仲裁、派生棋盘位置近似放宽与 warning、结构化错误；**关键链路不再硬编码 15**。
- 笔画掩膜与残渣清理：`INSET=2`、`INK_THRESHOLD=12`、贴边细条（≥半板长且≤3px 厚）、贴边碎屑（面积<40）清理。
- 投影法字符切分：`CharBands.runs`，逐字块 tight bbox 修正坐标、`ink_px`。
- `N1_h24_center` 归一化：目标高 24、32×32 画布、`INTER_LINEAR`、二值阈值 128、`Math.rint`（银行家舍入）贴居中。
- 117 份 32×32 模板 1-NN：Hamming 距离用 16×64bit 位打包 + `Long.bitCount`（与逐像素异或计数等价），并列按 `(距离, 数字, 模板顺序)` 取小，输出 pred/d1/top3/template_id。
- `advance ≤ 16` 分组：字块起点差归并、两位数整块（10~15）不拆分、`old_clues`/`new_clues`/`clues` 结构化输出。
- 完整 JSON 接口：`status`、`board_size`、`board_bbox`、`cell_size`、`row_clues`/`col_clues`（数字数组形式）与 `*_clues_text`（可读字符串）、`layout`/`n_detection`/`grid`/`trials`、逐板 `row_plates`/`col_plates`（含 glyph `norm_sha256`/`top3`/`bbox`）、`warnings`、`error`；输出使用 `.tmp` + `renameTo` 原子写。

### 新增/修改文件

| 文件 | 作用 |
|---|---|
| `android-recognizer/.../OpenCvUtils.kt` | Box/GridResult、Mat 字节与 SHA256 工具、pyRound（银行家舍入） |
| `android-recognizer/.../LayoutDetector.kt` | 动态 N 布局、网格投影、板数仲裁、trials 排序、结构化错误 |
| `android-recognizer/.../InkMask.kt` | ROI 内缩、非底板即笔画、残渣清理 |
| `android-recognizer/.../TemplateRecognizer.kt` | 模板加载、N1 归一化、1-NN、advance 分组、单板识别 |
| `android-recognizer/.../RecognizerEngine.kt` | 完整识别编排与 JSON 顶层结构 |
| `android-recognizer/.../MainActivity.kt` | ACTION_RECOGNIZE 入口、模板完整性校验、异常处理、原子写 |
| `reference_py/compare_android.py` | 只读对比 Android 输出与 golden baseline（逐步骤，不修改基准） |
| `scripts/run_android_batch.ps1` | 安装 APK、推送 17 张截图、批量调用、拉回 JSON、生成 index |
| `android_results/case_01..17.json` + `index.json` + `compare_report.json` | 本阶段 Android 实测输出与对照报告（证据留存） |

## 2. 验收方法

1. 重新构建 APK：`powershell -NoProfile -ExecutionPolicy Bypass -File scripts\build.ps1`（BUILD SUCCESSFUL，73.66 MB）。
2. 批量真机运行：`powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_android_batch.ps1`（MuMu `emulator-5554`，Android 12/API 32/x86_64）。
3. 逐步骤对比：`python reference_py\compare_android.py --android-dir android_results`。
4. 对照范围（与 golden `dynamic_reference.layout` / `frozen.plates`）：
   - 图像尺寸；
   - 布局 `ok/error/n/board/cell/col_block/row_block/checks/offset_ok/capacity/rejected_count/plate_bboxes`；
   - `n_detection` 全字段、`grid`（`ok/nx/ny/n/error`，`xs/ys` 容差 1e-3 px）、`trials` 全字段；
   - 顶层 `board_size/board_bbox/cell_size`；
   - `row_clues_text`/`col_clues_text` 与 golden `clue_rows`/`clue_cols` 完全一致；结构化 `row_clues`/`col_clues` 与文本逐项一致；
   - 每张图 30 块提示板（10×10 为 20 块）的 plate bbox、`band_count`、每个 glyph 的 `s/e/start/w/h/pred/d1/bbox/ink_px/norm_sha256/top3`、`advances/edge_gaps/old_clues/new_clues/groups/clues/residue`。

## 3. 验收结果（最终构建后重跑）

**17/17 PASS，fail=0**：

- 10×10 四张：`10MuMu-20261216-094514-750.png`、`10MuMu-20261216-094826-532.png`、`10MuMu-20261216-095133-758.png`、`10MuMu-20261217-002335-083.png`（全部 `N=10`、`method=grid+plates`）。
- 15×15 十三张：含 `MuMu-20261216-231028-790 - 副本.png`（带人工红/黑标注的图）与 `repo_level18_crop.png`（裁剪图），全部 `N=15`、`method=grid+plates`。
- 全部 17 张 `status=success`，`template_info: expected=117 / loaded=117 / bad=0`。
- 逐字块 `norm_sha256`、`top3`（含 `template_id` 与 `hamming`）、修正后 `bbox`、`d1` 与 Python golden 完全一致；Hamming/top3 无任何差异。
- 网格线 `xs/ys` 坐标与 Python 参考在 0.001px 容差内一致。
- 原 Python 基准仓库未修改（保持 `f03ffb4`）。

### 耗时记录（本阶段非性能优化基准）

单次 Activity 内部 `elapsed_ms`（包含 OpenCV 加载后、117 模板资源解码、读图、完整布局+识别、写 JSON）：

- 17 张：最小 674 ms，中位 910 ms，平均 953.5 ms，最大 1609 ms（未做模板缓存/降采样优化，阶段 5 再做系统性能测量与优化）。

## 4. 异常路径实测

| 用例 | 输入 | 实测输出 |
|---|---|---|
| 负例 1 非棋盘图 | `templates_all_contact_sheet.png` 推送到 `/sdcard/Download/shuzhi/input/bad.png` | `status=error`、`error=board-not-plausible`、`board_size=null`、`warnings=["no-valid-board"]`、行列板均为空、elapsed 871 ms；未输出猜测结果 |
| 负例 2 缺失图片 | `/sdcard/Download/shuzhi/input/notexist.png` | `status=error`、`error=IllegalStateException: input image not found: ...`、elapsed 224 ms；结果 JSON 仍原子写出 |

## 5. 已知差异与说明

- 原 Python `run_recognize_v2.py` 的旧字段 `img_bbox` 对列轴宽高写反；Android 输出的是修正后的 `bbox`（对应 golden `enriched bbox`），不保留旧错误字段。
- golden baseline 中 `d1` 与 `top3.hamming` 为 6 位小数；Android 同样四舍五入到 6 位后输出。
- `status` 取值：无错误且无警告为 `success`；有非致命提示（如可疑两位数分组、空字块、布局回退 warning）为 `warning`；硬错误（找不到棋盘、板数不匹配、模板加载不完整、图片读取失败等）为 `error`，并同时给出 `warnings`/`error`。
- 当前为 debug APK，OpenCV 5.1.0 x86_64 native 库导致体积约 73.66 MB；release 精简/ABI 扩展留待后续阶段评估。

## 6. 下一步（阶段 4）

- 编写 Auto.js 6 调用示例（文件请求 → 启动 ACTION_RECOGNIZE → 轮询/读取结果 JSON → 解析为行列线索）；
- 在 MuMu 的 Auto.js 6 中实际验证启动 APK、传递 extras、读写 `/sdcard/Download/shuzhi/` 路径、超时与错误结果处理；
- 输出 JSON 接口文档（请求/响应字段、状态码、异常语义）与 Auto.js 6 示例脚本。
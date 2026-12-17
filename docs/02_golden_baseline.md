# 阶段 1：Python golden baseline 与动态 N 参考实现

日期：2026-12-17

## 1. 范围

- 原 Python 仓库保持冻结：`shuzhi-hint-recognition-v2` @ `f03ffb4`，只读引用，不修改 `src/`、模板、参数或 `results/`。
- 新仓库新增：
  - `testdata/screenshots/`：慢图浏览 16 张原始截图 + 1 张原仓库裁剪样本 `repo_level18_crop.png`（共 17 张）。
  - `testdata/manifest.json`：每张图的 SHA256、宽高、来源、是否带人工标注。
  - `reference_py/common.py`：只读挂载原仓库模块。
  - `reference_py/dynamic_layout.py`：动态 N×N 布局参考实现（网格投影 + 提示板块数仲裁，去掉 15 默认猜测）。
  - `reference_py/export_baseline.py`：生成 golden baseline 与对照汇总。
  - `reference_py/verify_baseline.py`：阶段 1 自动验收。
  - `baseline/golden/*.json`：17 张图逐图 golden；`summary.json`；`baseline/manifest.json`。

## 2. 复现命令

```powershell
cd C:\Users\946955300\Doubao\chats\2026-12-16\new-chat-3\shuzhi-android-recognizer
python reference_py\export_baseline.py
python reference_py\verify_baseline.py
```

## 3. 验收结果（真实运行）

- 模板：117 份，类别 `0~15`，全部加载。
- 测试截图：17 张 = 10×10 四张 + 15×15 十三张。
- 动态 N 参考结果：**17/17 `ok=True`**，`method=grid+plates`。
  - 10×10 四张：`10MuMu-20261216-094514-750.png`、`...094826-532.png`、`...095133-758.png`、`10MuMu-20261217-002335-083.png` → `N=10`、`plates=10+10`、`ok=True`。
  - 15×15 十三张（含 1 张带红/黑人工标注的 `- 副本.png` 和 1 张裁剪样本）→ `N=15`、`plates=15+15`、`ok=True`。
- 冻结结果与动态参考的识别线索：**17/17 完全一致**（`clues_match_frozen=True`）。
- 原 6 张样本与 `results/v2_results.json` 逐板线索：**150/150 一致**。
- 冻结 `layout.py` 在 10×10 四张上仍为 `layout_ok=False`（符合审计发现），动态参考输出 `cell = board / N` 正确。
- 逐字块重新计算校验：`glyph_recompute_mismatches=0`；同时确认列板 `img_bbox` 宽高确实被原 `run_plate` 写反（识别结果不受影响），golden 中同时保留冻结字段与修正后真实 bbox。
- 兜底路径：16 张非人工标注图 `force_fallback=True` 全部 `ok=True` 且 N 与正常路径一致；10×10 兜底使用列提示板反推近似棋盘框，位置偏移检查通过并带显式 warning（不静默）。
- 原 Python 仓库：`git status` 干净，HEAD 仍为 `f03ffb41d7e0642ca5160c33634a42df05ec9ee5`。

## 4. golden JSON 字段说明

每张图 `baseline/golden/<stem>.json` 包含：

- `file` / `sha256` / `size` / `annotated` / `origin` / `template_count`
- `frozen`（原 Python 冻结结果）：
  - `layout`：`ok`、`board`、`cell`、`col_block`、`row_block`、`checks`、`offset_ok`、`capacity`、`plate_bboxes`、`rejected_count`
  - `plates.col` / `plates.row`：每块提示板 `plate` bbox、`band_count`、`glyphs`（含 `bbox` 修正图像坐标、`frozen_img_bbox`、`bbox_corrected`、`norm_sha256`、`pred`、`d1`、`top3`）、`advances`、`edge_gaps`、`old_clues`、`new_clues`、`groups`、`clues`、`residue`
  - `clue_rows` / `clue_cols`：逐板线索字符串（用于快速比对）
- `dynamic_reference`（动态 N 参考）：
  - `layout`：`ok`、`n`、`board`、`cell`、`col_block`、`row_block`、`n_detection`、`grid`（横竖线坐标）、`trials`（候选仲裁过程）
  - `clue_rows` / `clue_cols`、`same_plate_bboxes_as_frozen`、`clues_match_frozen`

`baseline/manifest.json` 记录原仓库 HEAD、117 模板数量/类别、`index.json` SHA256、参数 `N1_h24_center` / 32 / 24 / `adv_merge_max=16.0`、截图数量与重算差异计数。

## 5. 新增 10×10 截图识别结果（`10MuMu-20261217-002335-083.png`）

由冻结识别处理链 + 动态 N 参考输出：

- 行线索（上→下）：`3` / `7` / `1 3 1` / `1 3 2` / `3 1 3` / `1 5 1` / `1 3 2` / `2 1 3` / `7 1` / `2 6`
- 列线索（左→右）：`4 1` / `4 3` / `1 2 1` / `4 2 2` / `10` / `4 2 2` / `1 2 2` / `4 3` / `5 1` / `3`

> 该图是此前未进入 `samples/` 的 10×10 截图；已纳入独立测试集，但尚无人工逐板真值，后续在阶段 6 补人工核对。

## 6. 已知边界

- `- 副本.png` 带人工红色/黑色标注，只作诊断图，不纳入准确率统计；本次正常路径仍识别为 15×15 且线索与未标注版一致。
- 当前测试集仍不是完全独立盲测：模板 12/13/14/15 等少量类别来自已有截图；阶段 6 需严格区分同源与独立样本，不把 150/150 描述成独立盲测 100%。
- 动态参考实现只用于生成基准和指导 Android 移植；原 Python 冻结仓库未改。后续如需在 Windows Python 端正式支持 10×10 `layout.ok=True`，再单独确认是否给原仓库提交补丁。
# S7 修复：提示牌背景粘连导致识别误读

## 问题与根因

10:53 的 15×15 关卡截图中，提示牌 bbox 被背景装饰粘连变大。`InkMask` 的原始阈值把 bbox 边缘的整行/整列背景算成墨迹；竖直切字 profile 使用“任意 1 像素即有字”，把这些列并成一个 `band_count=1` 的大块，1-NN 强行判成 `1`，C12 还多切出噪点 `12`。倒数第三列 C13 的 8 个 `1` 实际识别正常，不是问题来源。

## 修复

文件：`android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/InkMask.kt`

- 新增 `EDGE_TRIM_RATIO = 0.96` 与 `trimEdgeInk()`：在 `cleanPlate()` 中，先执行原有残渣清理；若清理后四边仍存在墨迹占比 ≥ 0.96 的满墨行/列，则循环裁掉，再对裁后掩膜做一次原有残渣清理。
- 裁边后返回的绝对左上角坐标加上 left/top 偏移，保证 glyph bbox 坐标不偏移。
- 正常牌不受影响：未触发裁边时直接返回原有清理结果（包括 `residue` 计数），已通过 17/17 Golden 逐字段对比。
- 未加入几何拒识兜底，未改求解器、坐标、点击与 Auto.js 脚本。

## 验证结果（2026-12-18）

- **17 张 Golden 真机回归**：`17/17 PASS, fail=0`；证据 `android_results/s7_edge_trim/compare_report.json`、`case_01..17.json`。
- **10:53 失败截图直测新 APK**：`status=success`、`board_size=15`、`solver.status=UNIQUE`、`validation.row_clues_match=true`、`validation.col_clues_match=true`、`coordinates.status=OK`、`cells=225`；15 条行线索与 15 条列线索全部恢复为正确值，唯一解矩阵与修复验证图一致；证据 `android_results/s7_edge_trim/case_1053_fail.json`。
- **旧请求兼容**：不传 `solve` / `coordinates` 时，响应不包含 `solver` / `coordinates` 字段，识别仍为 `status=success`。
- **JVM 单元测试**：42/42 PASS。
- **已安装到 MuMu `emulator-5554`**：设备内 `base.apk` 与 `dist/shuzhi-recognizer-0.7.1-s7-edge-trim-x86_64-debug.apk` SHA256 完全一致（`f0298fe5041477029fef53cdc82a7347dd6dab53ad0d66a02a7b858c52d4dfe4`）。

## 边界

10:53 验证为 APK 文件请求直测（非 Auto.js 实时截屏）；真实关卡内的 Auto.js + 悬浮控制台由用户复测。测试集为同源数据，非独立盲测。
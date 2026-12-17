# 10×10 第37关识别失败修复（toast 遮挡棋盘底部）

日期：2026-12-17
现象：用户运行 `recognize_client.js` 识别 10×10 第37关，返回 `status=warning N=10`，警告 `grid-unconfirmed: fall back to plate-consensus`，导致 Solver/坐标/点击均以 `recognition_not_success` 中止。

## 根因

- 这不是 10×10 布局本身不适配：识别出的 10 行/10 列线索完整，`layout.ok=true`，`board_bbox={x:117,y:536,w:582,h:582}` 与已验证的 10×10 几何一致。
- 脚本在 `captureScreenTo()` 前调用了 `toast("AutoJs6 识别调用开始")`。Auto.js 的 toast 气泡正好覆盖棋盘底部第 10 行与最底部横向网格线（约 y=1100），导致 `LayoutDetector.gridLines()` 只检测到 10 条横向线（应为 11 条）：
  - `grid.xs` 11 条、`grid.ys` 10 条 → `line-count-inconsistent` → `grid.ok=false`。
  - 没有 grid 确认时识别器回退到 `plate-consensus`，把状态标为 `warning`；S4/S5/S6 的安全门按设计拒绝在非 `success` 状态下求解/算坐标/点击，因此日志显示“没解出来”。
- 证据：`android_results/s5_10x10_issue/10x10_issue_screen.png`（可见底部 toast 遮挡棋盘）、`latest_ajs_response.json`（`grid.nx=11, ny=10`）。

## 修复

`autojs6/recognize_client.js` 自测入口在截屏前不再调用任何 `toast`，改为只写 `log()`：

- 删除截屏前 `toast("请切换到游戏...")` 和 `toast("AutoJs6 识别调用开始")`，改用 `log(...)`。
- 保留截屏之后的 `toast`（识别结果/点击开始/完成），这些不会再污染截图。
- 识别算法（`RecognizerEngine` / `LayoutDetector`）、APK、求解器、坐标计算均未改动。

## 验证

1. 用第37关截图去掉 toast 区域后的无遮挡合成图（`android_results/s5_10x10_issue/10x10_level37_toast_removed_sim.png`）调用同一 S5 APK：
   - `status=success`，`warnings=[]`，`board_size=10`
   - `grid.ok=true, nx=11, ny=11`
   - 线索与用户日志一致：行 `6 / 3 3 / 2 4 / 1 5 / 2 5 / 7 / 3 1 / 5 1 1 / 6 1 1 / 9`；列 `1 1 / 4 3 / 3 3 / 2 5 / 1 7 / 10 / 6 1 / 6 3 / 4 1 / 5`
   - `solver.status=UNIQUE`，`validation=true/true`，`coordinates.status=OK, source=detected_grid, cells=100`
   - 证据：`android_results/s5_10x10_issue/response_clean_sim.json`
2. 修复后的脚本已通过 `node --check`、S6 点击逻辑 Node 测试（全部 PASS），并部署到设备两处路径：
   - `/sdcard/autojs6/recognize_client.js`
   - `/sdcard/脚本/recognize_client.js`
   - SHA256：`598d537c2eac767a9a55993e90d99bc3b704db727979aa956c3398d4d26b646f`
3. 用固定 10×10 图运行 Auto.js 回归（测试副本强制 `CLICK_ENABLED=false`，不点击）：`status=success N=10 solver=UNIQUE`，exit 0；证据 `android_results/s5_10x10_issue/autojs_fixed_10x10_after_fix.json`、`reports/S6/logs/autojs_fixed_image_after_10x10_fix.log`。

## 给用户的下一步

不需要重新进关卡（当前第37关棋盘仍是空的，失败那次没有点击）。直接切回游戏画面，重新运行 `recognize_client.js` 即可；这次截屏不带 toast，应出现 `status=success`、`UNIQUE`、坐标 OK，随后按顶部配置点击。若仍出现 warning，请把新的日志和 `auto_test.png` 发回。
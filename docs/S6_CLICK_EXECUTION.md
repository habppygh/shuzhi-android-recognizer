# S6 点击脚本配置与验证报告

日期：2026-12-17
范围：Auto.js 6 客户端 `autojs6/recognize_client.js` 增加“识别 → 求解 → 坐标 → 逐格点击”能力；APK 不增加点击逻辑。

**状态说明：脚本实现与纯逻辑模拟测试已完成；未在 MuMu 游戏关卡内执行真实自动点击。** 原因是进入关卡消耗体力，且用户要求点击前先确认答案/坐标；真实点击留给用户在内关卡实测。

## 1. 顶部可改配置（`autojs6/recognize_client.js` 第 20–40 行附近）

```javascript
let CLICK_ENABLED = true;       // 是否自动点击：false=只识别/求解/坐标
let CLICK_JITTER_PX = 3;        // 点击坐标随机偏移上限（像素）
let CLICK_INTERVAL_MS = 300;    // 每次点击之间的延迟（毫秒）
let CLICK_START_DELAY_MS = 1500;// 结果完成后到第一次点击前的等待（毫秒）
let CLICK_PRESS_MS = 30;        // 每次按下时长（毫秒）
```

`OVERLAY_ENABLED` 默认 `false`；只验证坐标时设 `CLICK_ENABLED=false; OVERLAY_ENABLED=true;`。

## 2. 随机偏移规则（x/y 独立）

- 设某格中心坐标为 `(cx, cy)`，先取整：`x0=Math.round(cx)`、`y0=Math.round(cy)`。
- `dx = Math.floor(Math.random() * (2*J + 1)) - J`，`dy` 用**另一次独立** `Math.random()` 同样计算，`J = CLICK_JITTER_PX`。
- 实际点击 `(x0 + dx, y0 + dy)`；默认 `J=3` 时，例如中心 `(100,100)` → x 在 `[97,103]`、y 在 `[97,103]` 独立随机（共 `7×7=49` 种组合，均匀整数）。
- 代码位置：`jitteredPoint(cell, maxJitter)`；`J=0` 时严格点击取整中心。

## 3. 执行流程与安全边界

1. 截屏（`CAPTURE_FROM_SCREEN=true`）→ 调用 APK（`solve=true`, `coordinates=true`, `overlay=false`）。
2. 点击前硬校验（几乎全部由 `buildClickTargets()` 实现；任一失败抛错、0 次点击）：
   - 顶层 `status === "success"`；
   - `solver.status === "UNIQUE"`，`solver.validation.checked/row_clues_match/col_clues_match` 全为 true；
   - `coordinates.status === "OK"`；行列数一致；`cells` 数量 = `rows*cols`；
   - `solution` 每行字符长度、字符 `0/1` 合法；`solver.filled_cells` 与 `solution` 完全一致；
   - `coordinates.cells[].filled` 与 `solution` 完全一致（无缺格、无多格、无重复行列）；
   - 每个目标取整后坐标在屏幕 `[0, device.width) × [0, device.height)` 内。
3. `auto.waitFor()` 等 Auto.js 无障碍服务就绪；`toast` + 等待 `CLICK_START_DELAY_MS`。
4. 按行优先顺序对 `filled=true` 的格子执行 `press(x, y, CLICK_PRESS_MS)`；两两之间 `sleep(CLICK_INTERVAL_MS)`；不点击留空格。
5. `press` 返回 `false` 或抛异常：记录已点数量并**立即中止**，不自动重试、不盲目补点。
6. 每次点击日志格式：`点击 序号/总数 (行r,列c) -> (x,y) 偏移(dx,dy) OK`。
7. 汇总写入 `/sdcard/Download/shuzhi/out/autojs_test_result.json` 的 `click` 字段（`enabled/executed/total/clicked/failed/jitter_px/interval_ms/press_ms/aborted`）；点击逻辑不再修改识别/求解/坐标字段。
8. 不包含账号切换、进关卡、重开游戏、自动恢复体力等任何操作；脚本假设当前已在关卡内且棋盘为空（新手主题为点击填黑；已有黑格会被再次点击抵消，因此不要在已填一半的棋盘上运行）。

## 4. 已执行测试（Node 模拟 Auto.js 环境，不触碰设备）

脚本：`scripts/test_s6_click_logic.js`（读取真实 APK 响应，mock `press/sleep/device/auto`）。
日志：`reports/S6/logs/s6_click_logic_node.log`。结果：

```
PASS defaults: jitter=3px interval=300ms press=30ms startDelay=1500ms
PASS targets: 15x15=115, 10x10=62
PASS jitter: range dx[-3,3] dy[-3,3] over 20000 samples
PASS jitter0 exact
PASS clickSolution dry-run 15x15: clicked=115, sleeps=115 (start 1500 + 114*300)
PASS clickSolution dry-run 10x10: clicked=62, sleeps=62
PASS guards: 14 invalid inputs rejected with zero clicks
PASS abort on press=false: clicked=1 aborted=第 1 次点击返回 false，已中止
PASS abort on press exception: failed=1
ALL S6 CLICK LOGIC TESTS PASSED
```

覆盖：15×15（115 点击、114 个 300ms 间隔、首个睡眠 1500ms、30ms 按住）、10×10（62 点击）、20000 次随机偏移均落在 ±3 且两端取到、`jitter=0` 精确中心、行优先无重复、全部在屏幕内；14 种非法输入（识别失败、MULTIPLE/UNSOLVABLE/ERROR、validation 失败、缺少 solver/coordinates、坐标与答案不一致、越界等）均 0 点击拒绝；`press=false` 与异常均立即中止。

另：脚本通过 `node --check` 语法检查；新版脚本已部署到 MuMu 两处路径（见 `dist/SHA256SUMS.txt` 与报告），**未在设备上以 `CLICK_ENABLED=true` 运行**。

## 5. 用户实测步骤

1. 手动进入关卡（消耗体力；脚本不会替你进关卡，也不切号）。
2. 打开 Auto.js 6，运行 `recognize_client.js`（设备路径 `/sdcard/autojs6/recognize_client.js` 或 `/sdcard/脚本/recognize_client.js`）。
3. 运行后按顶部 `START_DELAY_MS`（默认 3000ms）切回游戏画面并保持不动；脚本截屏后在日志输出逐行行列线索、答案矩阵、坐标，再等待 1500ms 开始按答案点击；每次间隔默认 300ms。
4. 若只想核对坐标：先改 `CLICK_ENABLED = false; OVERLAY_ENABLED = true;`，运行后可看到悬浮红蓝点与分隔线，点击/返回关闭。
5. 因为实际游戏可能对点击时长/间隔更敏感：优先调 `CLICK_INTERVAL_MS`（可以改大，如 400/500）；若出现点击不生效，再调 `CLICK_PRESS_MS`（如 50/80）或检查 Auto.js 无障碍服务。

## 6. 未完成项（必须如实标注）

- **未在 MuMu 游戏关卡内做真实 `press` 点击测试**；真实游戏点击是否每格生效、点击速度是否触发游戏限制，需要用户在内关卡实测后反馈。
- 因此 S6 目前状态为“代码与离线验证完成，真机点击待用户验证”，不能宣称 S6 通过。
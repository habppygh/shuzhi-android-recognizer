# S7 Auto.js 悬浮控制台（参数 UI + 游戏画面内启动脚本）

日期：2026-12-17
目标：让用户不用改脚本代码、也不用切回 Auto.js 界面，就能在游戏关卡画面上调整 S6 点击参数并启动“识别 → 求解 → 坐标 → 点击”。

## 1. 文件与设备路径

| 仓库文件 | 设备路径 | 说明 |
|---|---|---|
| `autojs6/control_panel.js` | `/sdcard/autojs6/control_panel.js`、`/sdcard/脚本/数织控制台.js` | 悬浮控制台（在 Auto.js 中运行一次即可） |
| `autojs6/recognize_client.js` | `/sdcard/autojs6/recognize_client.js`、`/sdcard/脚本/recognize_client.js` | 增加读取控制台配置、面板启动标记、结束后自动重新打开控制台 |
| `/sdcard/Download/shuzhi/config/click_config.json` | 设备运行时生成 | 控制台保存的参数（JSON） |
| `/sdcard/Download/shuzhi/config/from_panel.flag` | 临时标记 | 控制台启动识别脚本前写入；识别脚本读取后删除，用于跳过 3 秒切屏等待并决定结束后重开面板 |
| `/sdcard/Download/shuzhi/out/last_effective_config.json` | 每次运行生成 | 记录本次实际生效的参数，便于排查 |

## 2. 悬浮窗界面

默认参数（即用户当前常用参数）：

- 执行点击：**开**（`click_enabled=true`）
- 偏移(px)：**3**（`click_jitter_px`，x/y 独立随机 ±3）
- 间隔(ms)：**100**（`click_interval_ms`）
- 前等待(ms)：**100**（`click_start_delay_ms`，点击前等待）
- 按住(ms)：**30**（`click_press_ms`）

操作：

- 每行用 `-5/-1/+1/+5`、`-50/-10/+10/+50`、`-100/-10/+10/+100`、`-10/-5/+5/+10` 按钮步进调参；不用软键盘（Auto.js 悬浮窗不可聚焦，弹键盘不可靠）。
- 点“开始识别 / 执行点击”：读取当前界面参数 → 保存 JSON → 写标记 → **彻底关闭面板并等 450ms** → 启动 `/sdcard/autojs6/recognize_client.js`。
- 识别脚本启动时：加载 JSON 覆盖默认参数；看到标记则跳过 `START_DELAY_MS=3000` 的切屏等待（因为用户已在关卡内）；面板模式下不再弹截屏前后的 toast（避免上一次 toast 残留挡住下一次截图）；识别/求解/坐标/点击结束后自动调用 `engines.execScriptFile("/sdcard/autojs6/control_panel.js")` 重新打开面板，并显示“上次: success N=… 已点 x/y”或错误摘要。
- 拖标题栏“≡ 数织控制台”可移动；点“收起”缩成“数织 ▸”小条；点小条重新展开；点“×”关闭控制台脚本。
- 启动识别后如 `engines.execScriptFile` 抛错，会删标记、toast 提示并重新打开面板。

## 3. 为什么先关闭面板再截屏

上一轮 10×10 第37关的 `grid-unconfirmed` 已证明任何悬浮/提示覆盖棋盘底部都会破坏横线检测。因此控制台不能在截屏时留在屏幕上：

- 点“开始”后先 `closeWindows()`（`rawWindow.close()` + `floaty.closeAll()`），再 `setTimeout(..., 450)` 后启动识别脚本；点击回调位于 UI 线程，不能直接 `sleep`（曾报 `global.sleep` 的 `IllegalArgumentException`，已改为异步定时器并实测通过）。
- 识别脚本也改为不弹出 previous/末尾 toast（`launchedFromPanel` 为 true 时），防止旧 toast 残留。

## 4. 已执行验证（不触碰游戏关卡、不自动点击）

设备：MuMu `emulator-5554`，Android 12，720×1280，Auto.js 6.8.1。

1. **脚本语法**：`node --check autojs6/recognize_client.js`、`node --check autojs6/control_panel.js` 均通过。
2. **配置加载逻辑 Node 单测**：`scripts/test_panel_config.js` 全部通过（6 组：默认值、悬浮窗配置覆盖+标记消费、越界截断/类型错误、坏 JSON 回退、部分字段覆盖、`LOAD_CONFIG_FILE=false` 时完全不读配置/不消费标记）。日志：`reports/S7_PANEL/logs/panel_config_node.log`。
3. **S6 点击逻辑回归**：`scripts/test_s6_click_logic.js` 全部通过（15×15/10×10、±3 随机、14 种非法输入 0 点击、press 失败/异常中止）。日志：`reports/S6/logs/s6_click_logic_node.log`。
4. **固定 15×15 图 Auto.js 回归**：`scripts/run_autojs6_ipc.ps1` 通过（测试副本强制 `LOAD_CONFIG_FILE=false`、`CLICK_ENABLED=false`）：`status=success N=15 solver=UNIQUE`，坐标未请求（测试副本关闭），exit 0。输出：`reports/S7_PANEL/fixed15_result_after_script_change.json`。
5. **MuMu 真机悬浮窗 UI 实测（Auto.js 界面，不涉及游戏）**：
   - 渲染默认参数：见 `reports/S7_PANEL/panel_ui_defaults.png`（执行点击勾选、3 / 100 / 100 / 30）。
   - 步进按钮：实际点击后数值从 3→9、100→160、100→200、30→35：`reports/S7_PANEL/panel_steppers_changed.png`。
   - 收起 → 小条“数织 ▸” → 点击小条重新展开：`reports/S7_PANEL/panel_collapsed.png`（展开后正常）。
   - 拖动标题栏移动悬浮窗（最终版实测成功：eports/S7_PANEL/panel_dragged.png）。
6. **点击“开始”全流程实测（配置故意关闭点击）**：
   - 设置参数 `click_enabled=false, jitter=9, interval=160, start_delay=200, press=35` 后点“开始”。
   - 生成的配置：`reports/S7_PANEL/panel_saved_config_test.json`。
   - 识别脚本实际生效配置：`reports/S7_PANEL/last_effective_config_test.json`：`config_loaded=true, launched_from_panel=true, start_delay_ms=0` 且五个点击参数与控制台一致。
   - 面板关闭后截取的 `/sdcard/Download/shuzhi/input/auto_test.png` 中没有面板：`reports/S7_PANEL/capture_without_panel.png`。
   - 识别在 Auto.js 屏幕上自然返回 `status=error`（`board-not-plausible`，预期），`click` 未执行；随后控制台自动重新打开并显示“上次: error board-not-plausible”：`reports/S7_PANEL/panel_auto_reopened_after_run.png`。

## 5. 未验证项（如实标注）

- **未在真实游戏关卡内点击“开始”执行识别+点击**：遵循用户约束（不切号、不操作游戏、不进关卡、不代点）。已通过不点击配置验证了“隐藏→启动→配置生效→截屏无面板→自动重开”链路；真机游戏内识别与点击待用户在关卡界面实测。
- 首次启动面板后、切到游戏时悬浮窗在游戏上层显示依赖 Auto.js 的 `SYSTEM_ALERT_WINDOW` 权限（此前 S5 悬浮 Service 已验证 MuMu 已给 Auto.js/识别应用该权限）；如未显示，请在系统设置中给 Auto.js 打开“显示在其他应用上层”。
- `requestScreenCapture` 在游戏前台、Auto.js 后台首次调用时可能弹系统录屏授权（与原来直接运行 `recognize_client.js` 相同）；授权后即可。

## 6. 用户使用步骤

1. 在 Auto.js 6 里运行一次脚本 **`数织控制台`**（`/sdcard/脚本/数织控制台.js` 或 `/sdcard/autojs6/control_panel.js`）。MuMu 屏幕上会出现“数织控制台”悬浮窗；本次已把最终版控制台在 MuMu 上启动并保持打开（默认参数：点击开、±3、100、100、30），直接切到游戏即可看到它。
2. 切到游戏关卡画面后，需要改参数就点对应行的 `-`/`+`；不需要改就保持默认。
3. 点绿色 **“开始识别 / 执行点击”**：面板自动隐藏 → 脚本在关卡画面截屏 → 识别/求解/坐标/点击（按 `CLICK_ENABLED`）→ 结束后面板自动回来显示“上次: …”结果。
4. 若只想先核对答案/坐标不点击：先把“执行点击”的勾去掉（`click_enabled=false`）再点开始。
5. 拖动标题栏可移动悬浮窗；点“收起”变“数织 ▸”小条；点“×”退出控制台。
6. 如果面板或识别异常，把 Auto.js 日志和 `/sdcard/Download/shuzhi/out/last_effective_config.json`、`autojs_test_result.json` 发回。
# 阶段 4：Auto.js 6 文件 IPC 接口与实测

## 1. 本阶段结论

- 采用第一版最简单可靠的文件 IPC：
  **Auto.js 6 写请求 JSON → 启动识别 APK → APK 读取截图并识别 → 原子写结果 JSON → Auto.js 6 轮询读取并校验 `request_id`**。
- Android 识别 Activity 保持独立：`com.habppygh.shuzhi.recognizer/.MainActivity`，不耦合任何游戏点击或流程逻辑。
- 新增 `request_path` 请求文件入口（同时保留原 Intent extras 兼容入口）；阶段 4 算法版本为 `android-0.4.0`，阶段 5 加入模板缓存与计时字段后当前版本为 `android-0.5.0`（算法阈值不变）。
- 已在 MuMu（Android 12 / x86_64）Auto.js 6.8.1 中完成真机端到端验证：
  - 10×10 截图：`status=success`，`N=10`，行列线索与阶段 1 golden 动态参考逐条一致；
  - 15×15 截图：`status=success`，`N=15`，行列线索与阶段 1 golden 动态参考逐条一致；
  - 用 `android-0.4.0` APK 重跑 17 张阶段 3 回归：**17/17 PASS, fail=0**。
- Auto.js 6 调用封装在 `autojs6/recognize_client.js`；真机证据在 `android_results/autojs6_ipc_10x10.json`、`android_results/autojs6_ipc_15x15.json`、`android_results/autojs6_request_sample.json`。

## 2. 组件与设备路径

| 项目 | 值 |
|---|---|
| 识别 APK 包名 | `com.habppygh.shuzhi.recognizer` |
| 识别 Activity | `com.habppygh.shuzhi.recognizer/.MainActivity`（显式组件启动时 action 可省略；保留 `ACTION_RECOGNIZE`） |
| Action | `com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE` |
| Auto.js 6 包名 | `org.autojs.autojs6`（实测版本 6.8.1） |
| Auto.js 脚本启动 Activity | `org.autojs.autojs6/org.autojs.autojs.external.open.RunIntentActivity` |
| 设备共享根目录 | `/sdcard/Download/shuzhi/` |
| 输入截图目录 | `/sdcard/Download/shuzhi/input/` |
| 请求文件目录 | `/sdcard/Download/shuzhi/requests/` |
| 结果文件目录 | `/sdcard/Download/shuzhi/out/`（旧批量脚本使用 `/sdcard/Download/shuzhi/results/` 也兼容） |
| Windows 镜像目录 | `D:\我的文档\MuMu共享文件夹\Download\shuzhi\` |
| 算法版本 | `android-0.5.0`（阶段 4 为 `android-0.4.0`） |
| 模板版本 | `digits-117-f03ffb4`（117 份 32×32 模板） |

## 3. 通信时序

1. Auto.js 6 删除可能残留的同名结果文件；
2. Auto.js 6 写入请求文件 `requests/<request_id>.json`（UTF-8）；
3. Auto.js 6 启动识别 Activity（文件 IPC 模式只需要 `request_path` 一个 extra）；
4. APK 读取请求文件，校验/读取截图，执行布局定位 + 字符切分 + 模板 1-NN + 分组；
5. APK 把结果写入 `<output_path>.tmp`，`sync()` 后重命名/复制到 `output_path`，避免读取到半截 JSON；
6. Auto.js 6 每 100ms 检查结果文件存在且非空，读取后校验 `request_id` 一致；
7. 超过 `timeoutMs`（默认 15000ms）仍未读到合法结果时，Auto.js 脚本抛出超时错误。

## 4. 请求格式

### 4.1 文件请求（Auto.js 6 第一版主用方式）

请求文件示例（`android_results/autojs6_request_sample.json`）：

```json
{
  "request_id": "ajs-1797488348809",
  "image_path": "/sdcard/Download/shuzhi/input/auto_test.png",
  "output_path": "/sdcard/Download/shuzhi/out/ajs-1797488348809.json",
  "debug_mode": true
}
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `request_id` | string | 是 | 本次请求唯一 ID；建议 `req-` 或 `ajs-` + 毫秒时间戳；响应会原样回传 |
| `image_path` | string | 是 | 设备内截图绝对路径（PNG/JPG，OpenCV 可解码） |
| `output_path` | string | 是 | 结果 JSON 的设备绝对路径；父目录不存在时 APK 会尝试创建 |
| `debug_mode` | bool | 否 | 默认 `false`；为 `true` 时保留完整中间字段 |
| `solve` | bool | 否 | 默认 `false`；为 `true` 且识别成功时，在响应中追加 `solver` 求解结果字段（S4 新增，向后兼容） |

启动方式（Auto.js 6）：

```javascript
app.startActivity({
  packageName: "com.habppygh.shuzhi.recognizer",
  className: "com.habppygh.shuzhi.recognizer.MainActivity",
  extras: {
    request_path: "/sdcard/Download/shuzhi/requests/ajs-xxx.json"
  }
});
```

等价 ADB 调试命令：

```powershell
$adb -s emulator-5554 shell "am start -W -a com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE -n com.habppygh.shuzhi.recognizer/.MainActivity --es request_path /sdcard/Download/shuzhi/requests/req-1.json"
```

### 4.2 Intent extras 直接请求（向后兼容）

不传 `request_path` 时，可直接传 `--es request_id ... --es image_path ... --es output_path ... --ez debug_mode true`。
优先级：**显式 Intent extras > 请求文件字段 > 默认值**。
请求文件不存在或 JSON 解析失败时，响应 `status=error` 且 `error` 以 `IllegalStateException: request file not found` 或 `IllegalStateException: invalid request json` 开头；此时输出路径回退到 Intent 的 `output_path` 或默认 `/sdcard/Download/shuzhi/results/smoke.json`。

## 5. 响应格式

结果 JSON 顶层字段（`debug_mode=true` 时还包含 `layout` 完整明细）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `request_id` | string | 与请求一致 |
| `debug_mode` | bool | 请求中的调试开关 |
| `algorithm_version` | string | `android-0.5.0` |
| `template_version` | string | `digits-117-f03ffb4` |
| `template_cache_hit` | bool | 是否命中进程内模板缓存（阶段 5 新增） |
| `template_load_ms` | int | 本次获取模板耗时；命中缓存约 0ms（阶段 5 新增） |
| `template_decode_ms` | int | 实际解码模板耗时；命中缓存为 0（阶段 5 新增） |
| `template_load_count` | int | 本进程模板加载次数，命中缓存时保持 1（阶段 5 新增） |
| `request_path` | string | 仅文件请求模式出现，回显请求文件路径 |
| `opencv_loaded` / `opencv_version` | bool / string | OpenCV 加载状态与版本（实测 `5.1.0`） |
| `template_info` | object | `expected/loaded/bad/classes`，`loaded=117`、`bad=0` 表示模板完整 |
| `image_path` / `image_ok` / `image_size` / `image_channels` | - | 输入图像信息 |
| `status` | string | `success` / `warning` / `error`，见第 6 节 |
| `error` | string/null | 硬错误信息；成功时为 `null` 或省略 |
| `warnings` | string[] | 非致命警告 |
| `layout_ok` | bool | 布局是否通过 |
| `board_size` | int/null | 动态检测的棋盘 N（实测 10 或 15）；失败为 `null` |
| `board_bbox` | object/null | 棋盘外框 `{x,y,w,h,x1,y1}`，原图像素坐标 |
| `cell_size` | object/null | 单元格宽高 `{w,h}`（浮点像素） |
| `n_detection` | object | `method/n/n_grid/n_plates/grid_lines/col_plates/row_plates/warnings` |
| `grid` | object | 网格线 `{ok,xs,ys,nx,ny,n,error}` |
| `row_plates` / `col_plates` | array | 每块提示板识别明细（含 `glyphs/advances/groups/clues/residue` 等） |
| `row_clues` | int[][] | 行线索，从上到下；每条为数字数组，如 `[[6],[1,2,1],...]`；`10~15` 保持为单个整数 |
| `col_clues` | int[][] | 列线索，从左到右；格式同上 |
| `row_clues_text` | string[] | 行线索文本，如 `["6","1 2 1",...]` |
| `col_clues_text` | string[] | 列线索文本 |
| `output_path` | string | 实际写入的路径（主路径写失败时为 fallback 路径） |
| `atomic_rename_ok` | bool | 是否通过临时文件重命名成功写入 |
| `elapsed_ms` | int | APK 侧耗时（从 `onCreate` 开始到写结果前） |
| `is_external_storage_manager` | bool | Android 11+ 是否具备“所有文件访问”权限 |
| `layout` | object | 仅 `debug_mode=true` 时输出：布局诊断、trials、坐标检查等 |

## 6. 状态、错误与异常语义

- `status=success`：无错误、无警告，可放心使用 `row_clues` / `col_clues`。
- `status=warning`：识别完成但存在非致命情况（如放宽定位 `derived-board-position-offset-approx`），调用方应检查 `warnings` 和线索是否合理。
- `status=error`：硬错误；`board_size` 可能为 `null`，不要强行当作有效棋局使用。

已实测异常：

| 场景 | 表现 |
|---|---|
| 非棋盘图片 | `status=error`，`error=board-not-plausible`，`warnings=["no-valid-board"]` |
| 图片路径不存在 | `status=error`，`error=IllegalStateException: input image not found: ...` |
| 请求文件不存在/坏 JSON | `status=error`，`error=IllegalStateException: request file not found: ...` / `invalid request json: ...` |
| Auto.js 读取超时 | Auto.js 客户端抛错：`recognize timeout after <ms>ms, request_id=...` |
| 主输出路径不可写 | APK 尝试回退到 `getExternalFilesDir(null)/result.json`，响应 `output_path` 指向实际路径 |

结构化原则：宁可返回 `error` 或 `warning`，不静默猜测；10~15 为两位数整块类别，不会拆成两个数字。

## 7. Auto.js 6 客户端（`autojs6/recognize_client.js`）

脚本约定遵循设备文档：统一使用 `let`，不使用 `const`；可独立运行，也可作为模块复制到游戏脚本中。

主要函数：

- `recognizeImage(imagePath, options)`：写请求文件 → 启动识别 APK → 轮询结果 → 校验 `request_id` → 返回结果对象。
  - `options.requestId`：默认 `req-<时间戳>`；
  - `options.outputPath`：默认 `/sdcard/Download/shuzhi/out/<requestId>.json`；
  - `options.timeoutMs`：默认 `15000`；
  - `options.debugMode`：默认 `true`；
  - `options.solve`：默认 `false`；为 `true` 时请求 APK 在识别成功后调用 Kotlin Solver，并在响应中返回 `solver` 字段（S4 新增）。
- `extractClues(result)`：返回 `{rows, cols}`；优先使用结构化 `row_clues` / `col_clues`，缺失时从 `*_clues_text` 解析。
- `captureScreenTo(path)`：`requestScreenCapture(false)` + `captureScreen()` + `images.save(...)` 保存 PNG；首次调用可能要求系统录屏授权。当前部署版本已设 `CAPTURE_FROM_SCREEN = true`，自测入口会先截屏覆盖 `TEST_IMAGE` 再调用 APK；需要固定图片测试时可改回 `false`（`scripts/run_autojs6_ipc.ps1` 会自动生成开关为 `false` 的测试副本）。
- 自测入口开头有 `START_DELAY_MS = 3000` 延迟：在 Auto.js 6 点“运行”后有 3 秒切换到游戏画面，再开始截屏；设为 `0` 可关闭延迟。

在游戏脚本中的推荐用法：

```javascript
let res = recognizeImage("/sdcard/Download/shuzhi/input/shot.png", { timeoutMs: 15000 });
if (res.status === "success") {
  let clues = extractClues(res);
  let n = res.board_size;
  let rows = clues.rows; // 从上到下 N 条
  let cols = clues.cols; // 从左到右 N 条
  // 交给后续求解/点击模块
} else {
  toast("识别失败: " + res.error + " warnings=" + JSON.stringify(res.warnings));
}
```

直接运行自测入口：识别 `/sdcard/Download/shuzhi/input/auto_test.png`，汇总写入 `/sdcard/Download/shuzhi/out/autojs_test_result.json`。

Auto.js 客户端运行前权限：

```powershell
adb -s emulator-5554 shell "pm grant com.habppygh.shuzhi.recognizer android.permission.READ_EXTERNAL_STORAGE"
adb -s emulator-5554 shell "cmd appops set com.habppygh.shuzhi.recognizer MANAGE_EXTERNAL_STORAGE allow"
```

通过 ADB 启动 Auto.js 脚本（实测 MCP 端点 401 时的验证通道）：

```powershell
adb -s emulator-5554 push autojs6\recognize_client.js /sdcard/autojs6/recognize_client.js
adb -s emulator-5554 shell "am start -W -a android.intent.action.VIEW -d file:///sdcard/autojs6/recognize_client.js -t application/x-javascript -n org.autojs.autojs6/org.autojs.autojs.external.open.RunIntentActivity"
```

脚本化复验：`scripts\run_autojs6_ipc.ps1`（可传入截图与输出证据路径）。

## 8. 真机实测记录（2026-12-17）

测试环境：MuMu `emulator-5554`，Android 12 / API 32，x86_64，720×1280；Auto.js 6.8.1；阶段 4 首次实测用 APK `android-0.4.0`，阶段 5 加入模板缓存后用 `android-0.5.0` 复跑验证、线索仍与 golden 完全一致。

| 用例 | 结果 | board_size | 线索与 golden | APK elapsed_ms（0.5.0 复跑） | Auto.js 客户端总耗时（0.5.0 复跑） |
|---|---|---|---|---|---|
| 10×10：`10MuMu-20261216-094514-750.png` | `status=success`，warnings=[] | 10 | 完全一致 | 443 | 767 |
| 15×15：`MuMu-20261216-083354-224.png` | `status=success`，warnings=[] | 15 | 完全一致 | 590 | 759 |

说明：
- Auto.js 端到端证据只保留客户端汇总 JSON（`autojs6_ipc_*.json`）；APK 完整响应仍在设备 `/sdcard/Download/shuzhi/out/ajs-*.json`，请求样例已存 `android_results/autojs6_request_sample.json`；
- 回归：用 `android-0.5.0` 重新执行 `scripts\run_android_batch.ps1 -Compare`，4 张 10×10 + 13 张 15×15 共 **17/17 PASS, fail=0**，完整结果已更新到 `android_results/compare_report.json`；阶段 5 性能数据见 `docs/06_performance_robustness.md`。
- 上述耗时为单次观测，含 Activity 冷/热差异，不作为性能基准；阶段 5 再做模板缓存、冷/热启动和内存测量。

## 9. 已知限制与下一步

- 第一版是“一次请求一个请求文件 + 一次结果文件”，没有常驻服务、队列或二维码；同一 `output_path` 不应并发写入（客户端用唯一 `request_id` 规避）。
- 请求文件目前不会自动清理；后续可在 Auto.js 侧或 APK 侧按保留天数清理。
- 下一步：阶段 5 性能与鲁棒性（模板一次性缓存、耗时/内存基准、异常截图）；阶段 6 全量回归与最终交付包（APK + Auto.js 示例 + 安装/模板更新说明 + 报告 + zip）。S4 可选求解扩展见第 10 节。

## 10. S4 可选求解扩展（`solve` / `solver`）

S4 在保持旧接口完全兼容的前提下，增加可选的本地 Kotlin 求解流程：

- 请求新增 `solve` 布尔字段（默认 `false`）；Intent extras 也支持 `--ez solve true`。
- 仅当 `solve=true` 且图像识别顶层 `status == "success"` 时，APK 使用 `board_size` 作为 `rows=cols`，将结构化 `row_clues` / `col_clues` 交给 `NonogramSolveFacade.solve(...)`，并在响应顶层追加 `solver` 对象。
- 原有 `status`、`board_size`、`board_bbox`、`row_clues`、`col_clues` 等字段名称、类型和语义不变；不传 `solve` 或 `solve=false` 时响应不包含 `solver` 字段。
- `solver.status` 为 `UNIQUE` / `MULTIPLE` / `UNSOLVABLE` / `ERROR`；错误时包含 `error.error_code`、`error.error_message`、`error.error_path`，正常求解时省略 `error`。
- 关键字段：

| `solver` 子字段 | 类型 | 说明 |
|---|---|---|
| `status` | string | `UNIQUE` / `MULTIPLE` / `UNSOLVABLE` / `ERROR` |
| `rows` / `cols` | int | 求解矩阵尺寸；当前由 `board_size` 映射 |
| `solution` | string[] / null | `rows` 行，每行 `cols` 个字符，`'1'` 填黑、`'0'` 留白；错误时为 `null` |
| `filled_cells` | `{row,col}[]` | 0 基坐标的填黑格列表，供后续坐标转换使用（S4 不转换坐标、不点击） |
| `sample_solutions` | string[][] | 多解样本（`MULTIPLE` 时） |
| `validation` | object | `checked` / `row_clues_match` / `col_clues_match` / `errors` |
| `stats` | object | `elapsed_ms` / `nodes` / `propagation_rounds` / `solutions_found` / `max_depth` / `limit_reached` |
| `error` | object / 省略 | `error_code` / `error_message` / `error_path`；仅错误时存在 |

- 识别失败（`status=warning/error`）时即使 `solve=true` 也不调用 Solver：顶层识别字段保持原值，`solver.status=ERROR`，`error.error_code=recognition_not_success`，`error.error_path=status`。
- 真机实测、完整请求/响应证据和耗时见 `docs/S4_SOLVER_INTEGRATION.md` 与 `android_results/s4/`。S4 未实现坐标转换或点击。
## 11. S5 坐标与悬浮验证扩展（`coordinates` / `overlay`）

- 请求可选 `coordinates=true`（需 `solve=true`；仅识别 `success`、`solver.status=UNIQUE` 且 validation 通过时计算）和 `overlay=true`（悬浮验证层；仅坐标 OK 时显示）。
- 响应新增独立顶层 `coordinates`：`status/rows/cols/coordinate_space/origin/source/board/grid_lines/separator_lines/cells/warnings`；`cells` 为全部格子中心坐标（0 基行列、图像像素、左上原点）；`separator_lines` 为每 5 格边界及末边界。
- 缺省 `coordinates=false` 时响应不包含 `coordinates`，旧请求行为不变；`coordinates` 错误只写入自身 `status=ERROR` + `error{error_code,error_message,error_path}`，不覆盖识别 `status/error` 或 `solver`。
- 悬浮层采用 `TYPE_APPLICATION_OVERLAY` Service（`SYSTEM_ALERT_WINDOW` 权限），透明显示：青色网格线、黄色 5 格分隔线、红色填黑中心点、蓝色留空中心点；点击/返回只关闭悬浮层，不向游戏发送点击。
- 真机实测与截图证据见 `docs/S5_COORDINATE_OVERLAY.md`、`android_results/s5/`、`reports/S5/`。

## 12. S6 Auto.js 点击配置与执行（`autojs6/recognize_client.js`）

脚本顶部可改配置：

```javascript
let CLICK_ENABLED = true;        // false=只识别/求解/坐标
let CLICK_JITTER_PX = 3;         // 点击坐标随机 ±3px（x/y 独立随机）
let CLICK_INTERVAL_MS = 300;     // 每次点击间隔（ms）
let CLICK_START_DELAY_MS = 1500; // 点击前等待（ms）
let CLICK_PRESS_MS = 30;         // 每次按下时长（ms）
```

- 点击坐标：`Math.round(cell.x)+dx`、`Math.round(cell.y)+dy`，`dx/dy` 各自独立取 `[-CLICK_JITTER_PX, +CLICK_JITTER_PX]` 的均匀随机整数。
- 仅对 `filled=true` 的格子按行优先执行 `press`；点击前强制校验识别 `success`、`solver=UNIQUE`、validation 三项 true、`coordinates=OK`、`cells` 与 `solution`/`filled_cells` 完全一致及屏幕边界；失败立即中止不重试。
- `CLICK_ENABLED=true` 时脚本不请求悬浮层，避免拦截点击；只验证坐标时临时设 `CLICK_ENABLED=false; OVERLAY_ENABLED=true;`。
- 本地 Node 模拟测试见 `reports/S6/logs/s6_click_logic_node.log`；**未在 MuMu 游戏关卡执行真实点击**，详见 `docs/S6_CLICK_EXECUTION.md`。
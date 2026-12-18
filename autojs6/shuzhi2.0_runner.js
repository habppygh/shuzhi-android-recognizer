/**
 * 数织 2.0 执行脚本（Auto.js 6）
 *
 * 独立副本：不修改 1.0 的 recognize_client.js / control_panel.js。
 * 由 shuzhi2.0.js 启动；点击阶段通过 shuzhi2_control.json 实时接收“暂停/继续、停止、间隔±200”。
 * 每次点击间隔 = 基准间隔（默认 600ms，可由快/慢按钮调整）+ 随机 [-100, +100]ms。
 * 运行进度写到 shuzhi2_status.json，结果写到 /sdcard/Download/shuzhi/out/shuzhi2_result.json。
 */

let PKG = "com.habppygh.shuzhi.recognizer";
let ACTION = PKG + ".ACTION_RECOGNIZE";
let BASE = "/sdcard/Download/shuzhi";
let REQ_DIR = BASE + "/requests";
let OUT_DIR = BASE + "/out";
let TEST_IMAGE = BASE + "/input/auto_test.png";
let TEST_OUTPUT = OUT_DIR + "/shuzhi2_result.json";
// 设为 true 时，自测入口先用 Auto.js 截屏覆盖 TEST_IMAGE 再识别（游戏内一键识别可开启）。
let CAPTURE_FROM_SCREEN = true;
// S4：自测入口请求识别 APK 同时调用本地 Kotlin Solver；设为 false 时仅识别（旧行为）。
let SOLVE_ENABLED = true;
// S5：自测入口请求 APK 计算格子中心坐标；OVERLAY_ENABLED 同时在游戏画面上显示中心点/分隔线验证层。
let COORDINATES_ENABLED = true;
// 注意：OVERLAY_ENABLED=true 时悬浮层会拦截点击；只验证坐标时请把 CLICK_ENABLED 设为 false。
let OVERLAY_ENABLED = false;

// ==================== S6 点击执行配置（需要调整时只改这里） ====================
// 是否按 UNIQUE 答案逐格点击：true=识别→求解→坐标→点击；false=只识别/求解/坐标（不点击）。
let CLICK_ENABLED = true;
// 点击坐标随机偏移上限（像素）：x、y 各自独立在 [-CLICK_JITTER_PX, +CLICK_JITTER_PX] 内随机，默认 ±3。
// 例如中心 (100,100) 且该值为 3，实际点击 x=100±3、y=100±3（两次独立随机）。
let CLICK_JITTER_PX = 3;
// 每次点击之间的基准延迟（毫秒）：2.0 默认 600ms（控制台会以面板保存的值为准）。
let CLICK_INTERVAL_MS = 600;
// 每次点击间隔的随机幅度（毫秒）：每个间隔独立在 基准 ± 该值 内随机，默认 ±100ms。
let CLICK_INTERVAL_JITTER_MS = 100;
// 识别/求解完成到第一次点击前的等待（毫秒），留时间看清日志并松开屏幕。
let CLICK_START_DELAY_MS = 1500;
// 每次点击的按住时长（毫秒）。
let CLICK_PRESS_MS = 30;

// 在 Auto.js 6 点击“运行”后留出切换到游戏画面的时间；设为 0 可关闭。
let START_DELAY_MS = 3000;
// 2.0 独立配置/控制/状态文件（不碰 1.0 的 click_config.json / from_panel.flag）。
let LOAD_CONFIG_FILE = true;
let CONFIG_PATH = "/sdcard/Download/shuzhi/config/shuzhi2_config.json";
let PANEL_FLAG_PATH = "/sdcard/Download/shuzhi/config/shuzhi2_from_panel.flag";
let CONTROL_PATH = "/sdcard/Download/shuzhi/config/shuzhi2_control.json";
let STATUS_PATH = "/sdcard/Download/shuzhi/config/shuzhi2_status.json";
let launchedFromPanel = false;
let runToken = "";
let screenCaptureReady = false;
let currentIntervalMs = CLICK_INTERVAL_MS;
let controlPaused = false;
let controlStop = false;
let controlSeqSeen = -1;
let runTotalTargets = 0;
let runClickedCount = 0;
let runPhase = "starting";
let runSummaryText = "";

function ensureDir(path) {
  let dir = new java.io.File(path);
  if (!dir.exists()) {
    dir.mkdirs();
  }
}

function fileExists(path) {
  return new java.io.File(path).exists();
}

function fileLength(path) {
  let f = new java.io.File(path);
  return f.exists() ? f.length() : 0;
}

function removeIfExists(path) {
  let f = new java.io.File(path);
  if (f.exists()) {
    f.delete();
  }
}

/** 读取文本文件（UTF-8）。 */
function readText(path) {
  return files.read(path);
}

/** 写入文本文件（UTF-8），必要时创建目录。 */
function writeText(path, text) {
  let parent = new java.io.File(path).getParentFile();
  if (parent && !parent.exists()) {
    parent.mkdirs();
  }
  files.write(path, text);
}

function clampInt(value, min, max, fallback) {
  let n = Number(value);
  if (!isFinite(n)) return fallback;
  n = Math.round(n);
  if (n < min) return min;
  if (n > max) return max;
  return n;
}

// 悬浮控制台参数覆盖：JSON 里的 click_* 字段覆盖顶部默认值；非法字段回退默认值。
// 由控制台启动时，会留下 from_panel.flag（本次删除），跳过 3 秒切屏等待，结束后自动重新打开控制台。
let clickConfigLoaded = false;
if (LOAD_CONFIG_FILE) {
  try {
    if (fileExists(PANEL_FLAG_PATH)) {
      launchedFromPanel = true;
      try { runToken = String(readText(PANEL_FLAG_PATH) || ""); } catch (e) {}
      removeIfExists(PANEL_FLAG_PATH);
      START_DELAY_MS = 0;
    }
    if (fileExists(CONFIG_PATH)) {
      let cfg = JSON.parse(readText(CONFIG_PATH));
      if (cfg && typeof cfg === "object") {
        if (typeof cfg.click_enabled === "boolean") {
          CLICK_ENABLED = cfg.click_enabled;
        }
        CLICK_JITTER_PX = clampInt(cfg.click_jitter_px, 0, 50, CLICK_JITTER_PX);
        CLICK_INTERVAL_MS = clampInt(cfg.click_interval_ms, 0, 10000, CLICK_INTERVAL_MS);
        currentIntervalMs = CLICK_INTERVAL_MS;
        CLICK_INTERVAL_JITTER_MS = clampInt(cfg.click_interval_jitter_ms, 0, 1000, CLICK_INTERVAL_JITTER_MS);
        CLICK_START_DELAY_MS = clampInt(cfg.click_start_delay_ms, 0, 30000, CLICK_START_DELAY_MS);
        CLICK_PRESS_MS = clampInt(cfg.click_press_ms, 1, 2000, CLICK_PRESS_MS);
        clickConfigLoaded = true;
      }
    }
  } catch (e) {
    log("加载悬浮窗配置失败，使用脚本默认值: " + String(e && e.message ? e.message : e));
  }
  try {
    ensureDir(OUT_DIR);
    writeText(OUT_DIR + "/shuzhi2_last_effective_config.json", JSON.stringify({
      config_loaded: clickConfigLoaded,
      launched_from_panel: launchedFromPanel,
      click_enabled: CLICK_ENABLED,
      click_jitter_px: CLICK_JITTER_PX,
      click_interval_ms: CLICK_INTERVAL_MS,
      click_interval_jitter_ms: CLICK_INTERVAL_JITTER_MS,
      click_start_delay_ms: CLICK_START_DELAY_MS,
      click_press_ms: CLICK_PRESS_MS,
      start_delay_ms: START_DELAY_MS
    }));
  } catch (ignore) {
  }
  if (clickConfigLoaded) {
    log("已加载悬浮窗配置: 点击=" + CLICK_ENABLED + " 偏移=±" + CLICK_JITTER_PX + "px 间隔=" +
      CLICK_INTERVAL_MS + "±" + CLICK_INTERVAL_JITTER_MS + "ms 点击前等待=" + CLICK_START_DELAY_MS + "ms 按住=" + CLICK_PRESS_MS + "ms" +
      (launchedFromPanel ? " (悬浮窗启动)" : ""));
  }
}

if (!runToken) runToken = "direct-" + new Date().getTime();

function writeRunStatus(phase, extra) {
  runPhase = phase;
  let e = extra || {};
  let st = {
    token: runToken,
    phase: phase,
    clicked: typeof e.clicked === "number" ? e.clicked : runClickedCount,
    total: typeof e.total === "number" ? e.total : runTotalTargets,
    interval_ms: currentIntervalMs,
    interval_jitter_ms: CLICK_INTERVAL_JITTER_MS,
    paused: controlPaused === true,
    stop_requested: controlStop === true,
    message: e.message ? String(e.message) : "",
    summary_text: e.summary_text !== undefined ? String(e.summary_text) : runSummaryText
  };
  try {
    writeText(STATUS_PATH, JSON.stringify(st));
  } catch (ignore) {
  }
}

/** 读取 2.0 控制文件；只接受本次 runToken 的命令，文件缺失/损坏时保持现状。 */
function applyControlState() {
  try {
    if (!fileExists(CONTROL_PATH)) return false;
    let raw = readText(CONTROL_PATH);
    if (!raw) return false;
    let j = JSON.parse(raw);
    if (!j || typeof j !== "object") return false;
    if (j.token !== runToken) return false;
    let seq = Number(j.seq);
    if (isFinite(seq)) {
      if (seq === controlSeqSeen) return false;
      controlSeqSeen = seq;
    }
    if (typeof j.paused === "boolean") controlPaused = j.paused;
    if (typeof j.stop === "boolean") controlStop = j.stop;
    if (j.interval_ms !== undefined && j.interval_ms !== null) {
      currentIntervalMs = clampInt(j.interval_ms, 0, 10000, currentIntervalMs);
      CLICK_INTERVAL_MS = currentIntervalMs;
    }
    return true;
  } catch (e) {
    return false;
  }
}

/** 暂停时阻塞等待继续或停止；返回 false 表示收到停止。 */
function waitIfPaused() {
  let announced = false;
  while (true) {
    applyControlState();
    if (controlStop) return false;
    if (!controlPaused) return true;
    if (!announced) {
      writeRunStatus("paused", { clicked: runClickedCount, total: runTotalTargets, message: "已暂停" });
      announced = true;
    }
    sleep(30);
  }
}

/** 返回 [min, max] 内的随机整数（含端点）。 */
function randomIntInclusive(min, max) {
  let lo = Math.ceil(Number(min));
  let hi = Math.floor(Number(max));
  if (!isFinite(lo) || !isFinite(hi) || hi <= lo) return lo;
  return Math.floor(Math.random() * (hi - lo + 1)) + lo;
}

/**
 * 可中断等待：每 30ms 检查停止/暂停/间隔变化。
 * dynamicInterval=true 时以当前 currentIntervalMs + intervalJitter 为目标（调快/调慢立即影响本次等待）；
 * 否则等待固定 ms（用于点击前等待）。
 */
function waitControlled(ms, dynamicInterval, intervalJitter) {
  let start = new Date().getTime();
  let pausedAnnounced = false;
  let jitter = Number(intervalJitter) || 0;
  while (true) {
    applyControlState();
    if (controlStop) return false;
    if (controlPaused) {
      if (!pausedAnnounced) {
        writeRunStatus("paused", { clicked: runClickedCount, total: runTotalTargets, message: "已暂停" });
        pausedAnnounced = true;
      }
      sleep(30);
      start = new Date().getTime();
      continue;
    }
    pausedAnnounced = false;
    let target = dynamicInterval ? Math.max(0, currentIntervalMs + jitter) : ms;
    let elapsed = new Date().getTime() - start;
    if (elapsed >= target) return true;
    let slice = target - elapsed;
    if (slice > 30) slice = 30;
    if (slice < 1) slice = 1;
    sleep(slice);
  }
}

/**
 * 可选：由 Auto.js 自己截屏保存为 PNG。
 * 首次调用可能弹出系统录屏授权框；游戏脚本中可复用已授权的 MediaProjection。
 */
function captureScreenTo(path) {
  if (!screenCaptureReady) {
    if (!requestScreenCapture(false)) {
      throw new Error("requestScreenCapture failed");
    }
    screenCaptureReady = true;
  }
  sleep(300);
  let img = captureScreen();
  if (!img) {
    throw new Error("captureScreen returned null");
  }
  let parent = new java.io.File(path).getParentFile();
  if (parent && !parent.exists()) {
    parent.mkdirs();
  }
  let ok = images.save(img, path, "png", 100);
  img.recycle();
  if (!ok) {
    throw new Error("images.save failed: " + path);
  }
  return path;
}

/**
 * 调用 Android 识别 APK。
 *
 * @param {string} imagePath  设备内截图绝对路径
 * @param {object} [options]
 *   - requestId  {string} 请求唯一 ID，默认 req-<时间戳>
 *   - outputPath {string} 结果 JSON 路径，默认 /sdcard/Download/shuzhi/out/<requestId>.json
 *   - timeoutMs  {number} 超时毫秒，默认 15000
 *   - debugMode  {boolean} 是否输出中间字段，默认 true
 *   - solve      {boolean} 是否请求 APK 同时调用本地 Solver，默认 false（旧行为）
 *   - coordinates {boolean} 是否请求 APK 计算格子中心坐标（需要 solve=true），默认 false
 *   - overlay    {boolean} 是否在识别成功后显示中心点/分隔线悬浮验证层，默认 false
 * @returns {object} APK 写入的结果 JSON 对象
 */
function recognizeImage(imagePath, options) {
  let opts = options || {};
  let requestId = opts.requestId || ("req-" + new Date().getTime());
  let outputPath = opts.outputPath || (OUT_DIR + "/" + requestId + ".json");
  let timeoutMs = opts.timeoutMs || 15000;
  let debugMode = opts.debugMode !== false;
  let solve = opts.solve === true;
  let coordinates = opts.coordinates === true;
  let overlay = opts.overlay === true;

  if (!fileExists(imagePath)) {
    throw new Error("input image not found: " + imagePath);
  }
  ensureDir(REQ_DIR);
  ensureDir(OUT_DIR);
  let outParent = new java.io.File(outputPath).getParentFile();
  if (outParent && !outParent.exists()) {
    outParent.mkdirs();
  }
  removeIfExists(outputPath);

  let requestPath = REQ_DIR + "/" + requestId + ".json";
  let request = {
    request_id: requestId,
    image_path: imagePath,
    output_path: outputPath,
    debug_mode: debugMode,
    solve: solve
  };
  if (coordinates) {
    request.coordinates = true;
  }
  if (overlay) {
    request.overlay = true;
  }
  writeText(requestPath, JSON.stringify(request));

  // 只传 request_path；APK 必须从请求文件读取 image_path / output_path / request_id。
  app.startActivity({
    packageName: PKG,
    className: PKG + ".MainActivity",
    extras: {
      request_path: requestPath
    }
  });

  let start = new Date().getTime();
  let lastReadError = "";
  while (new Date().getTime() - start < timeoutMs) {
    if (fileExists(outputPath) && fileLength(outputPath) > 20) {
      try {
        let text = readText(outputPath);
        if (text && text.length > 0) {
          let obj = JSON.parse(text);
          if (obj && obj.request_id === requestId) {
            return obj;
          }
        }
      } catch (e) {
        lastReadError = String(e && e.message ? e.message : e);
      }
    }
    sleep(100);
  }
  throw new Error("recognize timeout after " + timeoutMs + "ms, request_id=" + requestId +
    ", output=" + outputPath + (lastReadError ? ", lastReadError=" + lastReadError : ""));
}

/**
 * 一键截屏并识别：Auto.js 6 截屏保存 → 文件 IPC 调用识别 APK → 返回结果对象。
 * 游戏界面在前台时可直接使用；首次调用 requestScreenCapture 可能要求录屏授权。
 */
function recognizeScreen(options) {
  let opts = options || {};
  ensureDir(OUT_DIR);
  let shotPath = opts.screenPath || (BASE + "/input/auto_screen.png");
  captureScreenTo(shotPath);
  return recognizeImage(shotPath, opts);
}

/**
 * S6：校验识别/求解/坐标结果一致后，提取所有需要点击的“填黑”格子中心坐标。
 * 任何一项校验失败都会抛异常，调用方不得继续点击。
 */
function buildClickTargets(result) {
  if (!result || result.status !== "success") {
    throw new Error("识别状态不是 success: " + (result ? result.status : "-"));
  }
  let solver = result.solver;
  if (!solver) throw new Error("响应缺少 solver");
  if (solver.status !== "UNIQUE") throw new Error("求解状态不是 UNIQUE: " + solver.status);
  let v = solver.validation;
  if (!v || v.checked !== true || v.row_clues_match !== true || v.col_clues_match !== true) {
    throw new Error("Solver 独立校验未通过");
  }
  if (!solver.solution) throw new Error("缺少 solver.solution");
  let coords = result.coordinates;
  if (!coords || coords.status !== "OK") {
    throw new Error("坐标状态不是 OK: " + (coords ? coords.status : "-"));
  }
  if (!coords.cells || coords.cells.length === 0) throw new Error("缺少 coordinates.cells");
  let rows = solver.rows;
  let cols = solver.cols;
  if (coords.rows !== rows || coords.cols !== cols) {
    throw new Error("坐标行列数与求解不一致: " + coords.rows + "x" + coords.cols + " vs " + rows + "x" + cols);
  }
  if (coords.cells.length !== rows * cols) {
    throw new Error("坐标格子数量不正确: " + coords.cells.length + " != " + (rows * cols));
  }

  // 1) 从 solution 字符矩阵统计填黑格
  let expected = {};
  let expectedCount = 0;
  if (solver.solution.length !== rows) throw new Error("solution 行数不正确");
  for (let r = 0; r < rows; r++) {
    let line = String(solver.solution[r]);
    if (line.length !== cols) throw new Error("solution 第 " + r + " 行长度不正确");
    for (let c = 0; c < cols; c++) {
      let ch = line.charAt(c);
      if (ch !== "0" && ch !== "1") throw new Error("solution 第 " + r + " 行第 " + c + " 列不是 0/1");
      if (ch === "1") {
        expected[r + "," + c] = true;
        expectedCount++;
      }
    }
  }

  // 2) 若 solver.filled_cells 存在，与 solution 交叉核对
  if (solver.filled_cells && solver.filled_cells.length !== undefined) {
    if (solver.filled_cells.length !== expectedCount) {
      throw new Error("solver.filled_cells 数量与 solution 不一致: " + solver.filled_cells.length + " vs " + expectedCount);
    }
    let seen = {};
    for (let i = 0; i < solver.filled_cells.length; i++) {
      let fc = solver.filled_cells[i];
      if (!fc || typeof fc.row !== "number" || typeof fc.col !== "number") {
        throw new Error("solver.filled_cells 单项格式不正确");
      }
      let key = fc.row + "," + fc.col;
      if (fc.row < 0 || fc.row >= rows || fc.col < 0 || fc.col >= cols) {
        throw new Error("solver.filled_cells 越界: " + key);
      }
      if (expected[key] !== true) throw new Error("solver.filled_cells 与 solution 不一致: " + key);
      if (seen[key]) throw new Error("solver.filled_cells 重复: " + key);
      seen[key] = true;
    }
  }

  // 3) 与 coordinates.cells 的 filled 标记交叉核对，并取出填黑格中心点
  let targets = [];
  let coordFilledCount = 0;
  let coordSeen = {};
  for (let i = 0; i < coords.cells.length; i++) {
    let cell = coords.cells[i];
    if (!cell || typeof cell.row !== "number" || typeof cell.col !== "number") {
      throw new Error("coordinates.cells 单项格式不正确");
    }
    if (cell.row < 0 || cell.row >= rows || cell.col < 0 || cell.col >= cols) {
      throw new Error("coordinates.cells 越界: " + cell.row + "," + cell.col);
    }
    let key = cell.row + "," + cell.col;
    if (coordSeen[key]) throw new Error("coordinates.cells 重复: " + key);
    coordSeen[key] = true;
    let shouldFill = expected[key] === true;
    if (cell.filled === true) {
      coordFilledCount++;
      if (!shouldFill) throw new Error("coordinates.filled 与 solution 不一致: " + key);
      if (typeof cell.x !== "number" || typeof cell.y !== "number" || !isFinite(cell.x) || !isFinite(cell.y)) {
        throw new Error("coordinates.cells 坐标非法: " + key);
      }
      targets.push(cell);
    } else if (shouldFill) {
      throw new Error("coordinates.cells 缺少填黑格: " + key);
    }
  }
  if (coordFilledCount !== expectedCount) {
    throw new Error("coordinates 填黑格总数与 solution 不一致: " + coordFilledCount + " vs " + expectedCount);
  }
  if (targets.length !== expectedCount) {
    throw new Error("待点击格数不正确: " + targets.length + " vs " + expectedCount);
  }

  targets.sort(function (a, b) {
    return a.row !== b.row ? a.row - b.row : a.col - b.col;
  });

  // 4) 点击前检查所有目标都在屏幕内
  let W = device.width;
  let H = device.height;
  for (let i = 0; i < targets.length; i++) {
    let x = Math.round(targets[i].x);
    let y = Math.round(targets[i].y);
    if (x < 0 || y < 0 || x >= W || y >= H) {
      throw new Error("目标坐标越界 (" + targets[i].row + "," + targets[i].col + ")=" + x + "," + y + " 屏幕=" + W + "x" + H);
    }
  }
  return targets;
}

/** 在中心坐标取整后叠加 [-maxJitter, +maxJitter] 的随机整数偏移（每轴独立）。 */
function jitteredPoint(cell, maxJitter) {
  let j = Math.max(0, Math.floor(Number(maxJitter) || 0));
  let dx = j > 0 ? Math.floor(Math.random() * (j * 2 + 1)) - j : 0;
  let dy = j > 0 ? Math.floor(Math.random() * (j * 2 + 1)) - j : 0;
  return {
    x: Math.round(cell.x) + dx,
    y: Math.round(cell.y) + dy,
    dx: dx,
    dy: dy
  };
}

/**
 * 数织 2.0：按 UNIQUE 答案逐格点击填黑格，支持运行中暂停/继续/停止/间隔±200ms。
 * 每次点击间隔在基准间隔基础上独立随机 ±CLICK_INTERVAL_JITTER_MS（默认 ±100ms）。
 * 暂停和停止都在两次点击之间生效（当前一次点击完整结束后），不打断半次 press。
 * 任一点击返回 false 或抛异常会中止后续点击并在返回值中报告，不自动重试。
 */
function clickSolution(result) {
  let targets = buildClickTargets(result);
  let initialIntervalMs = CLICK_INTERVAL_MS;
  currentIntervalMs = initialIntervalMs;
  controlPaused = false;
  controlStop = false;
  controlSeqSeen = -1;
  applyControlState();
  let report = {
    enabled: true,
    executed: true,
    total: targets.length,
    clicked: 0,
    failed: 0,
    jitter_px: CLICK_JITTER_PX,
    interval_ms: currentIntervalMs,
    initial_interval_ms: initialIntervalMs,
    interval_jitter_ms: CLICK_INTERVAL_JITTER_MS,
    press_ms: CLICK_PRESS_MS,
    stopped_by_user: false,
    aborted: null
  };
  runTotalTargets = targets.length;
  runClickedCount = 0;
  if (targets.length === 0) {
    log("点击: 答案没有填黑格，无需点击");
    report.interval_ms = currentIntervalMs;
    return report;
  }
  if (typeof auto !== "undefined" && auto.waitFor) {
    auto.waitFor();
  }
  writeRunStatus("clicking", { clicked: 0, total: targets.length, message: "准备点击" });
  if (CLICK_START_DELAY_MS > 0) {
    if (typeof launchedFromPanel === "undefined" || !launchedFromPanel) {
      toast("即将点击 " + targets.length + " 格，" + Math.round(CLICK_START_DELAY_MS / 100) / 10 + "秒后开始，请勿触摸屏幕");
    }
    log("点击准备: " + targets.length + " 格，等待 " + CLICK_START_DELAY_MS + "ms 后开始");
    if (!waitControlled(CLICK_START_DELAY_MS, false)) {
      report.aborted = "用户停止";
      report.stopped_by_user = true;
      report.interval_ms = currentIntervalMs;
      log("点击停止: 用户停止");
      return report;
    }
  }
  for (let i = 0; i < targets.length; i++) {
    if (!waitIfPaused()) {
      report.aborted = "用户停止";
      report.stopped_by_user = true;
      log("点击停止: 用户停止");
      break;
    }
    let cell = targets[i];
    let p = jitteredPoint(cell, CLICK_JITTER_PX);
    let ok = false;
    try {
      if (typeof press === "function") {
        ok = press(p.x, p.y, CLICK_PRESS_MS);
      } else {
        ok = click(p.x, p.y);
      }
    } catch (e) {
      report.failed++;
      report.aborted = "第 " + (i + 1) + " 次点击异常: " + String(e && e.message ? e.message : e);
      log("点击异常 行" + cell.row + " 列" + cell.col + " 目标=" + p.x + "," + p.y + ": " + report.aborted);
      break;
    }
    report.clicked++;
    runClickedCount = report.clicked;
    let dxText = (p.dx >= 0 ? "+" : "") + p.dx;
    let dyText = (p.dy >= 0 ? "+" : "") + p.dy;
    log("点击 " + (i + 1) + "/" + targets.length + " (行" + cell.row + ",列" + cell.col + ") -> (" +
      p.x + "," + p.y + ") 偏移(" + dxText + "," + dyText + ") " + (ok === false ? "失败" : "OK"));
    if (ok === false) {
      report.failed++;
      report.aborted = "第 " + (i + 1) + " 次点击返回 false，已中止";
      log("点击中止: " + report.aborted);
      break;
    }
    writeRunStatus(controlPaused ? "paused" : "clicking", {
      clicked: report.clicked,
      total: targets.length,
      message: "运行中"
    });
    if (i < targets.length - 1) {
      // 每个点击间隔独立随机：基准 interval ± CLICK_INTERVAL_JITTER_MS。
      let gapJitterMs = randomIntInclusive(-CLICK_INTERVAL_JITTER_MS, CLICK_INTERVAL_JITTER_MS);
      if (!waitControlled(0, true, gapJitterMs)) {
        report.aborted = "用户停止";
        report.stopped_by_user = true;
        log("点击停止: 用户停止（已点 " + report.clicked + "/" + targets.length + "）");
        break;
      }
    }
  }
  report.interval_ms = currentIntervalMs;
  return report;
}

/** 从识别结果中提取行列线索（优先结构化数组，兼容文本字段）。 */
function extractClues(result) {
  let rows = result.row_clues;
  let cols = result.col_clues;
  if (!rows && result.row_clues_text) {
    rows = result.row_clues_text.map(function (s) {
      return s ? s.split(" ").map(function (x) { return parseInt(x, 10); }) : [];
    });
  }
  if (!cols && result.col_clues_text) {
    cols = result.col_clues_text.map(function (s) {
      return s ? s.split(" ").map(function (x) { return parseInt(x, 10); }) : [];
    });
  }
  return { rows: rows || [], cols: cols || [] };
}

// ---------- 直接运行时的自测入口 ----------
try {
  ensureDir(OUT_DIR);
  writeRunStatus("recognizing", { clicked: 0, total: 0, message: "识别中" });
  // 截屏前只写日志，不弹 toast：toast 会盖住棋盘底部一行，导致 grid 检测少一条横线（10×10 第37关实测 grid-unconfirmed）。
  log("请切换到游戏，" + Math.round(START_DELAY_MS / 1000) + "秒后截屏");
  if (START_DELAY_MS > 0) {
    sleep(START_DELAY_MS);
  }
  log("AutoJs6 识别调用开始");
  let clientStart = new Date().getTime();
  if (CAPTURE_FROM_SCREEN) {
    captureScreenTo(TEST_IMAGE);
  }
  let wantCoordinates = SOLVE_ENABLED && COORDINATES_ENABLED;
  let wantOverlay = wantCoordinates && OVERLAY_ENABLED && !CLICK_ENABLED;
  if (CLICK_ENABLED && OVERLAY_ENABLED) {
    log("提示: CLICK_ENABLED=true，本次不请求悬浮层（请先设 CLICK_ENABLED=false 再开启 OVERLAY_ENABLED 验证坐标）");
  }
  if (CLICK_ENABLED && !launchedFromPanel) {
    toast("识别+求解+坐标后执行点击：随机±" + CLICK_JITTER_PX + "px，间隔" + CLICK_INTERVAL_MS + "±" + CLICK_INTERVAL_JITTER_MS + "ms");
  }
  let result = recognizeImage(TEST_IMAGE, {
    requestId: "ajs-" + new Date().getTime(),
    timeoutMs: 15000,
    debugMode: true,
    solve: SOLVE_ENABLED,
    coordinates: wantCoordinates,
    overlay: wantOverlay
  });
  let clientElapsed = new Date().getTime() - clientStart;
  let clues = extractClues(result);
  let summary = {
    client: "autojs6",
    client_elapsed_ms: clientElapsed,
    status: result.status,
    request_id: result.request_id,
    board_size: result.board_size,
    board_bbox: result.board_bbox,
    cell_size: result.cell_size,
    row_clues: clues.rows,
    col_clues: clues.cols,
    row_clues_text: result.row_clues_text,
    col_clues_text: result.col_clues_text,
    warnings: result.warnings,
    error: result.error,
    solver: result.solver || null,
    coordinates: result.coordinates || null,
    click: CLICK_ENABLED ? { enabled: true, executed: false } : { enabled: false, executed: false },
    apk_elapsed_ms: result.elapsed_ms,
    algorithm_version: result.algorithm_version,
    template_version: result.template_version
  };
  writeText(TEST_OUTPUT, JSON.stringify(summary));
  log("===== AutoJs6 识别结果 =====");
  log("status=" + result.status + " N=" + result.board_size + " request_id=" + result.request_id);
  let rowClueLines = (result.row_clues_text && result.row_clues_text.length > 0)
    ? result.row_clues_text
    : clues.rows.map(function (nums) { return nums.join(" "); });
  let colClueLines = (result.col_clues_text && result.col_clues_text.length > 0)
    ? result.col_clues_text
    : clues.cols.map(function (nums) { return nums.join(" "); });
  log("行线索:");
  for (let ri = 0; ri < rowClueLines.length; ri++) {
    log(rowClueLines[ri]);
  }
  log("列线索:");
  for (let ci = 0; ci < colClueLines.length; ci++) {
    log(colClueLines[ci]);
  }
  if (result.warnings && result.warnings.length > 0) {
    log("识别警告: " + JSON.stringify(result.warnings));
  }
  if (result.error) {
    log("识别错误: " + result.error);
  }
  if (result.solver) {
    let solverValidation = result.solver.validation;
    log("求解状态: " + result.solver.status +
      " validation=" + (solverValidation ? (solverValidation.row_clues_match + "/" + solverValidation.col_clues_match) : "-") +
      " elapsed_ms=" + (result.solver.stats ? result.solver.stats.elapsed_ms : "-"));
    if (result.solver.solution) {
      log("答案矩阵(1=填黑,0=留白):");
      for (let r = 0; r < result.solver.solution.length; r++) {
        log(result.solver.solution[r]);
      }
    }
    if (result.solver.error) {
      log("求解错误: " + JSON.stringify(result.solver.error));
    }
  } else {
    log("求解结果: 未请求(solve=false)");
  }
  if (result.coordinates) {
    let coords = result.coordinates;
    log("坐标状态: " + coords.status + " source=" + coords.source +
      " rows=" + coords.rows + " cols=" + coords.cols +
      " cells=" + (coords.cells ? coords.cells.length : 0));
    if (coords.status === "OK") {
      let b = coords.board;
      log("棋盘边界: x=" + b.x + " y=" + b.y + " x1=" + b.x1 + " y1=" + b.y1 +
        " cell=" + b.cell_w + "x" + b.cell_h);
      log("分隔线X: " + coords.separator_lines.x.join(" "));
      log("分隔线Y: " + coords.separator_lines.y.join(" "));
      if (coords.cells && coords.cells.length > 0) {
        log("中心坐标示例: (0,0)=" + coords.cells[0].x + "," + coords.cells[0].y +
          " (0,1)=" + coords.cells[1].x + "," + coords.cells[1].y);
      }
    } else if (coords.error) {
      log("坐标错误: " + JSON.stringify(coords.error));
    }
  }
  // S6：仅当 CLICK_ENABLED=true 且以上 UNIQUE/校验/坐标/一致性全部通过时才点击。
  let solverStatus = result.solver ? result.solver.status : "-";
  let coordsStatus = result.coordinates ? result.coordinates.status : "-";
  let baseSummaryText = String(result.status) + " N=" + result.board_size +
    " solver=" + solverStatus + " coords=" + coordsStatus;
  if (CLICK_ENABLED) {
    try {
      let clickReport = clickSolution(result);
      summary.click = clickReport;
      if (clickReport.aborted) {
        log("点击结束: 已点 " + clickReport.clicked + "/" + clickReport.total + "，失败 " + clickReport.failed + "，中止原因: " + clickReport.aborted);
        if (!launchedFromPanel) toast("点击中止: " + clickReport.aborted);
        runSummaryText = baseSummaryText + " 已点 " + clickReport.clicked + "/" + clickReport.total + " 中止: " + clickReport.aborted;
      } else {
        log("点击完成: " + clickReport.clicked + "/" + clickReport.total +
          " 格，随机±" + clickReport.jitter_px + "px，间隔" + clickReport.interval_ms + "ms");
        if (!launchedFromPanel) toast("点击完成 " + clickReport.clicked + "/" + clickReport.total);
        runSummaryText = baseSummaryText + " 已点 " + clickReport.clicked + "/" + clickReport.total;
      }
    } catch (e) {
      let clickErr = String(e && e.message ? e.message : e);
      summary.click = { enabled: true, executed: false, total: 0, clicked: 0, failed: 0, aborted: clickErr };
      log("点击中止(未开始): " + clickErr);
      if (!launchedFromPanel) toast("点击中止: " + clickErr);
      runSummaryText = baseSummaryText + " 点击中止: " + clickErr;
    }
  } else if (result.coordinates && result.coordinates.status === "OK") {
    log("点击执行: 未启用(CLICK_ENABLED=false)");
    runSummaryText = baseSummaryText + " 点击未启用";
  } else {
    runSummaryText = baseSummaryText + " 点击未启用";
  }
  writeText(TEST_OUTPUT, JSON.stringify(summary));

  if (!launchedFromPanel) {
    toast("识别完成 N=" + result.board_size + " status=" + result.status +
      " solver=" + (result.solver ? result.solver.status : "-") +
      " coords=" + (result.coordinates ? result.coordinates.status : "-") +
      " click=" + (summary.click && summary.click.clicked ? summary.click.clicked : (CLICK_ENABLED ? "0" : "-")));
  }
  let finalClicked = summary.click && typeof summary.click.clicked === "number" ? summary.click.clicked : 0;
  let finalTotal = summary.click && typeof summary.click.total === "number" ? summary.click.total : 0;
  writeRunStatus("done", {
    clicked: finalClicked,
    total: finalTotal,
    summary_text: runSummaryText,
    message: "完成"
  });
} catch (e) {
  let err = String(e && e.message ? e.message : e);
  try {
    writeText(TEST_OUTPUT, JSON.stringify({ client: "autojs6", status: "client_error", error: err }));
  } catch (ignore) {
  }
  log("识别脚本异常: " + err);
  if (!launchedFromPanel) toast("识别失败: " + err);
  runSummaryText = "执行异常: " + err;
  writeRunStatus("error", { summary_text: runSummaryText, message: err });
}
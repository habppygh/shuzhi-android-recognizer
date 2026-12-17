/**
 * Auto.js 6 调用示例：文件请求 → 启动数织 Android 识别 APK → 读取结果 JSON。
 *
 * 运行前准备：
 *   1. MuMu 中已安装 com.habppygh.shuzhi.recognizer，并已授权：
 *      adb shell pm grant com.habppygh.shuzhi.recognizer android.permission.READ_EXTERNAL_STORAGE
 *      adb shell cmd appops set com.habppygh.shuzhi.recognizer MANAGE_EXTERNAL_STORAGE allow
 *   2. 截图文件已保存在 /sdcard/Download/shuzhi/input/xxx.png（可用 captureScreenTo() 或 Auto.js 截图保存）。
 *
 * 本脚本可直接运行：识别 TEST_IMAGE，并把客户端汇总写到 TEST_OUTPUT。
 */

let PKG = "com.habppygh.shuzhi.recognizer";
let ACTION = PKG + ".ACTION_RECOGNIZE";
let BASE = "/sdcard/Download/shuzhi";
let REQ_DIR = BASE + "/requests";
let OUT_DIR = BASE + "/out";
let TEST_IMAGE = BASE + "/input/auto_test.png";
let TEST_OUTPUT = OUT_DIR + "/autojs_test_result.json";
// 设为 true 时，自测入口先用 Auto.js 截屏覆盖 TEST_IMAGE 再识别（游戏内一键识别可开启）。
let CAPTURE_FROM_SCREEN = true;
// S4：自测入口请求识别 APK 同时调用本地 Kotlin Solver；设为 false 时仅识别（旧行为）。
let SOLVE_ENABLED = true;
// 在 Auto.js 6 点击“运行”后留出切换到游戏画面的时间；设为 0 可关闭。
let START_DELAY_MS = 3000;
let screenCaptureReady = false;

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
 * @returns {object} APK 写入的结果 JSON 对象
 */
function recognizeImage(imagePath, options) {
  let opts = options || {};
  let requestId = opts.requestId || ("req-" + new Date().getTime());
  let outputPath = opts.outputPath || (OUT_DIR + "/" + requestId + ".json");
  let timeoutMs = opts.timeoutMs || 15000;
  let debugMode = opts.debugMode !== false;
  let solve = opts.solve === true;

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
  toast("请切换到游戏，" + Math.round(START_DELAY_MS / 1000) + "秒后截屏");
  if (START_DELAY_MS > 0) {
    sleep(START_DELAY_MS);
  }
  toast("AutoJs6 识别调用开始");
  let clientStart = new Date().getTime();
  if (CAPTURE_FROM_SCREEN) {
    captureScreenTo(TEST_IMAGE);
  }
  let result = recognizeImage(TEST_IMAGE, {
    requestId: "ajs-" + new Date().getTime(),
    timeoutMs: 15000,
    debugMode: true,
    solve: SOLVE_ENABLED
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
  toast("识别完成 N=" + result.board_size + " status=" + result.status +
    " solver=" + (result.solver ? result.solver.status : "-"));
} catch (e) {
  let err = String(e && e.message ? e.message : e);
  try {
    writeText(TEST_OUTPUT, JSON.stringify({ client: "autojs6", status: "client_error", error: err }));
  } catch (ignore) {
  }
  log("识别脚本异常: " + err);
  toast("识别失败: " + err);
}
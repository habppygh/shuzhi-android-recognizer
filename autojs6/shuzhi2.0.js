/**
 * 数织 2.0 悬浮控制台（Auto.js 6）
 *
 * 独立新脚本：不修改 1.0 的 recognize_client.js / control_panel.js。
 * 配套执行脚本：shuzhi2.0_runner.js（与本脚本一起部署在同目录）。
 *
 * 用法：
 *   1. 在 Auto.js 里运行本脚本（例如 /sdcard/脚本/shuzhi2.0.js）。
 *   2. 出现“≡ 数织2.0”悬浮面板，可调参数；切到游戏关卡画面。
 *   3. 点“开始识别 / 执行点击”：面板先隐藏（避免挡住截屏），由 runner 完成识别→求解→坐标→点击。
 *   4. 进入点击阶段时自动出现小型点击控制条：
 *        暂停/继续、停止、快-200、慢+200
 *      点击期间实时生效；速度/间隔调整会同步保存为 2.0 配置（不影响 1.0 配置）。
 *   5. 点击完成或停止后控制条消失，主面板自动回来显示结果。
 *
 * 2.0 独立文件（不碰 1.0）：
 *   配置: /sdcard/Download/shuzhi/config/shuzhi2_config.json
 *   控制: /sdcard/Download/shuzhi/config/shuzhi2_control.json
 *   状态: /sdcard/Download/shuzhi/config/shuzhi2_status.json
 *   结果: /sdcard/Download/shuzhi/out/shuzhi2_result.json
 */

let BASE = "/sdcard/Download/shuzhi";
let CONFIG_PATH = BASE + "/config/shuzhi2_config.json";
let CONTROL_PATH = BASE + "/config/shuzhi2_control.json";
let STATUS_PATH = BASE + "/config/shuzhi2_status.json";
let PANEL_FLAG_PATH = BASE + "/config/shuzhi2_from_panel.flag";
let RUNNER_CANDIDATES = [
  "/sdcard/autojs6/shuzhi2.0_runner.js",
  "/sdcard/脚本/shuzhi2.0_runner.js"
];

// 没有保存过 2.0 配置时的默认值（与用户当前常用参数一致）。
let DEFAULTS = {
  click_enabled: true,
  click_jitter_px: 3,
  click_interval_ms: 600,
  click_interval_jitter_ms: 100,
  click_start_delay_ms: 100,
  click_press_ms: 30
};

let LIMITS = {
  click_jitter_px: [0, 50],
  click_interval_ms: [0, 10000],
  click_interval_jitter_ms: [0, 1000],
  click_start_delay_ms: [0, 30000],
  click_press_ms: [5, 2000]
};

// 点击阶段小控制条“快/慢”每次调整 200ms（控制 600ms 基准间隔；主面板 -50/-10/+10/+50 仍用于精细微调）。
let INTERVAL_STEP_MS = 200;

let state = {
  cfg: null,
  posX: 208,
  posY: 140,
  hudX: 0,
  hudY: 140,
  running: false,
  runToken: "",
  controlSeq: 0,
  paused: false,
  stopRequested: false,
  stopPressedAt: 0,
  interval: DEFAULTS.click_interval_ms,
  intervalJitter: DEFAULTS.click_interval_jitter_ms,
  lastStatus: null,
  lastResultText: ""
};
let winExpanded = null;
let winPill = null;
let winHud = null;

function exists(path) {
  return new java.io.File(path).exists();
}

function removeFile(path) {
  let f = new java.io.File(path);
  if (f.exists()) f.delete();
}

function readText(path) {
  return files.read(path);
}

function writeText(path, text) {
  let parent = new java.io.File(path).getParentFile();
  if (parent && !parent.exists()) parent.mkdirs();
  files.write(path, text);
}

function toIntInRange(value, min, max, fallback) {
  let n = Number(value);
  if (!isFinite(n)) return fallback;
  n = Math.round(n);
  if (n < min) n = min;
  if (n > max) n = max;
  return n;
}

function readConfig() {
  let cfg = {
    click_enabled: DEFAULTS.click_enabled,
    click_jitter_px: DEFAULTS.click_jitter_px,
    click_interval_ms: DEFAULTS.click_interval_ms,
    click_interval_jitter_ms: DEFAULTS.click_interval_jitter_ms,
    click_start_delay_ms: DEFAULTS.click_start_delay_ms,
    click_press_ms: DEFAULTS.click_press_ms
  };
  try {
    if (exists(CONFIG_PATH)) {
      let j = JSON.parse(readText(CONFIG_PATH));
      if (j && typeof j === "object") {
        if (typeof j.click_enabled === "boolean") cfg.click_enabled = j.click_enabled;
        cfg.click_jitter_px = toIntInRange(j.click_jitter_px, LIMITS.click_jitter_px[0], LIMITS.click_jitter_px[1], cfg.click_jitter_px);
        cfg.click_interval_ms = toIntInRange(j.click_interval_ms, LIMITS.click_interval_ms[0], LIMITS.click_interval_ms[1], cfg.click_interval_ms);
        cfg.click_interval_jitter_ms = toIntInRange(j.click_interval_jitter_ms, LIMITS.click_interval_jitter_ms[0], LIMITS.click_interval_jitter_ms[1], cfg.click_interval_jitter_ms);
        cfg.click_start_delay_ms = toIntInRange(j.click_start_delay_ms, LIMITS.click_start_delay_ms[0], LIMITS.click_start_delay_ms[1], cfg.click_start_delay_ms);
        cfg.click_press_ms = toIntInRange(j.click_press_ms, LIMITS.click_press_ms[0], LIMITS.click_press_ms[1], cfg.click_press_ms);
      }
    }
  } catch (e) {
    log("读取 2.0 控制台配置失败，使用默认值: " + String(e && e.message ? e.message : e));
  }
  return cfg;
}

function saveConfig(cfg) {
  writeText(CONFIG_PATH, JSON.stringify(cfg));
}

function escapeXml(s) {
  return String(s)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&apos;");
}

function readV2Status() {
  try {
    if (!exists(STATUS_PATH)) return null;
    let j = JSON.parse(readText(STATUS_PATH));
    if (!j || typeof j !== "object") return null;
    return j;
  } catch (e) {
    return null;
  }
}

function readStatusText() {
  if (state.lastResultText) return "上次: " + state.lastResultText;
  try {
    let j = readV2Status();
    if (j && j.summary_text) return "上次: " + j.summary_text;
  } catch (e) {}
  return "上次: 暂无记录";
}

function findRunnerPath() {
  for (let i = 0; i < RUNNER_CANDIDATES.length; i++) {
    if (exists(RUNNER_CANDIDATES[i])) return RUNNER_CANDIDATES[i];
  }
  return "";
}

function buildExpandedXml(cfg, statusText) {
  let x = "";
  x += '<vertical id="panelroot" w="252" bg="#E61B1B1B" padding="8">';
  x += '<horizontal gravity="center_vertical">';
  x += '<text id="title" text="≡ 数织2.0" textColor="#FFFFFF" textSize="15sp" w="138" h="34" gravity="center_vertical"/>';
  x += '<text id="collapsebtn" clickable="true" text="收起" textColor="#FFFFFF" textSize="12sp" w="48" h="32" gravity="center" bg="#37474F" marginLeft="4"/>';
  x += '<text id="closebtn" clickable="true" text="×" textColor="#FFFFFF" textSize="16sp" w="32" h="32" gravity="center" bg="#B71C1C" marginLeft="4"/>';
  x += '</horizontal>';
  x += '<text id="status" text="' + escapeXml(statusText) + '" textColor="#B0BEC5" textSize="11sp" marginTop="2"/>';
  x += '<horizontal gravity="center_vertical" marginTop="4">';
  x += '<text text="执行点击" textColor="#FFFFFF" textSize="13sp" w="94" h="36" gravity="center_vertical"/>';
  x += '<checkbox id="clickswitch" text="开关" textColor="#FFFFFF" textSize="13sp" checked="' + (cfg.click_enabled ? "true" : "false") + '"/>';
  x += '</horizontal>';

  // 随机偏移：-5 -1 值 +1 +5
  x += '<horizontal gravity="center_vertical" marginTop="2">';
  x += '<text text="偏移(px)" textColor="#FFFFFF" textSize="12sp" w="78" h="34" gravity="center_vertical"/>';
  x += '<text id="jitm5" clickable="true" text="-5" textColor="#FFFFFF" textSize="11sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="jitm1" clickable="true" text="-1" textColor="#FFFFFF" textSize="11sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="jitval" text="' + cfg.click_jitter_px + '" textColor="#FFD54F" textSize="14sp" w="40" h="34" gravity="center"/>';
  x += '<text id="jitp1" clickable="true" text="+1" textColor="#FFFFFF" textSize="11sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="jitp5" clickable="true" text="+5" textColor="#FFFFFF" textSize="11sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '</horizontal>';

  // 点击间隔：-50 -10 值 +10 +50
  x += '<horizontal gravity="center_vertical" marginTop="2">';
  x += '<text text="间隔(ms)" textColor="#FFFFFF" textSize="12sp" w="78" h="34" gravity="center_vertical"/>';
  x += '<text id="intm50" clickable="true" text="-50" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="intm10" clickable="true" text="-10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="intval" text="' + cfg.click_interval_ms + '" textColor="#FFD54F" textSize="14sp" w="40" h="34" gravity="center"/>';
  x += '<text id="intp10" clickable="true" text="+10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="intp50" clickable="true" text="+50" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '</horizontal>';

  // 点击前等待：-100 -10 值 +10 +100
  x += '<horizontal gravity="center_vertical" marginTop="2">';
  x += '<text text="前等待(ms)" textColor="#FFFFFF" textSize="12sp" w="78" h="34" gravity="center_vertical"/>';
  x += '<text id="delm100" clickable="true" text="-100" textColor="#FFFFFF" textSize="9sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="delm10" clickable="true" text="-10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="delval" text="' + cfg.click_start_delay_ms + '" textColor="#FFD54F" textSize="14sp" w="40" h="34" gravity="center"/>';
  x += '<text id="delp10" clickable="true" text="+10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="delp100" clickable="true" text="+100" textColor="#FFFFFF" textSize="9sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '</horizontal>';

  // 按住时长：-10 -5 值 +5 +10
  x += '<horizontal gravity="center_vertical" marginTop="2">';
  x += '<text text="按住(ms)" textColor="#FFFFFF" textSize="12sp" w="78" h="34" gravity="center_vertical"/>';
  x += '<text id="prem10" clickable="true" text="-10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="prem5" clickable="true" text="-5" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="preval" text="' + cfg.click_press_ms + '" textColor="#FFD54F" textSize="14sp" w="40" h="34" gravity="center"/>';
  x += '<text id="prep5" clickable="true" text="+5" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '<text id="prep10" clickable="true" text="+10" textColor="#FFFFFF" textSize="10sp" w="26" h="34" gravity="center" bg="#37474F" marginLeft="2"/>';
  x += '</horizontal>';

  x += '<text id="startbtn" clickable="true" text="开始识别 / 执行点击" textColor="#FFFFFF" textSize="15sp" w="236" h="44" gravity="center" bg="#2E7D32" marginTop="8"/>';
  x += '<text id="hint" text="点开始后面板隐藏，点击阶段出现实时控制条" textColor="#90A4AE" textSize="10sp" marginTop="4"/>';
  x += '</vertical>';
  return x;
}

function buildPillXml() {
  return '<horizontal id="pillroot" bg="#E61B1B1B" padding="3">' +
    '<text id="pilltext" text="数织2.0 ▸" textColor="#FFFFFF" textSize="14sp" w="86" h="38" gravity="center" bg="#37474F"/>' +
    '</horizontal>';
}

function buildHudXml() {
  let x = "";
  // 注意：Auto.js 布局里的 w/h 单位是 dp（本机 320dpi 即 2 倍像素），
  // 这里按 210dp（720px 屏上 420px）设计，保证默认贴右上角时完整显示。
  x += '<vertical id="hudroot" w="210" bg="#E61B1B1B" padding="6">';
  x += '<horizontal gravity="center_vertical">';
  x += '<text text="数织2.0" textColor="#FFFFFF" textSize="12sp" w="54" h="28" gravity="center_vertical"/>';
  x += '<text id="hudstatus" text="准备中…" textColor="#FFD54F" textSize="11sp" w="144" h="28" gravity="center_vertical" singleLine="true"/>';
  x += '</horizontal>';
  x += '<horizontal gravity="center_vertical" marginTop="4">';
  x += '<text id="hudpause" clickable="true" text="暂停" textColor="#FFFFFF" textSize="11sp" w="44" h="34" gravity="center" bg="#37474F" marginLeft="0"/>';
  x += '<text id="hudstop" clickable="true" text="停止" textColor="#FFFFFF" textSize="11sp" w="40" h="34" gravity="center" bg="#B71C1C" marginLeft="4"/>';
  x += '<text id="hudfast" clickable="true" text="快-200" textColor="#FFFFFF" textSize="11sp" w="50" h="34" gravity="center" bg="#2E7D32" marginLeft="4"/>';
  x += '<text id="hudslow" clickable="true" text="慢+200" textColor="#FFFFFF" textSize="11sp" w="50" h="34" gravity="center" bg="#1565C0" marginLeft="4"/>';
  x += '</horizontal>';
  x += '</vertical>';
  return x;
}

function closePanelWindows() {
  if (winExpanded) {
    try { winExpanded.close(); } catch (e) {}
    winExpanded = null;
  }
  if (winPill) {
    try { winPill.close(); } catch (e) {}
    winPill = null;
  }
}

function closeHud() {
  if (winHud) {
    try { winHud.close(); } catch (e) {}
    winHud = null;
  }
}

function closeWindows() {
  closePanelWindows();
}

function closeAllWindows() {
  closeHud();
  closePanelWindows();
  try { floaty.closeAll(); } catch (e) {}
}

function attachDrag(view, win, onTap, xKey, yKey) {
  let downRawX = 0;
  let downRawY = 0;
  let origX = 0;
  let origY = 0;
  let moved = false;
  view.setOnTouchListener(function (v, event) {
    let action = event.getAction();
    if (action === 0) { // ACTION_DOWN
      downRawX = event.getRawX();
      downRawY = event.getRawY();
      origX = state[xKey];
      origY = state[yKey];
      moved = false;
      return true;
    }
    if (action === 2) { // ACTION_MOVE
      let dx = event.getRawX() - downRawX;
      let dy = event.getRawY() - downRawY;
      if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
      if (moved) {
        let maxX = (device.width || 720) - 50;
        let maxY = (device.height || 1280) - 40;
        state[xKey] = Math.max(0, Math.min(maxX, Math.round(origX + dx)));
        state[yKey] = Math.max(0, Math.min(maxY, Math.round(origY + dy)));
        try { win.setPosition(state[xKey], state[yKey]); } catch (e) {}
      }
      return true;
    }
    if (action === 1) { // ACTION_UP
      if (!moved && onTap) onTap();
      return true;
    }
    if (action === 3) return true; // ACTION_CANCEL
    return false;
  });
}

function bindStepper(btn, valueView, key, delta) {
  if (!btn) return;
  btn.setOnClickListener(function (v) {
    let min = LIMITS[key][0];
    let max = LIMITS[key][1];
    let next = Math.round(state.cfg[key] + delta);
    if (next < min) next = min;
    if (next > max) next = max;
    state.cfg[key] = next;
    if (valueView) valueView.setText(String(next));
  });
}

function writeControl() {
  if (!state.runToken) return;
  state.controlSeq++;
  let obj = {
    token: state.runToken,
    seq: state.controlSeq,
    paused: state.paused === true,
    stop: state.stopRequested === true,
    interval_ms: state.interval
  };
  try {
    writeText(CONTROL_PATH, JSON.stringify(obj));
  } catch (e) {
    log("写 2.0 控制文件失败: " + String(e && e.message ? e.message : e));
  }
}

function updateHudViews() {
  if (!winHud) return;
  try {
    let st = state.lastStatus || {};
    let clicked = 0;
    let total = 0;
    if (typeof st.clicked === "number") clicked = st.clicked;
    if (typeof st.total === "number") total = st.total;
    let prefix = "间隔 " + state.interval + (state.intervalJitter > 0 ? "±" + state.intervalJitter : "");
    if (state.stopRequested) {
      prefix = "正在停止…";
    } else if (state.paused) {
      prefix = "已暂停";
    }
    winHud.hudstatus.setText(prefix + " · 已点 " + clicked + "/" + total);
    winHud.hudpause.setText(state.paused ? "继续" : "暂停");
  } catch (e) {}
}

function adjustInterval(delta) {
  if (!state.running) return;
  let min = LIMITS.click_interval_ms[0];
  let max = LIMITS.click_interval_ms[1];
  let next = Math.round(state.interval + delta);
  if (next < min) next = min;
  if (next > max) next = max;
  state.interval = next;
  if (state.cfg) {
    state.cfg.click_interval_ms = next;
    try { saveConfig(state.cfg); } catch (e) {}
  }
  writeControl();
  updateHudViews();
}

function showHud() {
  if (winHud) {
    updateHudViews();
    return;
  }
  closePanelWindows();
  let w = floaty.rawWindow(buildHudXml());
  winHud = w;
  w.setTouchable(true);
  try {
    w.setPosition(state.hudX, state.hudY);
  } catch (e) {}
  attachDrag(w.hudroot, w, null, "hudX", "hudY");

  w.hudpause.setOnClickListener(function (v) {
    if (!state.running || state.stopRequested) return;
    state.paused = !state.paused;
    writeControl();
    updateHudViews();
  });

  w.hudstop.setOnClickListener(function (v) {
    if (!state.running) return;
    state.stopRequested = true;
    state.paused = false;
    state.stopPressedAt = new Date().getTime();
    writeControl();
    updateHudViews();
  });

  w.hudfast.setOnClickListener(function (v) {
    adjustInterval(-INTERVAL_STEP_MS);
  });

  w.hudslow.setOnClickListener(function (v) {
    adjustInterval(INTERVAL_STEP_MS);
  });

  updateHudViews();
}

function openExpanded() {
  closeHud();
  closePanelWindows();
  let cfg = state.cfg || readConfig();
  state.cfg = cfg;
  let w = floaty.rawWindow(buildExpandedXml(cfg, readStatusText()));
  winExpanded = w;
  w.setTouchable(true);
  w.setPosition(state.posX, state.posY);

  attachDrag(w.title, w, null, "posX", "posY");

  if (w.clickswitch) {
    w.clickswitch.setOnClickListener(function (v) {
      state.cfg.click_enabled = w.clickswitch.isChecked() === true;
    });
  }

  bindStepper(w.jitm5, w.jitval, "click_jitter_px", -5);
  bindStepper(w.jitm1, w.jitval, "click_jitter_px", -1);
  bindStepper(w.jitp1, w.jitval, "click_jitter_px", 1);
  bindStepper(w.jitp5, w.jitval, "click_jitter_px", 5);
  bindStepper(w.intm50, w.intval, "click_interval_ms", -50);
  bindStepper(w.intm10, w.intval, "click_interval_ms", -10);
  bindStepper(w.intp10, w.intval, "click_interval_ms", 10);
  bindStepper(w.intp50, w.intval, "click_interval_ms", 50);
  bindStepper(w.delm100, w.delval, "click_start_delay_ms", -100);
  bindStepper(w.delm10, w.delval, "click_start_delay_ms", -10);
  bindStepper(w.delp10, w.delval, "click_start_delay_ms", 10);
  bindStepper(w.delp100, w.delval, "click_start_delay_ms", 100);
  bindStepper(w.prem10, w.preval, "click_press_ms", -10);
  bindStepper(w.prem5, w.preval, "click_press_ms", -5);
  bindStepper(w.prep5, w.preval, "click_press_ms", 5);
  bindStepper(w.prep10, w.preval, "click_press_ms", 10);

  w.collapsebtn.setOnClickListener(function (view) {
    openPill();
  });

  w.closebtn.setOnClickListener(function (view) {
    closeAllWindows();
    exit();
  });

  w.startbtn.setOnClickListener(function (view) {
    onStartClick(w);
  });
}

function openPill() {
  closePanelWindows();
  let w = floaty.rawWindow(buildPillXml());
  winPill = w;
  w.setTouchable(true);
  w.setPosition(state.posX, state.posY);
  attachDrag(w.pillroot, w, function () {
    openExpanded();
  }, "posX", "posY");
}

function onStartClick(w) {
  // 以当前界面上的勾选状态和 state.cfg 数值为准。
  state.cfg.click_enabled = (w.clickswitch && w.clickswitch.isChecked() === true);
  let cfg = {
    click_enabled: state.cfg.click_enabled,
    click_jitter_px: state.cfg.click_jitter_px,
    click_interval_ms: state.cfg.click_interval_ms,
    click_interval_jitter_ms: state.cfg.click_interval_jitter_ms,
    click_start_delay_ms: state.cfg.click_start_delay_ms,
    click_press_ms: state.cfg.click_press_ms
  };
  let runner = findRunnerPath();
  if (!runner) {
    toast("找不到 shuzhi2.0_runner.js");
    return;
  }
  try {
    saveConfig(cfg);
  } catch (e) {
    toast("保存 2.0 配置失败: " + String(e && e.message ? e.message : e));
    return;
  }

  let token = "v2-" + new Date().getTime();
  state.runToken = token;
  state.running = true;
  state.paused = false;
  state.stopRequested = false;
  state.stopPressedAt = 0;
  state.controlSeq = 0;
  state.interval = cfg.click_interval_ms;
  state.intervalJitter = cfg.click_interval_jitter_ms;
  state.lastStatus = null;

  try {
    removeFile(CONTROL_PATH);
    removeFile(STATUS_PATH);
    removeFile(PANEL_FLAG_PATH);
    writeText(PANEL_FLAG_PATH, token);
    writeText(CONTROL_PATH, JSON.stringify({
      token: token,
      seq: 0,
      paused: false,
      stop: false,
      interval_ms: state.interval
    }));
    writeText(STATUS_PATH, JSON.stringify({
      token: token,
      phase: "starting",
      clicked: 0,
      total: 0,
      interval_ms: state.interval
    }));
  } catch (e) {
    state.running = false;
    toast("写入 2.0 运行状态失败: " + String(e && e.message ? e.message : e));
    return;
  }

  // 先彻底关闭悬浮窗（避免截屏被遮挡），延迟后再启动 runner（不能在 UI 回调里 sleep）。
  closeAllWindows();
  setTimeout(function () {
    let launchErr = null;
    try {
      engines.execScriptFile(runner);
    } catch (e) {
      launchErr = e;
    }
    if (launchErr) {
      state.running = false;
      try { removeFile(PANEL_FLAG_PATH); } catch (ignore) {}
      try { removeFile(CONTROL_PATH); } catch (ignore) {}
      toast("启动 shuzhi2.0_runner.js 失败: " + String(launchErr && launchErr.message ? launchErr.message : launchErr));
      openExpanded();
    }
  }, 450);
}

function finishRun(st) {
  if (!state.running) return;
  state.running = false;
  state.paused = false;
  state.stopRequested = false;
  state.stopPressedAt = 0;
  closeHud();
  if (st && st.summary_text) {
    state.lastResultText = st.summary_text;
  }
  try { removeFile(PANEL_FLAG_PATH); } catch (e) {}
  openExpanded();
}

function monitorRun() {
  if (!state.running) return;
  let st = readV2Status();
  if (st && st.token === state.runToken) {
    state.lastStatus = st;
    let phase = st.phase || "";
    if (phase === "clicking" || phase === "paused" || phase === "stopping") {
      if (!winHud) {
        showHud();
      } else {
        updateHudViews();
      }
    } else if (phase === "done" || phase === "error") {
      finishRun(st);
      return;
    }
  }
  // 停止兜底：点了停止但执行脚本长时间没有回执，避免小控制条永远卡在屏幕上。
  if (state.stopRequested && state.stopPressedAt > 0 &&
      (new Date().getTime() - state.stopPressedAt) > 2500) {
    let st2 = state.lastStatus || {};
    if (!st2.summary_text) st2.summary_text = "已请求停止（未收到执行脚本回执）";
    finishRun(st2);
  }
}

// ---------- 启动悬浮控制台 ----------
state.cfg = readConfig();
let screenW = 720;
try { if (device.width) screenW = device.width; } catch (e) {}
let screenH = 1280;
try { if (device.height) screenH = device.height; } catch (e) {}
let screenDensity = 2;
try {
  let dm = context.getResources().getDisplayMetrics();
  if (dm && dm.density) screenDensity = dm.density;
} catch (e) {}
// 布局单位是 dp；主面板宽 252dp、控制条宽 210dp，换算成像素后贴右边缘并留 8px。
state.posX = Math.max(0, Math.round(screenW - 252 * screenDensity - 8));
state.posY = 140;
state.hudX = Math.max(0, Math.round(screenW - 210 * screenDensity - 8));
state.hudY = 140;
openExpanded();

// 保持脚本运行以接收悬浮窗点击事件并监控点击阶段。
setInterval(monitorRun, 150);
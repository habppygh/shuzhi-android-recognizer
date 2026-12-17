/**
 * 数织悬浮控制台（Auto.js 6）
 *
 * 用法：
 *   1. 在 Auto.js 里运行本脚本一次（/sdcard/脚本/数织控制台.js 或 /sdcard/autojs6/control_panel.js）。
 *   2. 屏幕出现“数织控制台”悬浮窗；切到游戏关卡画面，悬浮窗仍在最上层。
 *   3. 用每行的 -/+ 按钮调参数（不需要弹键盘），点“开始识别 / 执行点击”。
 *      面板会先自动关闭（避免截屏被面板挡住），再启动 /sdcard/autojs6/recognize_client.js
 *      完成识别→求解→坐标→点击；结束后面板自动回来并显示结果。
 *   4. 拖标题栏可移动；点“收起”缩成小条；点小条重新展开；点“×”关闭控制台。
 *
 * 参数保存在 /sdcard/Download/shuzhi/config/click_config.json，由 recognize_client.js 启动时读取。
 * 悬浮窗在 Auto.js 里默认不能弹软键盘，所以这里用按钮步进调参，避免键盘问题。
 */

let CONFIG_PATH = "/sdcard/Download/shuzhi/config/click_config.json";
let PANEL_FLAG_PATH = "/sdcard/Download/shuzhi/config/from_panel.flag";
let RECOGNIZER_PATH = "/sdcard/autojs6/recognize_client.js";
let RESULT_PATH = "/sdcard/Download/shuzhi/out/autojs_test_result.json";

// 没有保存过配置时的默认值（对应用户当前常用参数）。
let DEFAULTS = {
  click_enabled: true,
  click_jitter_px: 3,
  click_interval_ms: 100,
  click_start_delay_ms: 100,
  click_press_ms: 30
};

let LIMITS = {
  click_jitter_px: [0, 50],
  click_interval_ms: [0, 10000],
  click_start_delay_ms: [0, 30000],
  click_press_ms: [5, 2000]
};

let state = {
  cfg: null,
  posX: 212,
  posY: 140
};
let winExpanded = null;
let winPill = null;

function exists(path) {
  return new java.io.File(path).exists();
}

function removeFile(path) {
  let f = new java.io.File(path);
  if (f.exists()) f.delete();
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
  if (n < min) return min;
  if (n > max) return max;
  return n;
}

function readConfig() {
  let cfg = {
    click_enabled: DEFAULTS.click_enabled,
    click_jitter_px: DEFAULTS.click_jitter_px,
    click_interval_ms: DEFAULTS.click_interval_ms,
    click_start_delay_ms: DEFAULTS.click_start_delay_ms,
    click_press_ms: DEFAULTS.click_press_ms
  };
  try {
    if (exists(CONFIG_PATH)) {
      let j = JSON.parse(files.read(CONFIG_PATH));
      if (j && typeof j === "object") {
        if (typeof j.click_enabled === "boolean") cfg.click_enabled = j.click_enabled;
        cfg.click_jitter_px = toIntInRange(j.click_jitter_px, LIMITS.click_jitter_px[0], LIMITS.click_jitter_px[1], cfg.click_jitter_px);
        cfg.click_interval_ms = toIntInRange(j.click_interval_ms, LIMITS.click_interval_ms[0], LIMITS.click_interval_ms[1], cfg.click_interval_ms);
        cfg.click_start_delay_ms = toIntInRange(j.click_start_delay_ms, LIMITS.click_start_delay_ms[0], LIMITS.click_start_delay_ms[1], cfg.click_start_delay_ms);
        cfg.click_press_ms = toIntInRange(j.click_press_ms, LIMITS.click_press_ms[0], LIMITS.click_press_ms[1], cfg.click_press_ms);
      }
    }
  } catch (e) {
    log("读取控制台配置失败，使用默认值: " + String(e && e.message ? e.message : e));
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

function readStatusText() {
  try {
    if (!exists(RESULT_PATH)) return "上次: 暂无记录";
    let j = JSON.parse(files.read(RESULT_PATH));
    if (!j || !j.status) return "上次: 暂无记录";
    if (j.status === "success") {
      let solver = (j.solver && j.solver.status) ? j.solver.status : "-";
      let clickText = "点击未启用";
      if (j.click) {
        if (j.click.enabled === false) {
          clickText = "点击未启用";
        } else if (j.click.executed) {
          clickText = "已点 " + j.click.clicked + "/" + j.click.total;
        } else if (j.click.aborted) {
          clickText = "点击中止";
        } else {
          clickText = "未点击";
        }
      }
      return "上次: success N=" + j.board_size + " " + solver + " " + clickText;
    }
    let err = j.error ? " " + String(j.error) : "";
    return ("上次: " + j.status + err);
  } catch (e) {
    return "上次: 读取结果失败";
  }
}

function buildExpandedXml(cfg, statusText) {
  let x = "";
  x += '<vertical id="panelroot" w="252" bg="#E61B1B1B" padding="8">';
  x += '<horizontal gravity="center_vertical">';
  x += '<text id="title" text="≡ 数织控制台" textColor="#FFFFFF" textSize="15sp" w="138" h="34" gravity="center_vertical"/>';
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
  x += '<text id="hint" text="点开始后面板先隐藏再截屏，结束后自动回来" textColor="#90A4AE" textSize="10sp" marginTop="4"/>';
  x += '</vertical>';
  return x;
}

function buildPillXml() {
  return '<horizontal id="pillroot" bg="#E61B1B1B" padding="3">' +
    '<text id="pilltext" text="数织 ▸" textColor="#FFFFFF" textSize="14sp" w="76" h="38" gravity="center" bg="#37474F"/>' +
    '</horizontal>';
}

function closeWindows() {
  if (winExpanded) {
    try { winExpanded.close(); } catch (e) {}
    winExpanded = null;
  }
  if (winPill) {
    try { winPill.close(); } catch (e) {}
    winPill = null;
  }
  try { floaty.closeAll(); } catch (e) {}
}

function attachDrag(view, win, onTap) {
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
      origX = state.posX;
      origY = state.posY;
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
        state.posX = Math.max(0, Math.min(maxX, Math.round(origX + dx)));
        state.posY = Math.max(0, Math.min(maxY, Math.round(origY + dy)));
        try { win.setPosition(state.posX, state.posY); } catch (e) {}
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

function openExpanded() {
  closeWindows();
  let cfg = state.cfg || readConfig();
  state.cfg = cfg;
  let w = floaty.rawWindow(buildExpandedXml(cfg, readStatusText()));
  winExpanded = w;
  w.setTouchable(true);
  w.setPosition(state.posX, state.posY);

  attachDrag(w.title, w, null);

  // 勾选框：点按下后把状态写到 state.cfg（开始执行时还会再读一次当前勾选状态）。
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
    closeWindows();
    exit();
  });

  w.startbtn.setOnClickListener(function (view) {
    onStartClick(w);
  });
}

function openPill() {
  closeWindows();
  let w = floaty.rawWindow(buildPillXml());
  winPill = w;
  w.setTouchable(true);
  w.setPosition(state.posX, state.posY);
  attachDrag(w.pillroot, w, function () {
    openExpanded();
  });
}

function onStartClick(w) {
  // 以当前界面上的勾选状态和 state.cfg 数值为准。
  state.cfg.click_enabled = (w.clickswitch && w.clickswitch.isChecked() === true);
  let cfg = {
    click_enabled: state.cfg.click_enabled,
    click_jitter_px: state.cfg.click_jitter_px,
    click_interval_ms: state.cfg.click_interval_ms,
    click_start_delay_ms: state.cfg.click_start_delay_ms,
    click_press_ms: state.cfg.click_press_ms
  };
  try {
    saveConfig(cfg);
    removeFile(PANEL_FLAG_PATH);
    writeText(PANEL_FLAG_PATH, "1");
  } catch (e) {
    toast("保存配置失败: " + String(e && e.message ? e.message : e));
    return;
  }
  if (!exists(RECOGNIZER_PATH)) {
    toast("找不到脚本: " + RECOGNIZER_PATH);
    return;
  }

  // 先彻底关闭悬浮窗，等 450ms 确认它已从屏幕上消失，再启动识别脚本（不能在这里 sleep：点击回调在 UI 线程）。
  closeWindows();
  setTimeout(function () {
    let launchErr = null;
    try {
      engines.execScriptFile(RECOGNIZER_PATH);
    } catch (e) {
      launchErr = e;
    }
    if (launchErr) {
      try { removeFile(PANEL_FLAG_PATH); } catch (ignore) {}
      toast("启动识别脚本失败: " + String(launchErr && launchErr.message ? launchErr.message : launchErr));
      openExpanded();
      return;
    }
    exit();
  }, 450);
}

// ---------- 启动悬浮控制台 ----------
state.cfg = readConfig();
let screenW = 720;
try { if (device.width) screenW = device.width; } catch (e) {}
state.posX = Math.max(0, Math.round(screenW - 512));
state.posY = 140;
openExpanded();

// 保持脚本运行以接收悬浮窗点击事件（点“×”或启动识别脚本后会 exit）。
setInterval(function () {}, 1000);
// 验证 recognize_client.js 的悬浮窗配置加载逻辑（纯 Node，mock 文件系统，不触碰设备）。
const fs = require("fs");
const path = require("path");
const repo = path.resolve(__dirname, "..");
const src = fs.readFileSync(path.join(repo, "autojs6", "recognize_client.js"), "utf8");
const start = src.indexOf("function clampInt");
const endMarker = src.indexOf("可选：由 Auto.js 自己截屏保存为 PNG");
if (start < 0 || endMarker < 0) throw new Error("config loader markers not found");
const end = src.lastIndexOf("/**", endMarker);
if (end <= start) throw new Error("config loader end not found");
const loaderSrc = src.slice(start, end);
const CONFIG = "/sdcard/Download/shuzhi/config/click_config.json";
const FLAG = "/sdcard/Download/shuzhi/config/from_panel.flag";
const EFFECTIVE = "/sdcard/Download/shuzhi/out/last_effective_config.json";

function assert(cond, msg) {
  if (!cond) throw new Error("ASSERT FAILED: " + msg);
}

function runCase(opts) {
  const o = opts || {};
  const files = Object.assign({}, o.files || {});
  const logs = [];
  const writes = {};
  const removed = [];
  const body = [
    "let CLICK_ENABLED = true;",
    "let CLICK_JITTER_PX = 3;",
    "let CLICK_INTERVAL_MS = 300;",
    "let CLICK_START_DELAY_MS = 1500;",
    "let CLICK_PRESS_MS = 30;",
    "let START_DELAY_MS = 3000;",
    "let CONFIG_PATH = '/sdcard/Download/shuzhi/config/click_config.json';",
    "let PANEL_FLAG_PATH = '/sdcard/Download/shuzhi/config/from_panel.flag';",
    "let PANEL_SCRIPT_PATH = '/sdcard/autojs6/control_panel.js';",
    "let OUT_DIR = '/sdcard/Download/shuzhi/out';",
    "let launchedFromPanel = false;",
    loaderSrc,
    "return { CLICK_ENABLED: CLICK_ENABLED, CLICK_JITTER_PX: CLICK_JITTER_PX, CLICK_INTERVAL_MS: CLICK_INTERVAL_MS, CLICK_START_DELAY_MS: CLICK_START_DELAY_MS, CLICK_PRESS_MS: CLICK_PRESS_MS, START_DELAY_MS: START_DELAY_MS, launchedFromPanel: launchedFromPanel, clickConfigLoaded: clickConfigLoaded };"
  ].join("\n");
  const fn = new Function("LOAD_CONFIG_FILE", "fileExists", "removeIfExists", "readText", "writeText", "ensureDir", "log", body);
  const res = fn(
    o.load !== false,
    function (p) { return Object.prototype.hasOwnProperty.call(files, p); },
    function (p) { delete files[p]; removed.push(p); },
    function (p) { if (!Object.prototype.hasOwnProperty.call(files, p)) throw new Error("no file " + p); return files[p]; },
    function (p, t) { writes[p] = t; },
    function (p) {},
    function (m) { logs.push(String(m)); }
  );
  return { res: res, logs: logs, writes: writes, removed: removed, filesLeft: files };
}

// 1) 不存在的配置/标记：全部默认值
let r = runCase({});
assert(r.res.CLICK_ENABLED === true && r.res.CLICK_JITTER_PX === 3 && r.res.CLICK_INTERVAL_MS === 300, "defaults jitter/interval");
assert(r.res.CLICK_START_DELAY_MS === 1500 && r.res.CLICK_PRESS_MS === 30 && r.res.START_DELAY_MS === 3000, "defaults start/press/delay");
assert(r.res.launchedFromPanel === false && r.res.clickConfigLoaded === false, "defaults flags");
assert(r.writes[EFFECTIVE], "effective config written");
let eff = JSON.parse(r.writes[EFFECTIVE]);
assert(eff.config_loaded === false && eff.click_enabled === true && eff.click_interval_ms === 300 && eff.start_delay_ms === 3000, "effective defaults");
console.log("PASS defaults: click=true jitter=3 interval=300 startDelay=1500 press=30 start_delay_ms=3000");

// 2) 悬浮窗保存的配置 + 启动标记：覆盖参数、跳过切屏等待、消费标记
const validCfg = { click_enabled: false, click_jitter_px: 9, click_interval_ms: 160, click_start_delay_ms: 200, click_press_ms: 35 };
r = runCase({ files: { [CONFIG]: JSON.stringify(validCfg), [FLAG]: "1" } });
assert(r.res.CLICK_ENABLED === false && r.res.CLICK_JITTER_PX === 9 && r.res.CLICK_INTERVAL_MS === 160, "valid config override a");
assert(r.res.CLICK_START_DELAY_MS === 200 && r.res.CLICK_PRESS_MS === 35 && r.res.START_DELAY_MS === 0, "valid config override b");
assert(r.res.launchedFromPanel === true && r.res.clickConfigLoaded === true, "panel launch flags");
assert(r.removed.indexOf(FLAG) >= 0 && !Object.prototype.hasOwnProperty.call(r.filesLeft, FLAG), "flag consumed");
eff = JSON.parse(r.writes[EFFECTIVE]);
assert(eff.launched_from_panel === true && eff.config_loaded === true && eff.start_delay_ms === 0 && eff.click_enabled === false, "effective panel values");
assert(r.logs.some(function (l) { return l.indexOf("已加载悬浮窗配置") >= 0; }), "loaded log");
console.log("PASS panel config override: click=false jitter=9 interval=160 startDelay=200 press=35 start_delay_ms=0 (flag consumed)");

// 3) 越界/类型错误：按范围截断，非布尔 click_enabled 忽略
r = runCase({ files: { [CONFIG]: JSON.stringify({ click_enabled: "yes", click_jitter_px: -5, click_interval_ms: 999999, click_start_delay_ms: -1, click_press_ms: 0 }) } });
assert(r.res.CLICK_ENABLED === true, "non-boolean click_enabled ignored");
assert(r.res.CLICK_JITTER_PX === 0, "jitter clamped to 0");
assert(r.res.CLICK_INTERVAL_MS === 10000, "interval clamped to 10000");
assert(r.res.CLICK_START_DELAY_MS === 0, "start delay clamped to 0");
assert(r.res.CLICK_PRESS_MS === 1, "press clamped to 1");
console.log("PASS clamp/invalid types: jitter=0 interval=10000 startDelay=0 press=1 click_enabled stays true");

// 4) JSON 损坏：回退默认值并记日志，不抛异常
r = runCase({ files: { [CONFIG]: "{bad json" } });
assert(r.res.CLICK_ENABLED === true && r.res.CLICK_JITTER_PX === 3 && r.res.CLICK_INTERVAL_MS === 300, "bad json fallback");
assert(r.res.CLICK_START_DELAY_MS === 1500 && r.res.CLICK_PRESS_MS === 30 && r.res.clickConfigLoaded === false, "bad json fallback b");
assert(r.logs.some(function (l) { return l.indexOf("加载悬浮窗配置失败") >= 0; }), "bad json log");
console.log("PASS bad JSON: fallback to defaults and logged");

// 5) 部分字段：只覆盖存在的字段
r = runCase({ files: { [CONFIG]: JSON.stringify({ click_interval_ms: 123, click_press_ms: 45 }) } });
assert(r.res.CLICK_INTERVAL_MS === 123 && r.res.CLICK_PRESS_MS === 45, "partial override applied");
assert(r.res.CLICK_ENABLED === true && r.res.CLICK_JITTER_PX === 3 && r.res.CLICK_START_DELAY_MS === 1500, "partial defaults kept");
console.log("PASS partial config: interval=123 press=45, other defaults kept");

// 6) LOAD_CONFIG_FILE=false（固定图回归测试副本）：绝不读取配置，也不消费标记
r = runCase({ load: false, files: { [CONFIG]: JSON.stringify(validCfg), [FLAG]: "1" } });
assert(r.res.CLICK_ENABLED === true && r.res.CLICK_JITTER_PX === 3 && r.res.CLICK_INTERVAL_MS === 300, "load disabled uses defaults");
assert(r.res.CLICK_START_DELAY_MS === 1500 && r.res.START_DELAY_MS === 3000 && r.res.launchedFromPanel === false, "load disabled keeps start delays");
assert(Object.prototype.hasOwnProperty.call(r.filesLeft, FLAG), "load disabled does not consume flag");
assert(Object.keys(r.writes).length === 0, "load disabled writes nothing");
console.log("PASS LOAD_CONFIG_FILE=false: ignores panel config/flag (safe for fixed-image regression)");
console.log("ALL PANEL CONFIG TESTS PASSED");
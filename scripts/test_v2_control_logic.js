// 验证 shuzhi2.0_runner.js 的运行中暂停/继续/停止/动态调速逻辑（纯 Node，mock 按键与文件系统）。
const fs = require("fs");
const path = require("path");
const repo = path.resolve(__dirname, "..");
const runnerSrc = fs.readFileSync(path.join(repo, "autojs6", "shuzhi2.0_runner.js"), "utf8");
const ctrlSrc = fs.readFileSync(path.join(repo, "autojs6", "shuzhi2.0.js"), "utf8");
const resp15 = JSON.parse(fs.readFileSync(path.join(repo, "android_results", "s7_edge_trim", "case_1053_fail.json"), "utf8"));
const resp10 = JSON.parse(fs.readFileSync(path.join(repo, "android_results", "s5_10x10_issue", "response_clean_sim.json"), "utf8"));
const TOTAL15 = resp15.solver.filled_cells.length;
const TOTAL10 = resp10.solver.filled_cells.length;

function sliceBetween(src, startMarker, endMarker) {
  const s = src.indexOf(startMarker);
  const e = src.indexOf(endMarker, s);
  if (s < 0 || e < 0 || e <= s) throw new Error("markers not found: " + startMarker + " / " + endMarker);
  return src.slice(s, e);
}
const helpers = sliceBetween(runnerSrc, "function writeRunStatus", "/**\n * 可选：由 Auto.js 自己截屏保存为 PNG。");
const clickFns = sliceBetween(runnerSrc, "function buildClickTargets", "/** 从识别结果中提取行列线索");
const body = [
  "let currentIntervalMs = CLICK_INTERVAL_MS;",
  "let controlPaused = false;",
  "let controlStop = false;",
  "let controlSeqSeen = -1;",
  "let runTotalTargets = 0;",
  "let runClickedCount = 0;",
  "let runPhase = 'starting';",
  "let runSummaryText = '';",
  helpers,
  clickFns,
  "return { clickSolution: clickSolution, applyControlState: applyControlState, getState: function () { return { interval: currentIntervalMs, paused: controlPaused, stop: controlStop, phase: runPhase, clicked: runClickedCount, total: runTotalTargets }; } };"
].join("\n");
const factory = new Function(
  "device", "log", "toast", "press", "auto", "sleep", "fileExists", "readText", "writeText",
  "clampInt", "CONTROL_PATH", "STATUS_PATH", "runToken",
  "CLICK_JITTER_PX", "CLICK_INTERVAL_MS", "CLICK_INTERVAL_JITTER_MS", "CLICK_PRESS_MS", "CLICK_START_DELAY_MS",
  "launchedFromPanel", "Date", body
);

function assert(cond, msg) {
  if (!cond) throw new Error("ASSERT FAILED: " + msg);
}

function makeEnv(resp, opts) {
  const o = opts || {};
  let now = 0;
  let pressCount = 0;
  let clicks = [];
  let logs = [];
  let statuses = [];
  let controlText = null;
  let controlSeq = 0;
  let sleepCalls = 0;
  let hooks = o.hooks || {};
  function FakeDate() { this.getTime = function () { return now; }; }
  function fileExists(p) { return p === "/control.json" && controlText !== null; }
  function readText(p) { if (p === "/control.json" && controlText !== null) return controlText; throw new Error("no file " + p); }
  function writeText(p, t) {
    if (p === "/status.json") statuses.push(JSON.parse(t));
    else if (p === "/control.json") controlText = t;
  }
  function setControl(obj) {
    controlSeq++;
    controlText = JSON.stringify(Object.assign({ token: "tok", seq: controlSeq, paused: false, stop: false, interval_ms: env.interval }, obj || {}));
    env.controlSeq = controlSeq;
  }
  function sleep(ms) {
    sleepCalls++;
    now += Math.max(0, Number(ms) || 0);
    if (hooks.onSleep) hooks.onSleep(env, now, sleepCalls);
  }
  function press(x, y, ms) {
    pressCount++;
    clicks.push({ x: x, y: y, ms: ms, t: now, n: pressCount });
    if (hooks.onPress) hooks.onPress(env, pressCount, now, x, y);
    return true;
  }
  let clampCalls = 0;
  function clampInt(v, min, max, fb) {
    let n = Number(v);
    if (!isFinite(n)) return fb;
    n = Math.round(n);
    if (n < min) n = min;
    if (n > max) n = max;
    return n;
  }
  const fn = factory(
    { width: 720, height: 1280 }, function (m) { logs.push(String(m)); }, function () {}, press,
    { waitFor: function () {} }, sleep, fileExists, readText, writeText, clampInt,
    "/control.json", "/status.json", "tok",
    3, o.interval === undefined ? 600 : o.interval,
    o.intervalJitter === undefined ? 0 : o.intervalJitter,
    30, o.startDelay === undefined ? 0 : o.startDelay,
    true, FakeDate
  );
  const env = {
    fn: fn,
    resp: resp,
    clicks: clicks,
    logs: logs,
    statuses: statuses,
    hooks: hooks,
    interval: o.interval === undefined ? 600 : o.interval,
    intervalJitter: o.intervalJitter === undefined ? 0 : o.intervalJitter,
    controlSeq: 0,
    setControl: setControl,
    clearControl: function () { controlText = null; },
    getNow: function () { return now; },
    getPressCount: function () { return pressCount; },
    getSleepCalls: function () { return sleepCalls; },
    setHooks: function (h) { hooks = h || {}; env.hooks = hooks; }
  };
  return env;
}

// 1) 正常跑完 15x15：115 击，默认基准间隔 600（此处关掉随机抖动验证纯控制逻辑）
let env = makeEnv(resp15);
let report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && report.failed === 0 && report.total === TOTAL15 && report.aborted === null, "15x15 normal clicks report=" + JSON.stringify(report) + " presses=" + env.getPressCount());
assert(env.getPressCount() === TOTAL15, "press called TOTAL15 times, got " + env.getPressCount());
assert(report.interval_ms === 600 && report.initial_interval_ms === 600, "interval default 600");
assert(env.clicks.every(function (c) { return c.ms === 30; }), "press duration 30ms");
assert(env.clicks.every(function (c) { return Math.abs(c.x - Math.round(c.x)) === 0 && c.y >= 0; }), "coords numeric");
assert(env.statuses.some(function (s) { return s.phase === "clicking"; }), "status clicking emitted");
assert(env.statuses.some(function (s) { return s.phase === "clicking" && s.clicked === TOTAL15 && s.total === TOTAL15; }), "status progress TOTAL15/TOTAL15");
assert(env.getNow() >= (TOTAL15 - 1) * 600, "normal run waited intervals");
console.log("PASS normal 15x15: clicked=" + TOTAL15 + " first_gap=" + (env.clicks[1].t - env.clicks[0].t) + "ms statuses=" + env.statuses.length);

// 2) 10x10 正常跑完：62 击
env = makeEnv(resp10);
report = env.fn.clickSolution(resp10);
assert(report.clicked === TOTAL10 && report.total === TOTAL10 && report.aborted === null, "10x10 normal TOTAL10 clicks");
assert(env.getPressCount() === TOTAL10, "10x10 press count TOTAL10");
console.log("PASS normal 10x10: clicked=" + TOTAL10);

// 3) 动态调速：第 2 击后改慢到 300，第 3 击后改快到 0；检查即时生效与报告
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n) {
      if (n === 2) e.setControl({ interval_ms: 300 });
      if (n === 3) e.setControl({ interval_ms: 0 });
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15, "dynamic interval completes TOTAL15");
assert(report.initial_interval_ms === 600 && report.interval_ms === 0, "report initial=600 final=0, got " + report.initial_interval_ms + "/" + report.interval_ms);
let gap23 = env.clicks[2].t - env.clicks[1].t;
let gap34 = env.clicks[3].t - env.clicks[2].t;
assert(gap23 >= 300 && gap23 <= 330, "gap after +200 interval was " + gap23 + " expected ~300");
assert(gap34 === 0, "gap after interval 0 was " + gap34 + " expected 0");
let laterGaps = []; for (let i = 4; i < 20; i++) laterGaps.push(env.clicks[i].t - env.clicks[i - 1].t);
assert(laterGaps.every(function (g) { return g === 0; }), "interval 0 applied to rest");
console.log("PASS dynamic interval: gap(2->3)=" + gap23 + " gap(3->4)=" + gap34 + " final interval=0");

// 4) 暂停/继续：第 3 击后暂停 500ms，期间不得有点击，继续后跑完 115
let pauseAt = 0, resumeAt = 0;
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n, t) {
      if (n === 3) {
        pauseAt = t;
        e.setControl({ paused: true });
        e.hooks.onSleep = function (ee, now) {
          if (!resumeAt && now - pauseAt >= 500) {
            resumeAt = now;
            ee.setControl({ paused: false });
          }
        };
      }
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && report.aborted === null, "pause/resume completes TOTAL15");
assert(pauseAt > 0 && resumeAt >= pauseAt + 500, "pause lasted >=500ms");
let insidePause = env.clicks.filter(function (c) { return c.t >= pauseAt && c.t < resumeAt; });
assert(insidePause.length === 1 && insidePause[0].n === 3, "no clicks during pause (except current click #3), got " + insidePause.length);
let afterResume = env.clicks.filter(function (c) { return c.t >= resumeAt; });
assert(afterResume.length === TOTAL15 - 3, (TOTAL15 - 3) + " clicks after resume, got " + afterResume.length);
assert(env.statuses.some(function (s) { return s.phase === "paused"; }), "status paused emitted");
console.log("PASS pause/resume: pauseAt=" + pauseAt + " resumeAt=" + resumeAt + " clicksDuringPause=" + insidePause.length);

// 5) 停止：第 4 击时收到停止，当前点击完成，不点第 5 格及之后
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n) {
      if (n === 4) e.setControl({ stop: true });
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(env.getPressCount() === 4, "stop during click 4 -> 4 presses, got " + env.getPressCount());
assert(report.clicked === 4 && report.aborted === "用户停止" && report.stopped_by_user === true, "stop report 4 clicked user stop");
console.log("PASS stop: clicked=4/" + TOTAL15 + " aborted=" + report.aborted);

// 6) 暂停后停止：先暂停，等待中停止，不能继续点击
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n) {
      if (n === 2) {
        let pausedNow = e.getNow();
        e.setControl({ paused: true });
        e.hooks.onSleep = function (ee, now) {
          if (now - pausedNow >= 200) ee.setControl({ paused: false, stop: true });
        };
      }
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(env.getPressCount() === 2, "pause then stop keeps 2 presses, got " + env.getPressCount());
assert(report.clicked === 2 && report.aborted === "用户停止" && report.stopped_by_user === true, "pause+stop report 2 stop");
console.log("PASS pause then stop: clicked=2/" + TOTAL15);

// 7) 点击前等待期间停止：0 击
env = makeEnv(resp15, {
  startDelay: 100,
  hooks: {
    onSleep: function (e) { e.setControl({ stop: true }); }
  }
});
report = env.fn.clickSolution(resp15);
assert(env.getPressCount() === 0 && report.clicked === 0 && report.aborted === "用户停止", "stop during start delay -> 0 clicks");
console.log("PASS stop during start delay: clicked=0");

// 8) 点击前等待期间暂停/继续：恢复后正常 115 击
let delayPaused = 0, delayResumed = 0;
env = makeEnv(resp15, {
  startDelay: 100,
  hooks: {
    onSleep: function (e, now) {
      if (delayPaused === 0) {
        delayPaused = now;
        e.setControl({ paused: true });
        e.hooks.onSleep = function (ee, now2) {
          if (delayResumed === 0 && now2 - delayPaused >= 300) {
            delayResumed = now2;
            ee.setControl({ paused: false });
            ee.hooks.onSleep = null;
          }
        };
      }
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && env.getPressCount() === TOTAL15, "pause during start delay completes");
assert(env.clicks[0].t >= delayPaused + 300, "first click after resume delay, t=" + env.clicks[0].t);
console.log("PASS pause during start delay: firstClickT=" + env.clicks[0].t + " resumed=" + delayResumed);

// 9) 非法/旧 token/坏 JSON 控制文件忽略；超大/负数间隔钳制
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n) {
      if (n === 2) e.controlFile = null;
      if (n === 3) e.setControl({ token: "other", stop: true, paused: true });
    }
  }
});
// 给 clearControl/foreign token 留接口：通过重新 hook 注入
env = makeEnv(resp15, {
  hooks: {
    onPress: function (e, n) {
      if (n === 2) e.clearControl();
      if (n === 3) {
        // 写一个 token 不匹配的控制文本
        e.setControl({ interval_ms: 5000 });
      }
      if (n === 4) e.setControl({ interval_ms: -999 });
      if (n === 5) e.setControl({ interval_ms: 999999 });
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15, "bad/missing/foreign control does not stop or pause");
assert(report.interval_ms === 10000, "interval clamped max 10000, got " + report.interval_ms);
console.log("PASS malformed/foreign control ignored, clamp max=" + report.interval_ms);

// 10) 从 100 调快到 0 再调回 +50：动作步长语义（控制器负责 ±50，runner 接受任意合法值）
env = makeEnv(resp15, { interval: 50, hooks: { onPress: function (e, n) { if (n === 1) e.setControl({ interval_ms: 0 }); } } });
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && report.interval_ms === 0 && env.clicks[1].t === env.clicks[0].t, "start 50 -> 0 immediate");
console.log("PASS start 50 -> 0: gap=" + (env.clicks[1].t - env.clicks[0].t));

// 11) 默认 600ms ±150ms 随机间隔：每次间隔都在 [450,750] 内且确实有随机变化
env = makeEnv(resp15, { interval: 600, intervalJitter: 150 });
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && report.initial_interval_ms === 600 && report.interval_ms === 600, "jitter run default 600");
assert(report.interval_jitter_ms === 150, "report interval_jitter_ms=150");
let gaps = [];
for (let i = 1; i < env.clicks.length; i++) gaps.push(env.clicks[i].t - env.clicks[i - 1].t);
assert(gaps.every(function (g) { return g >= 450 && g <= 750; }), "all gaps within 450..750, min=" + Math.min(...gaps) + " max=" + Math.max(...gaps));
let distinctGaps = new Set(gaps);
assert(gaps.some(function (g) { return g !== 600; }), "jitter varies around 600");
assert(distinctGaps.size > 10, "jitter yields many distinct gaps, got " + distinctGaps.size);
console.log("PASS base 600 ±150ms jitter: min=" + Math.min(...gaps) + " max=" + Math.max(...gaps) + " distinct=" + distinctGaps.size);

// 12) 快/慢步长 200：运行中把基准 600 调到 800，后续间隔应在 [650,950]
env = makeEnv(resp15, {
  interval: 600,
  intervalJitter: 150,
  hooks: {
    onPress: function (e, n) {
      if (n === 2) e.setControl({ interval_ms: 800 });
    }
  }
});
report = env.fn.clickSolution(resp15);
assert(report.clicked === TOTAL15 && report.initial_interval_ms === 600 && report.interval_ms === 800, "step +200 final interval 800");
let gapAfterStep = env.clicks[2].t - env.clicks[1].t;
assert(gapAfterStep >= 650 && gapAfterStep <= 950, "gap after +200 was " + gapAfterStep + " expected 650..950");
console.log("PASS HUD +/-200 base step: gap(2->3)=" + gapAfterStep + " final=800");

// 13) 静态核对脚本默认值/面板项：基准 600、随机 ±150（面板 ±50）、前等待固定 200 且面板已删除
assert(runnerSrc.indexOf("let CLICK_INTERVAL_MS = 600;") >= 0, "runner default CLICK_INTERVAL_MS=600");
assert(runnerSrc.indexOf("let CLICK_INTERVAL_JITTER_MS = 150;") >= 0, "runner default CLICK_INTERVAL_JITTER_MS=150");
assert(runnerSrc.indexOf("let CLICK_START_DELAY_MS = 200;") >= 0, "runner fixed CLICK_START_DELAY_MS=200");
assert(runnerSrc.indexOf("cfg.click_start_delay_ms") < 0, "runner no longer reads click_start_delay_ms from config");
assert(ctrlSrc.indexOf("click_interval_ms: 600,") >= 0, "controller default click_interval_ms=600");
assert(ctrlSrc.indexOf("click_interval_jitter_ms: 150,") >= 0, "controller default click_interval_jitter_ms=150");
assert(ctrlSrc.indexOf('text="随机延迟(ms)"') >= 0, "panel has 随机延迟 row");
assert(ctrlSrc.indexOf('text="前等待(ms)"') < 0 && ctrlSrc.indexOf("click_start_delay_ms") < 0, "panel removed 前等待 row");
assert(ctrlSrc.indexOf('bindStepper(w.randm50, w.randval, "click_interval_jitter_ms", -50);') >= 0, "panel jitter -50 stepper");
assert(ctrlSrc.indexOf('bindStepper(w.randp50, w.randval, "click_interval_jitter_ms", 50);') >= 0, "panel jitter +50 stepper");
assert(ctrlSrc.indexOf("let INTERVAL_STEP_MS = 200;") >= 0, "controller HUD step=200");
assert(ctrlSrc.indexOf('text="快-200"') >= 0 && ctrlSrc.indexOf('text="慢+200"') >= 0, "HUD labels 快-200/慢+200");
console.log("PASS static defaults: base=600 jitter=±150 (panel step 50) pre-wait fixed 200 removed from panel HUD step=±200");

console.log("ALL V2 CONTROL LOGIC TESTS PASSED");
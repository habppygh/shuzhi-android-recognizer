const fs = require("fs");
const src = fs.readFileSync(process.argv[2], "utf8");
const start = src.indexOf("function buildClickTargets");
const end = src.indexOf("/** 从识别结果中提取行列线索");
if (start < 0 || end < 0) throw new Error("extract markers not found");
const fnSource = src.slice(start, end) + "\nreturn { buildClickTargets: buildClickTargets, jitteredPoint: jitteredPoint, clickSolution: clickSolution };";
const cfgJitter = Number((src.match(/let CLICK_JITTER_PX = (\d+);/) || [])[1]);
const cfgInterval = Number((src.match(/let CLICK_INTERVAL_MS = (\d+);/) || [])[1]);
const cfgPressMs = Number((src.match(/let CLICK_PRESS_MS = (\d+);/) || [])[1]);
const cfgStartDelay = Number((src.match(/let CLICK_START_DELAY_MS = (\d+);/) || [])[1]);
if (cfgJitter !== 3 || cfgInterval !== 300 || cfgPressMs !== 30 || cfgStartDelay !== 1500) throw new Error("unexpected default config: " + [cfgJitter, cfgInterval, cfgPressMs, cfgStartDelay].join(","));
console.log("PASS defaults: jitter=" + cfgJitter + "px interval=" + cfgInterval + "ms press=" + cfgPressMs + "ms startDelay=" + cfgStartDelay + "ms");
const logs = [];
const sleeps = [];
const clicks = [];
const toasts = [];
const fakeDevice = { width: 720, height: 1280 };
let pressReturn = true;
let pressThrow = null;
const press = function (x, y, ms) { if (pressThrow) throw pressThrow; clicks.push({ x: x, y: y, ms: ms }); return pressReturn; };
let autoWaitCalls = 0;
const fakeAuto = { waitFor: function () { autoWaitCalls++; } };
const log = function (m) { logs.push(String(m)); };
const toast = function (m) { toasts.push(String(m)); };
const sleep = function (ms) { sleeps.push(ms); };
function buildFns(overrides) {
  const o = overrides || {};
  const factory = new Function("device", "log", "toast", "sleep", "press", "auto",
    "CLICK_JITTER_PX", "CLICK_INTERVAL_MS", "CLICK_PRESS_MS", "CLICK_START_DELAY_MS",
    fnSource);
  return factory(fakeDevice, log, toast, sleep, press, fakeAuto,
    o.jitter === undefined ? cfgJitter : o.jitter,
    o.interval === undefined ? cfgInterval : o.interval,
    o.pressMs === undefined ? cfgPressMs : o.pressMs,
    o.startDelay === undefined ? 0 : o.startDelay);
}
function assert(cond, msg) { if (!cond) throw new Error("ASSERT FAILED: " + msg); }
const resp15 = JSON.parse(fs.readFileSync(process.argv[3], "utf8"));
const resp10 = JSON.parse(fs.readFileSync(process.argv[4], "utf8"));

// 1) real 15x15 and 10x10 targets
const f15 = buildFns();
const t15 = f15.buildClickTargets(resp15);
assert(t15.length === 115, "15x15 target count 115, got " + t15.length);
assert(t15.every(function (c) { return c.filled === true; }), "15x15 all targets filled");
assert(t15.every(function (c, i) { return i === 0 || (t15[i-1].row < c.row || (t15[i-1].row === c.row && t15[i-1].col < c.col)); }), "row-major sort");
const t10 = f15.buildClickTargets(resp10);
assert(t10.length === 62, "10x10 target count 62, got " + t10.length);
console.log("PASS targets: 15x15=" + t15.length + ", 10x10=" + t10.length);

// 2) jitter range and bounds, 20000 samples
const jf = buildFns({ jitter: 3 });
let minDx = 99, maxDx = -99, minDy = 99, maxDy = -99;
const baseCell = t15[0];
for (let i = 0; i < 20000; i++) {
  const p = jf.jitteredPoint(baseCell, 3);
  assert(Number.isInteger(p.x) && Number.isInteger(p.y), "jitter integer coords");
  assert(p.x - Math.round(baseCell.x) === p.dx && p.y - Math.round(baseCell.y) === p.dy, "jitter offset matches dx/dy");
  assert(p.dx >= -3 && p.dx <= 3 && p.dy >= -3 && p.dy <= 3, "jitter within +-3");
  minDx = Math.min(minDx, p.dx); maxDx = Math.max(maxDx, p.dx);
  minDy = Math.min(minDy, p.dy); maxDy = Math.max(maxDy, p.dy);
}
assert(minDx === -3 && maxDx === 3 && minDy === -3 && maxDy === 3, "jitter hits both -3 and +3 on both axes");
console.log("PASS jitter: range dx[" + minDx + "," + maxDx + "] dy[" + minDy + "," + maxDy + "] over 20000 samples");
// jitter=0
let p0 = jf.jitteredPoint(baseCell, 0);
assert(p0.x === Math.round(baseCell.x) && p0.y === Math.round(baseCell.y) && p0.dx === 0 && p0.dy === 0, "jitter 0 exact");
console.log("PASS jitter0 exact");

// 3) clickSolution dry run 15x15 with mock press; no real device calls
clicks.length = 0; sleeps.length = 0; logs.length = 0; toasts.length = 0; autoWaitCalls = 0;
const fclick = buildFns({ startDelay: cfgStartDelay });
const report = fclick.clickSolution(resp15);
assert(report.clicked === 115 && report.failed === 0 && report.total === 115 && report.aborted === null && report.jitter_px === 3 && report.interval_ms === 300, "click report 115 ok");
assert(clicks.length === 115, "press called 115 times, got " + clicks.length);
assert(autoWaitCalls === 1, "auto.waitFor called once");
assert(sleeps[0] === 1500, "start delay first");
assert(sleeps.length === 1 + 114, "sleeps = start + 114 intervals, got " + sleeps.length);
assert(sleeps.slice(1).every(function (v) { return v === 300; }), "interval 120ms");
assert(clicks.every(function (c) { return c.ms === 30; }), "press duration 30ms");
// each click corresponds to target row-major and within +-3 of rounded center
let seen = {};
for (let i = 0; i < clicks.length; i++) {
  const c = clicks[i], t = t15[i];
  assert(c.x >= Math.round(t.x) - 3 && c.x <= Math.round(t.x) + 3, "click x within +-3 for target " + i);
  assert(c.y >= Math.round(t.y) - 3 && c.y <= Math.round(t.y) + 3, "click y within +-3 for target " + i);
  const key = t.row + "," + t.col;
  assert(!seen[key], "no duplicate click target " + key);
  seen[key] = true;
  assert(c.x >= 0 && c.y >= 0 && c.x < 720 && c.y < 1280, "click in screen bounds");
}
assert(logs.filter(function (l) { return l.indexOf("点击 1/115") === 0; }).length === 1, "first click log");
assert(logs.filter(function (l) { return l.indexOf("点击 115/115") === 0; }).length === 1, "last click log");
console.log("PASS clickSolution dry-run 15x15: clicked=" + report.clicked + ", sleeps=" + sleeps.length + " (start 1500 + 114*300)");

// 4) clickSolution dry run 10x10
clicks.length = 0; sleeps.length = 0;
const r10 = fclick.clickSolution(resp10);
assert(r10.clicked === 62 && clicks.length === 62 && sleeps.length === 1 + 61, "10x10 dry-run counts");
console.log("PASS clickSolution dry-run 10x10: clicked=62, sleeps=" + sleeps.length);

// 5) guards: must throw and perform zero clicks
function expectThrow(name, mutate) {
  const r = JSON.parse(JSON.stringify(resp15));
  mutate(r);
  const f = buildFns();
  clicks.length = 0;
  let threw = false;
  try { f.clickSolution(r); } catch (e) { threw = true; logs.push("GUARD " + name + ": " + e.message); }
  assert(threw, "guard should throw: " + name);
  assert(clicks.length === 0, "guard no clicks: " + name);
}
expectThrow("recognition_error", function (r) { r.status = "error"; });
expectThrow("solver_multiple", function (r) { r.solver.status = "MULTIPLE"; });
expectThrow("solver_unsolvable", function (r) { r.solver.status = "UNSOLVABLE"; });
expectThrow("solver_error", function (r) { r.solver.status = "ERROR"; });
expectThrow("validation_row_false", function (r) { r.solver.validation.row_clues_match = false; });
expectThrow("validation_col_false", function (r) { r.solver.validation.col_clues_match = false; });
expectThrow("validation_checked_false", function (r) { r.solver.validation.checked = false; });
expectThrow("solver_missing", function (r) { delete r.solver; });
expectThrow("coordinates_missing", function (r) { delete r.coordinates; });
expectThrow("coordinates_error", function (r) { r.coordinates.status = "ERROR"; });
expectThrow("cell_mismatch", function (r) { r.coordinates.cells[1].filled = false; });
expectThrow("filled_cells_mismatch", function (r) { r.solver.filled_cells.pop(); });
expectThrow("solution_changed", function (r) { r.solver.solution[0] = r.solver.solution[0].replace("1", "0"); });
expectThrow("out_of_bounds", function (r) { r.coordinates.cells[1].x = 9999; });
console.log("PASS guards: 14 invalid inputs rejected with zero clicks");

// 6) press false aborts immediately
clicks.length = 0; pressReturn = false;
const ffail = buildFns({ startDelay: 0 });
const rfail = ffail.clickSolution(resp15);
pressReturn = true;
assert(rfail.clicked === 1 && rfail.failed === 1 && rfail.aborted && clicks.length === 1, "press false aborts after 1 click");
console.log("PASS abort on press=false: clicked=" + rfail.clicked + " aborted=" + rfail.aborted);

// 7) press exception aborts immediately
clicks.length = 0; pressThrow = new Error("accessibility unavailable");
const fexc = buildFns({ startDelay: 0 });
const rexc = fexc.clickSolution(resp15);
pressThrow = null;
assert(rexc.clicked === 0 && rexc.failed === 1 && rexc.aborted && clicks.length === 0, "press exception aborts with 0 clicks");
console.log("PASS abort on press exception: failed=" + rexc.failed);
console.log("ALL S6 CLICK LOGIC TESTS PASSED");

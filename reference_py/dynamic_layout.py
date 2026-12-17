# -*- coding: utf-8 -*-
"""动态 N×N 棋盘布局参考实现（N=10/15 等）。

只读复用原仓库的常量与底层函数，不修改原仓库源码。
与原 layout.py 的差别：
  1. _board_from_cols 不再写死 15；
  2. 由网格线投影 + 提示板块数共同仲裁 N；
  3. cell_w / cell_h 按动态 N 计算；ok 按动态 N 判定；
  4. 网格/板数冲突时不静默猜 15，而是返回结构化 error / warnings。
"""
from __future__ import annotations

import numpy as np


def _line_runs(score, lo: int, hi: int, thr: float = 0.55, max_width: int = 11):
    """在 score[lo..hi] 中找连续 >thr 的峰（宽度<=max_width），返回加权中心。与原 draw_board_grid.py 一致。"""
    lo = max(0, lo)
    hi = min(len(score) - 1, hi)
    if hi < lo:
        return []
    seg = score[lo:hi + 1]
    out = []
    start = None
    for i, v in enumerate(seg):
        if v > thr and start is None:
            start = i
        elif v <= thr and start is not None:
            end = i
            if 0 < end - start <= max_width:
                w = seg[start:end]
                xs = np.arange(start, end, dtype=np.float64)
                out.append(float((xs * w).sum() / w.sum()) + lo)
            start = None
    if start is not None:
        end = len(seg)
        if 0 < end - start <= max_width:
            w = seg[start:end]
            xs = np.arange(start, end, dtype=np.float64)
            out.append(float((xs * w).sum() / w.sum()) + lo)
    return out


def grid_lines(img: np.ndarray, board: dict, base_layout) -> dict:
    """在棋盘候选框内用棕色网格线（及红标注）投影检测横竖线。"""
    h, w = img.shape[:2]
    bx, by, bx1, by1 = board["x"], board["y"], board["x1"], board["y1"]
    im = img.astype(np.int16)
    B, G, R = im[:, :, 0], im[:, :, 1], im[:, :, 2]
    brown = ((R < 195) & (G < 175) & (B < 175) &
             ((R - G) >= 10) & ((G - B) >= 10))
    red = (R > 200) & (G < 90) & (B < 90)
    ev = (brown | red).astype(np.float32)

    ya, yb = max(0, by + 20), min(h, by1 - 20)
    xa, xb = max(0, bx + 20), min(w, bx1 - 20)
    if yb <= ya or xb <= xa:
        return {"ok": False, "xs": [], "ys": [], "nx": 0, "ny": 0, "n": None, "error": "board-too-small-for-grid-scan"}
    vs = ev[ya:yb, :].mean(axis=0)
    hs = ev[:, xa:xb].mean(axis=1)
    xs = _line_runs(vs, max(0, bx - 25), min(w - 1, bx1 + 25))
    ys = _line_runs(hs, max(0, by - 25), min(h - 1, by1 + 25))
    nx, ny = len(xs), len(ys)
    ok = (nx == ny and 3 <= nx <= 31)  # 至少 2 格；N = 线数 - 1 <= 30
    n = nx - 1 if ok else None
    return {"ok": bool(ok), "xs": xs, "ys": ys, "nx": nx, "ny": ny, "n": n,
            "error": None if ok else ("line-count-inconsistent" if nx != ny else "line-count-out-of-range")}


def _board_from_cols_dynamic(plates: list[dict], base_layout) -> dict | None:
    """从列提示板底边聚类动态反推棋盘，不用固定 15。"""
    if not plates:
        return None
    ordered = sorted(plates, key=lambda c: c["y"] + c["h"] - 1)
    clusters: list[list[dict]] = [[ordered[0]]]
    for c in ordered[1:]:
        if (c["y"] + c["h"] - 1) - (clusters[-1][-1]["y"] + clusters[-1][-1]["h"] - 1) <= base_layout.TOL_POS:
            clusters[-1].append(c)
        else:
            clusters.append([c])
    best = max(clusters, key=lambda g: (len(g), max(x["x"] for x in g) - min(x["x"] for x in g)))
    n_hint = len(best)
    if n_hint < 2:
        return None
    xs_all = sorted(c["x"] for c in best)
    diffs = [float(b - a) for a, b in zip(xs_all, xs_all[1:]) if b > a]
    if not diffs:
        return None
    pitch = float(np.median(diffs))
    x0 = min(xs_all) - base_layout.OFF_COL_GAP
    y0 = int(round(np.median([c["y"] + c["h"] - 1 for c in best]))) + base_layout.OFF_COL_BOTTOM
    w = int(round(pitch * n_hint))
    if w <= 0:
        return None
    return {"x": int(x0), "y": int(y0), "w": w, "h": w,
            "x1": int(x0 + w - 1), "y1": int(y0 + w - 1),
            "area": w * w, "source": "derived-from-plates", "n_hint": n_hint}


def _position_checks(cols, rows, board, base_layout):
    col_block = base_layout.union_bbox(cols)
    row_block = base_layout.union_bbox(rows)
    checks = {}
    if col_block:
        checks["col_left_minus_board_x0"] = col_block["x"] - board["x"]
        checks["col_bottom_to_board_top"] = board["y"] - col_block["y1"]
    if row_block:
        checks["row_right_to_board_x0"] = board["x"] - row_block["x1"]
        checks["row_top_minus_board_y0"] = row_block["y"] - board["y"]
    ok_pos = True
    if col_block:
        ok_pos &= abs(checks["col_left_minus_board_x0"] - base_layout.OFF_COL_GAP) <= base_layout.TOL_POS
        ok_pos &= abs(checks["col_bottom_to_board_top"] - base_layout.OFF_COL_BOTTOM) <= base_layout.TOL_POS
    if row_block:
        ok_pos &= abs(checks["row_right_to_board_x0"] - base_layout.OFF_ROW_GAP) <= base_layout.TOL_POS
        ok_pos &= abs(checks["row_top_minus_board_y0"] - base_layout.OFF_ROW_TOP) <= base_layout.TOL_POS
    return col_block, row_block, checks, bool(ok_pos)


def detect_layout(img: np.ndarray, base_layout, force_fallback: bool = False) -> dict:
    """动态 N 版本 detect_layout。参数与原 layout 保持一致，返回结构额外包含 n / n_detection。"""
    h, w = img.shape[:2]
    plate_c = base_layout.components(
        base_layout.cv2.morphologyEx(
            base_layout.color_mask(img, base_layout.PLATE_BGR, base_layout.PLATE_TOL),
            base_layout.cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8)),
        base_layout.MIN_PLATE_AREA)

    cands = []
    if not force_fallback:
        b = base_layout.detect_board(img)
        if base_layout.plausible_board(b, w, h):
            cands.append(b)
    b2 = _board_from_cols_dynamic(plate_c, base_layout)
    if b2 and base_layout.plausible_board(b2, w, h) and all(
            abs(b2["x"] - c["x"]) > 2 or abs(b2["y"] - c["y"]) > 2 for c in cands):
        cands.append(b2)
    if not cands:
        return {"ok": False, "n": None, "error": "board-not-plausible",
                "note": "棋盘太小/不成方形/超出画面",
                "image_size": [w, h],
                "rejected": [{**c, "why": "no-valid-board"} for c in plate_c],
                "col_plates": [], "row_plates": [],
                "n_detection": {"method": None, "warnings": ["no-valid-board"]}}

    trials = []
    for c in cands:
        cols, rows, rej = base_layout.classify(plate_c, c)
        g = grid_lines(img, c, base_layout)
        n_plates = len(cols) if (len(cols) == len(rows) and len(cols) >= 2) else None
        n_grid = g["n"] if g["ok"] else None
        warnings = []
        accepted = False
        method = None
        n = None
        if n_grid is not None and n_plates is not None:
            if n_grid == n_plates:
                n, method, accepted = n_grid, "grid+plates", True
            else:
                warnings.append("grid-plate-count-mismatch: grid_n=%s plates=%d+%d" % (n_grid, len(cols), len(rows)))
        elif n_plates is not None:
            n, method, accepted = n_plates, "plate-consensus", True
            warnings.append("grid-unconfirmed: fall back to plate-consensus")
        else:
            warnings.append("board-size-unconfirmed: grid_ok=%s plates=%d+%d" % (g["ok"], len(cols), len(rows)))
        col_block, row_block, checks, ok_pos = _position_checks(cols, rows, c, base_layout)
        trial = {
            "board": c, "cols": cols, "rows": rows, "rejected": rej,
            "grid": g, "n": n, "n_grid": n_grid, "n_plates": n_plates,
            "method": method, "accepted": accepted, "warnings": warnings,
            "col_block": col_block, "row_block": row_block,
            "checks": checks, "ok_pos": ok_pos,
        }
        trials.append(trial)

    # 优先：accepted；grid+plates；offset 通过；面积大；近方形
    def _rank(t):
        b = t["board"]
        return (1 if t["accepted"] else 0,
                1 if t["method"] == "grid+plates" else 0,
                1 if t["ok_pos"] else 0,
                1 if (t["n"] is not None and len(t["cols"]) == t["n"] and len(t["rows"]) == t["n"]) else 0,
                b["w"] * b["h"],
                -abs(b["w"] - b["h"]))
    best = max(trials, key=_rank)
    board = best["board"]
    cols, rows = best["cols"], best["rows"]
    n = best["n"]
    # 兜底棋盘是由列提示板反推的近似框（比 cell-color 框略偏）；若“网格线 + 板块数”已经一致，
    # 允许位置偏移检查作为近似通过，但必须记录 warning，不静默。正常 cell-color 路径不放宽。
    position_ok = bool(best["ok_pos"])
    position_relaxed = False
    extra_warnings = []
    if (not position_ok and best["accepted"] and best["method"] == "grid+plates"
            and board.get("source") == "derived-from-plates"):
        position_relaxed = True
        position_ok = True
        extra_warnings.append("derived-board-position-offset-approx: grid+plates confirmed; fallback box is approximate")
    ok = bool(best["accepted"] and position_ok and n is not None and
              len(cols) == n and len(rows) == n)
    all_warnings = list(best["warnings"]) + extra_warnings
    cell_w = board["w"] / float(n) if n else None
    cell_h = board["h"] / float(n) if n else None
    if n:
        cap_col = int(round((best["col_block"]["h"] - 10) / 30)) if best["col_block"] else 0
        cap_row = int(round((best["row_block"]["w"] - 8) / 20)) if best["row_block"] else 0
    else:
        cap_col = cap_row = 0
    if not ok and n is None:
        err = "; ".join(all_warnings) or "board-size-unconfirmed"
    elif not best["accepted"]:
        err = "; ".join(all_warnings) or "layout-not-confirmed"
    elif not position_ok:
        err = "position-offset-check-failed"
    else:
        err = None

    return {
        "ok": ok,
        "n": n,
        "error": err,
        "image_size": [w, h],
        "board": board,
        "cell": {"w": cell_w, "h": cell_h},
        "col_block": best["col_block"],
        "row_block": best["row_block"],
        "col_plates": cols,
        "row_plates": rows,
        "rejected": best["rejected"],
        "checks": best["checks"],
        "offset_ok": bool(best["ok_pos"]),
        "position_check_relaxed": position_relaxed,
        "capacity": {"col_lines": cap_col, "row_digits": cap_row},
        "grid": best["grid"],
        "n_detection": {
            "method": best["method"],
            "n": n,
            "n_grid": best["n_grid"],
            "n_plates": best["n_plates"],
            "grid_lines": [best["grid"]["nx"], best["grid"]["ny"]],
            "col_plates": len(cols),
            "row_plates": len(rows),
            "warnings": all_warnings,
        },
        "trials": [
            {"source": t["board"].get("source"), "board": {k: t["board"][k] for k in ("x", "y", "w", "h")},
             "n": t["n"], "method": t["method"], "accepted": t["accepted"],
             "ok_pos": t["ok_pos"], "grid": {"ok": t["grid"]["ok"], "nx": t["grid"]["nx"], "ny": t["grid"]["ny"]},
             "plates": [len(t["cols"]), len(t["rows"])], "warnings": t["warnings"]}
            for t in trials
        ],
    }
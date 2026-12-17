# -*- coding: utf-8 -*-
"""对比 Android APK 输出与阶段 1 golden baseline（逐步骤）。

只读 golden 与 Android 结果，不修改任何基准。

用法（在新仓库根目录）：
  python reference_py/compare_android.py --android-dir android_results
其中 android_results/index.json 为 [{"case": "case_01", "file": "<golden 源文件名>"}]
"""
from __future__ import annotations

import argparse
import json
import math
import sys
from pathlib import Path

NEW_REPO_ROOT = Path(__file__).resolve().parents[1]
TOL_LINE = 1e-3
TOL_FLOAT = 1e-9


def close(a, b, tol=TOL_FLOAT):
    if isinstance(a, (int, float)) and isinstance(b, (int, float)):
        if isinstance(a, bool) or isinstance(b, bool):
            return a == b
        return abs(float(a) - float(b)) <= tol
    return a == b


def cmp_dict(got, exp, path, diffs, ignore=(), tol=TOL_FLOAT):
    if isinstance(exp, dict):
        if not isinstance(got, dict):
            diffs.append(f"{path}: type {type(got).__name__} != dict")
            return
        for k, ev in exp.items():
            if k in ignore:
                continue
            if k not in got:
                diffs.append(f"{path}.{k}: missing")
                continue
            cmp_dict(got[k], ev, f"{path}.{k}", diffs, ignore=ignore, tol=tol)
    elif isinstance(exp, list):
        if not isinstance(got, list):
            diffs.append(f"{path}: type {type(got).__name__} != list")
            return
        if len(got) != len(exp):
            diffs.append(f"{path}: len {len(got)} != {len(exp)}")
            return
        for i, (gv, ev) in enumerate(zip(got, exp)):
            cmp_dict(gv, ev, f"{path}[{i}]", diffs, ignore=ignore, tol=tol)
    elif isinstance(exp, bool) or isinstance(got, bool):
        if bool(got) != bool(exp):
            diffs.append(f"{path}: {got!r} != {exp!r}")
    elif isinstance(exp, (int, float)) and isinstance(got, (int, float)):
        if not close(got, exp, tol):
            diffs.append(f"{path}: {got!r} != {exp!r}")
    else:
        if got != exp:
            diffs.append(f"{path}: {got!r} != {exp!r}")


def compare_layout(got, exp, tol=TOL_FLOAT):
    diffs = []
    keys = ["ok", "error", "n", "board", "cell", "col_block", "row_block", "checks",
            "offset_ok", "capacity", "rejected_count", "plate_bboxes"]
    for k in keys:
        if k not in exp:
            continue
        if k not in got:
            diffs.append(f"layout.{k}: missing")
            continue
        cmp_dict(got[k], exp[k], f"layout.{k}", diffs, tol=tol)
    # n_detection / grid / trials
    for k in ("n_detection", "grid", "trials"):
        if k not in exp:
            continue
        if k not in got:
            diffs.append(f"layout.{k}: missing")
            continue
        if k == "grid" and exp[k] is not None:
            gd, ed = got[k], exp[k]
            if gd is None:
                diffs.append("layout.grid: null")
            else:
                for kk in ("ok", "nx", "ny", "n", "error"):
                    if kk in ed:
                        cmp_dict(gd.get(kk), ed.get(kk), f"layout.grid.{kk}", diffs)
                for ax in ("xs", "ys"):
                    gv, ev = gd.get(ax, []), ed.get(ax, [])
                    if len(gv) != len(ev):
                        diffs.append(f"layout.grid.{ax}: len {len(gv)} != {len(ev)}")
                    else:
                        for i, (a, b) in enumerate(zip(gv, ev)):
                            if abs(float(a) - float(b)) > TOL_LINE:
                                diffs.append(f"layout.grid.{ax}[{i}]: {a} != {b}")
                                break
        else:
            cmp_dict(got[k], exp[k], f"layout.{k}", diffs)
    return diffs


def compare_plate(got, exp, path):
    diffs = []
    # golden frozen plate keys: band_count,glyphs,advances,edge_gaps,old_clues,new_clues,groups,clues,residue,i,plate
    for k in ("band_count", "advances", "edge_gaps", "old_clues", "new_clues", "groups", "residue", "i", "plate"):
        if k not in got:
            diffs.append(f"{path}.{k}: missing")
            continue
        cmp_dict(got[k], exp[k], f"{path}.{k}", diffs)
    gg = got.get("glyphs", [])
    eg = exp.get("glyphs", [])
    if len(gg) != len(eg):
        diffs.append(f"{path}.glyphs: len {len(gg)} != {len(eg)}")
    else:
        for i, (g, e) in enumerate(zip(gg, eg)):
            for k in ("s", "e", "start", "w", "h", "pred", "d1", "ink_px"):
                if k not in g:
                    diffs.append(f"{path}.glyphs[{i}].{k}: missing")
                elif not close(g[k], e[k]):
                    diffs.append(f"{path}.glyphs[{i}].{k}: {g[k]!r} != {e[k]!r}")
            # golden 的 corrected bbox 字段名是 bbox
            if "bbox" in g:
                cmp_dict(g["bbox"], e.get("bbox"), f"{path}.glyphs[{i}].bbox", diffs)
            else:
                diffs.append(f"{path}.glyphs[{i}].bbox: missing")
            if "norm_sha256" in g:
                if g["norm_sha256"] != e.get("norm_sha256"):
                    diffs.append(f"{path}.glyphs[{i}].norm_sha256: {g['norm_sha256']} != {e.get('norm_sha256')}")
            else:
                diffs.append(f"{path}.glyphs[{i}].norm_sha256: missing")
            if "top3" in g:
                cmp_dict(g["top3"], e.get("top3"), f"{path}.glyphs[{i}].top3", diffs)
            else:
                diffs.append(f"{path}.glyphs[{i}].top3: missing")
    gc = got.get("clues", [])
    ec = exp.get("clues", [])
    if len(gc) != len(ec):
        diffs.append(f"{path}.clues: len {len(gc)} != {len(ec)}")
    else:
        for i, (g, e) in enumerate(zip(gc, ec)):
            for k in ("text", "glyph_idx", "advances_inside", "two_digit", "valid_two_digit"):
                cmp_dict(g.get(k), e.get(k), f"{path}.clues[{i}].{k}", diffs)
    return diffs


def compare_case(golden, android):
    diffs = []
    # 顶层元数据
    if android.get("status") not in ("success",):
        diffs.append(f"status={android.get('status')!r} error={android.get('error')!r}")
    if not str(android.get("algorithm_version", "")).startswith("android-0."):
        diffs.append(f"algorithm_version={android.get('algorithm_version')!r}")
    ti = android.get("template_info") or {}
    if ti.get("expected") != 117 or ti.get("loaded") != 117 or ti.get("bad") != 0:
        diffs.append(f"template_info mismatch: {ti}")
    if android.get("image_size") != golden.get("size"):
        diffs.append(f"image_size {android.get('image_size')} != {golden.get('size')}")

    dyn = golden["dynamic_reference"]
    gl = dyn["layout"]
    al = android.get("layout") or {}
    diffs += compare_layout(al, gl)

    # 顶层棋盘/线索
    if android.get("board_size") != gl.get("n"):
        diffs.append(f"board_size {android.get('board_size')} != {gl.get('n')}")
    exp_board = gl.get("board") or {}
    got_board = android.get("board_bbox") or {}
    for k in ("x", "y", "w", "h"):
        if got_board.get(k) != exp_board.get(k):
            diffs.append(f"board_bbox.{k} {got_board.get(k)} != {exp_board.get(k)}")
    for k in ("w", "h"):
        if not close((android.get("cell_size") or {}).get(k), (gl.get("cell") or {}).get(k)):
            diffs.append(f"cell_size.{k} {android.get('cell_size')} != {gl.get('cell')}")
    if android.get("row_clues_text") != dyn.get("clue_rows"):
        diffs.append(f"row_clues_text mismatch:\n  got={android.get('row_clues_text')}\n  exp={dyn.get('clue_rows')}")
    if android.get("col_clues_text") != dyn.get("clue_cols"):
        diffs.append(f"col_clues_text mismatch:\n  got={android.get('col_clues_text')}\n  exp={dyn.get('clue_cols')}")
    # 结构化线索与文本一致性
    for field, text_field in (("row_clues", "row_clues_text"), ("col_clues", "col_clues_text")):
        struct = android.get(field)
        texts = android.get(text_field)
        if not isinstance(struct, list) or not isinstance(texts, list) or len(struct) != len(texts):
            diffs.append(f"{field}: structural/text length mismatch")
        else:
            for i, (arr, txt) in enumerate(zip(struct, texts)):
                want = [int(x) for x in txt.split()] if txt else []
                if arr != want:
                    diffs.append(f"{field}[{i}] {arr} != parsed({txt!r})={want}")

    # 逐板对比（动态与冻结板 bbox 17/17 一致，可直接与 frozen 对比）
    for kind, akind in (("row", "row_plates"), ("col", "col_plates")):
        gp = golden["frozen"]["plates"][kind]
        ap = android.get(akind, [])
        if len(ap) != len(gp):
            diffs.append(f"{akind}: len {len(ap)} != {len(gp)}")
            continue
        for i, (g, e) in enumerate(zip(ap, gp)):
            diffs += compare_plate(g, e, f"{akind}[{i}]")
    return diffs


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--golden", default=str(NEW_REPO_ROOT / "baseline" / "golden"))
    ap.add_argument("--android-dir", default=str(NEW_REPO_ROOT / "android_results"))
    ap.add_argument("--json-out", default=None)
    args = ap.parse_args()
    gdir = Path(args.golden)
    adir = Path(args.android_dir)
    idx_path = adir / "index.json"
    if not idx_path.is_file():
        print("missing index:", idx_path)
        return 2
    index = json.loads(idx_path.read_text(encoding="utf-8-sig"))
    only = None
    if len(sys.argv) > 1 and "--only" in sys.argv:
        only = sys.argv[sys.argv.index("--only") + 1]

    all_rows = []
    n_fail = 0
    for item in index:
        case = item["case"]
        fname = item["file"]
        if only and case != only and fname != only:
            continue
        gpath = gdir / (Path(fname).stem + ".json")
        apath = adir / f"{case}.json"
        if not gpath.is_file() or not apath.is_file():
            print(f"[MISS] {case} {fname} golden={gpath.is_file()} android={apath.is_file()}")
            n_fail += 1
            continue
        golden = json.loads(gpath.read_text(encoding="utf-8"))
        android = json.loads(apath.read_text(encoding="utf-8"))
        diffs = compare_case(golden, android)
        ok = len(diffs) == 0
        if not ok:
            n_fail += 1
        print(f"[{'PASS' if ok else 'FAIL'}] {case} {fname}  N={android.get('board_size')} "
              f"row={len(android.get('row_clues_text', []))} col={len(android.get('col_clues_text', []))} "
              f"elapsed_ms={android.get('elapsed_ms')}")
        if not ok:
            for d in diffs[:12]:
                print("    -", d)
            if len(diffs) > 12:
                print(f"    ... ({len(diffs) - 12} more)")
        all_rows.append({"case": case, "file": fname, "pass": ok,
                         "elapsed_ms": android.get("elapsed_ms"), "diffs": diffs})
    total = len(all_rows)
    print(f"SUMMARY: pass={total - n_fail}/{total} fail={n_fail}")
    out = {"total": total, "pass": total - n_fail, "fail": n_fail, "rows": all_rows}
    out_path = Path(args.json_out) if args.json_out else adir / "compare_report.json"
    out_path.write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print("saved:", out_path)
    return 0 if n_fail == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
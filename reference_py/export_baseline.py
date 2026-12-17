# -*- coding: utf-8 -*-
"""生成阶段 1 golden baseline（只读原 Python 仓库）。

用法（在新仓库根目录）：
  python reference_py/export_baseline.py --python-repo <原仓路径>

输出：
  baseline/golden/<源文件名>.json   每张截图的冻结结果 + 动态 N 参考结果
  baseline/golden/summary.json      汇总核对表
  baseline/manifest.json           基准提交/模板/截图哈希清单
  testdata/manifest.json           测试截图来源与哈希
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import subprocess
import sys
from pathlib import Path

import numpy as np

from common import NEW_REPO_ROOT, load_original, resolve_python_repo
import dynamic_layout as DYN


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def json_default(o):
    if isinstance(o, (np.integer,)):
        return int(o)
    if isinstance(o, (np.floating,)):
        return float(o)
    if isinstance(o, np.ndarray):
        return o.tolist()
    raise TypeError(type(o))


def write_json(path: Path, data) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1, default=json_default)


def git_head(repo: Path) -> str:
    try:
        return subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], text=True).strip()
    except Exception:
        return ""


def prepare_template_bits(mods):
    V = mods["V"]
    tpls = V.load_templates()
    digits = np.array([int(t[0]) for t in tpls], dtype=np.int32)
    bits = np.stack([np.asarray(t[2], dtype=bool).reshape(-1) for t in tpls], axis=0)
    ids = [t[1] for t in tpls]
    return tpls, digits, bits, ids


def enrich_run_plate(img, plate, axis, res, mods, tpl_digits, tpl_bits, tpl_ids):
    """复算 tight bbox 的修正图像坐标、norm 哈希与 top3 Hamming；验证冻结结果。"""
    inkmask = mods["inkmask"]
    T = mods["T"]
    V = mods["V"]
    roi, rx0, ry0 = inkmask.plate_roi(img, plate)
    mask, _info = inkmask.clean_mask(roi)
    mismatches = []
    for g in res["glyphs"]:
        s, e = int(g["s"]), int(g["e"])
        if axis == "x":
            band = mask[:, s:e + 1]
            ys = np.where(band.any(axis=1))[0]
            xs = np.where(band.any(axis=0))[0]
            if len(ys) == 0 or len(xs) == 0:
                mismatches.append({"s": s, "e": e, "error": "empty-band"})
                continue
            bbox = [int(rx0 + s + xs[0]), int(ry0 + ys[0]),
                    int(xs[-1] - xs[0] + 1), int(ys[-1] - ys[0] + 1)]
            sub = band[ys[0]:ys[-1] + 1, xs[0]:xs[-1] + 1]
        else:
            band = mask[s:e + 1, :]
            ys = np.where(band.any(axis=1))[0]
            xs = np.where(band.any(axis=0))[0]
            if len(ys) == 0 or len(xs) == 0:
                mismatches.append({"s": s, "e": e, "error": "empty-band"})
                continue
            bbox = [int(rx0 + xs[0]), int(ry0 + s + ys[0]),
                    int(xs[-1] - xs[0] + 1), int(ys[-1] - ys[0] + 1)]
            sub = band[ys[0]:ys[-1] + 1, xs[0]:xs[-1] + 1]
        norm = T.normalize(sub.astype(bool), "N1_h24_center")
        nb = norm > 0
        dists = np.mean(tpl_bits != nb.reshape(1, -1), axis=1)
        order = sorted(range(len(tpl_digits)), key=lambda i: (float(dists[i]), int(tpl_digits[i])))
        top_d = int(tpl_digits[order[0]])
        top_dist = float(dists[order[0]])
        g["bbox"] = bbox
        g["frozen_img_bbox"] = g.get("img_bbox")
        g["bbox_corrected"] = (bbox != g.get("img_bbox"))
        g["norm_sha256"] = hashlib.sha256(norm.tobytes()).hexdigest()
        g["top3"] = [{"digit": int(tpl_digits[i]), "hamming": round(float(dists[i]), 6),
                      "template_id": tpl_ids[i]} for i in order[:3]]
        if int(g["pred"]) != top_d or round(top_dist, 6) != round(float(g["d1"]), 6):
            mismatches.append({"s": s, "e": e, "frozen_pred": int(g["pred"]), "recomputed_pred": top_d,
                               "frozen_d1": float(g["d1"]), "recomputed_d1": top_dist})
    return {"plate_result": res, "mismatches": mismatches}


def run_layout_plates(img, L, mods, tpls, tpl_digits, tpl_bits, tpl_ids, enrich=False):
    V = mods["V"]
    out = {"col": [], "row": [], "mismatches": []}
    for kind, axis in (("col", "y"), ("row", "x")):
        for i, pl in enumerate(L.get(kind + "_plates", []) or []):
            r = V.run_plate(img, pl, axis, tpls)
            r["i"] = i
            r["plate"] = {k: int(pl[k]) for k in ("x", "y", "w", "h")}
            if enrich:
                er = enrich_run_plate(img, pl, axis, r, mods, tpl_digits, tpl_bits, tpl_ids)
                r = er["plate_result"]
                for m in er["mismatches"]:
                    out["mismatches"].append({"kind": kind, "plate_index": i, **m})
            out[kind].append(r)
    return out


def clue_strings(plates):
    return [" ".join(str(c) for c in p["new_clues"]) for p in plates]


def layout_summary(L, mods):
    board = L.get("board")
    return {
        "ok": bool(L.get("ok")),
        "error": L.get("error"),
        "n": L.get("n"),
        "board": board,
        "cell": L.get("cell"),
        "col_block": L.get("col_block"),
        "row_block": L.get("row_block"),
        "checks": L.get("checks"),
        "offset_ok": L.get("offset_ok"),
        "capacity": L.get("capacity"),
        "rejected_count": len(L.get("rejected", []) or []),
        "plate_bboxes": {
            "col": [{k: int(p[k]) for k in ("x", "y", "w", "h")} for p in L.get("col_plates", [])],
            "row": [{k: int(p[k]) for k in ("x", "y", "w", "h")} for p in L.get("row_plates", [])],
        },
        "n_detection": L.get("n_detection"),
        "grid": L.get("grid"),
        "trials": L.get("trials"),
    }


def plate_sig(L, kind):
    return [(int(p["x"]), int(p["y"]), int(p["w"]), int(p["h"])) for p in L.get(kind + "_plates", []) or []]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--python-repo", default=None)
    ap.add_argument("--screenshots", default=str(NEW_REPO_ROOT / "testdata" / "screenshots"))
    ap.add_argument("--out", default=str(NEW_REPO_ROOT / "baseline" / "golden"))
    ap.add_argument("--only", default=None, help="只跑一个文件（调试用）")
    args = ap.parse_args()

    py_repo = resolve_python_repo(args.python_repo)
    mods = load_original(py_repo)
    base = mods["layout"]
    V = mods["V"]
    tpls, tpl_digits, tpl_bits, tpl_ids = prepare_template_bits(mods)
    if len(tpls) != 117:
        print("WARNING: template count != 117:", len(tpls))
    print("python_repo:", py_repo)
    print("python_head:", git_head(py_repo))
    print("templates:", len(tpls), "classes:", sorted(set(int(x) for x in tpl_digits)))

    shot_dir = Path(args.screenshots)
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    files = sorted(shot_dir.glob("*.png"))
    if args.only:
        files = [p for p in files if p.name == args.only or p.stem == args.only]
    if not files:
        print("未找到测试截图:", shot_dir)
        return 2

    manifest_entries = []
    summary_rows = []
    all_mismatch_count = 0
    for path in files:
        rel = path.name
        data = path.read_bytes()
        sha = hashlib.sha256(data).hexdigest()
        img = base.imread_unicode(str(path))
        if img is None:
            manifest_entries.append({"file": rel, "bytes": len(data), "sha256": sha, "error": "read-failed"})
            summary_rows.append({"file": rel, "error": "read-failed"})
            continue
        h, w = img.shape[:2]
        annotated = ("副本" in rel)
        origin = "python_repo samples (cropped)" if rel.startswith("repo_") else "MuMu Shared Screenshots (慢图浏览)"
        manifest_entries.append({"file": rel, "bytes": len(data), "sha256": sha,
                                 "width": w, "height": h, "annotated": annotated, "origin": origin})

        frozen_L = base.detect_layout(img)
        dynamic_L = DYN.detect_layout(img, base)

        frozen_plates = run_layout_plates(img, frozen_L, mods, tpls, tpl_digits, tpl_bits, tpl_ids, enrich=True)
        all_mismatch_count += len(frozen_plates["mismatches"])
        # 动态布局与冻结布局提示板一致则复用；否则重算（用于对比线索）
        same_sig = (plate_sig(frozen_L, "col") == plate_sig(dynamic_L, "col") and
                    plate_sig(frozen_L, "row") == plate_sig(dynamic_L, "row"))
        if same_sig:
            dyn_plates = frozen_plates
        else:
            dyn_plates = run_layout_plates(img, dynamic_L, mods, tpls, tpl_digits, tpl_bits, tpl_ids, enrich=False)

        frozen_rows, frozen_cols = clue_strings(frozen_plates["row"]), clue_strings(frozen_plates["col"])
        dyn_rows, dyn_cols = clue_strings(dyn_plates["row"]), clue_strings(dyn_plates["col"])
        clues_match = (frozen_rows == dyn_rows and frozen_cols == dyn_cols)

        doc = {
            "file": rel,
            "sha256": sha,
            "size": [w, h],
            "annotated": annotated,
            "origin": origin,
            "template_count": len(tpls),
            "frozen": {
                "layout": layout_summary(frozen_L, mods),
                "plates": frozen_plates,
                "clue_rows": frozen_rows,
                "clue_cols": frozen_cols,
            },
            "dynamic_reference": {
                "layout": layout_summary(dynamic_L, mods),
                "plate_bboxes": layout_summary(dynamic_L, mods)["plate_bboxes"],
                "clue_rows": dyn_rows,
                "clue_cols": dyn_cols,
                "same_plate_bboxes_as_frozen": same_sig,
                "clues_match_frozen": clues_match,
            },
        }
        write_json(out_dir / (path.stem + ".json"), doc)
        row = {
            "file": rel, "size": f"{w}x{h}", "sha256": sha, "annotated": annotated,
            "frozen_ok": bool(frozen_L.get("ok")), "frozen_plates": [len(frozen_L.get("col_plates", [])), len(frozen_L.get("row_plates", []))],
            "frozen_cell": frozen_L.get("cell"),
            "dynamic_ok": bool(dynamic_L.get("ok")), "n": dynamic_L.get("n"),
            "method": (dynamic_L.get("n_detection") or {}).get("method"),
            "dynamic_plates": [len(dynamic_L.get("col_plates", [])), len(dynamic_L.get("row_plates", []))],
            "dynamic_cell": dynamic_L.get("cell"),
            "board": dynamic_L.get("board"),
            "clues_match_frozen": clues_match,
            "dynamic_error": dynamic_L.get("error"),
            "warnings": (dynamic_L.get("n_detection") or {}).get("warnings", []),
            "glyph_mismatches": len(frozen_plates["mismatches"]),
            "extra": {
                "frozen_n_detection": None,
                "grid": dynamic_L.get("grid") and {k: dynamic_L["grid"][k] for k in ("ok", "nx", "ny", "n")},
            },
        }
        summary_rows.append(row)
        print("%-46s frozen_ok=%-5s dyn_ok=%-5s N=%-4s method=%-14s plates=%s clues_match=%s err=%s" % (
            rel, row["frozen_ok"], row["dynamic_ok"], row["n"], row["method"], row["dynamic_plates"],
            row["clues_match_frozen"], row["dynamic_error"]))

    write_json(NEW_REPO_ROOT / "testdata" / "manifest.json", {
        "count": len(manifest_entries),
        "note": "含慢图浏览 16 张原始截图（其中 1 张带人工红/黑标注）+ 1 张 repo 裁剪样本",
        "files": manifest_entries,
    })
    index_json = py_repo / "templates" / "digits" / "index.json"
    write_json(NEW_REPO_ROOT / "baseline" / "manifest.json", {
        "generated_utc": dt.datetime.now(dt.timezone.utc).isoformat(),
        "python_repo": str(py_repo),
        "python_head": git_head(py_repo),
        "algorithm": "frozen src/ (layout, inkmask, char_bands, m3_templates) + tools/run_recognize_v2.py",
        "template_count": len(tpls),
        "template_classes": sorted(set(int(x) for x in tpl_digits)),
        "template_index_sha256": sha256_file(index_json) if index_json.exists() else None,
        "scheme": "N1_h24_center",
        "canvas": 32,
        "target": 24,
        "adv_merge_max": float(V.ADV_MERGE_MAX),
        "screenshot_count": len(manifest_entries),
        "glyph_recompute_mismatches": all_mismatch_count,
    })
    write_json(out_dir / "summary.json", {
        "python_head": git_head(py_repo),
        "template_count": len(tpls),
        "glyph_recompute_mismatches": all_mismatch_count,
        "rows": summary_rows,
    })
    print("saved:", out_dir / "summary.json", "| glyph_recompute_mismatches=", all_mismatch_count)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
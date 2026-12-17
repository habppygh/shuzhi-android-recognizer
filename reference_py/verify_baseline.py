# -*- coding: utf-8 -*-
"""阶段 1 自动验收：golden baseline、动态 N 与冻结输出一致性。"""
from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

from common import NEW_REPO_ROOT, load_original, resolve_python_repo
import dynamic_layout as DYN

GOLD = NEW_REPO_ROOT / "baseline" / "golden"


def main() -> int:
    summary = json.loads((GOLD / "summary.json").read_text(encoding="utf-8"))
    rows = summary["rows"]
    errors = []

    if summary["template_count"] != 117:
        errors.append("template_count != 117")
    if summary["glyph_recompute_mismatches"] != 0:
        errors.append("glyph_recompute_mismatches != 0")

    for r in rows:
        name = r["file"]
        if "10MuMu" in name:
            expect_n = 10
        else:
            expect_n = 15
        if not r["dynamic_ok"]:
            errors.append(f"{name}: dynamic_ok False ({r.get('dynamic_error')})")
        if r["n"] != expect_n:
            errors.append(f"{name}: n={r['n']} expected {expect_n}")
        if r["dynamic_plates"] != [expect_n, expect_n]:
            errors.append(f"{name}: plates={r['dynamic_plates']}")
        if not r["clues_match_frozen"]:
            errors.append(f"{name}: dynamic clues differ from frozen")
        if r["method"] != "grid+plates":
            errors.append(f"{name}: method={r['method']}")
        if r["glyph_mismatches"] != 0:
            errors.append(f"{name}: glyph_mismatches={r['glyph_mismatches']}")
        # cell 必须等于 board / n（四舍五入误差内）
        b = r["board"]
        c = r["dynamic_cell"]
        if abs(b["w"] / r["n"] - c["w"]) > 1e-9 or abs(b["h"] / r["n"] - c["h"]) > 1e-9:
            errors.append(f"{name}: cell mismatch")
        # 10x10 冻结 layout 必须为 False（审计事实），15x15 必须为 True
        if expect_n == 10 and r["frozen_ok"]:
            errors.append(f"{name}: frozen layout unexpectedly ok for 10x10")
        if expect_n == 15 and not r["frozen_ok"]:
            errors.append(f"{name}: frozen layout not ok for 15x15")

    # 原 6 张样本与 results/v2_results.json 的线索逐板一致性（150/150）
    py_repo = resolve_python_repo()
    v2 = json.loads((py_repo / "results" / "v2_results.json").read_text(encoding="utf-8"))
    mapping = {
        "A_input_new": "repo_level18_crop",
        "B_083354": "MuMu-20261216-083354-224",
        "C_094514": "10MuMu-20261216-094514-750",
        "D_094826": "10MuMu-20261216-094826-532",
        "E_095133": "10MuMu-20261216-095133-758",
        "F_095555": "MuMu-20261216-095555-032",
    }
    total = matched = 0
    for cid, stem in mapping.items():
        doc = json.loads((GOLD / (stem + ".json")).read_text(encoding="utf-8"))
        orig = v2["cases"][cid]
        for kind in ("col", "row"):
            golden = [" ".join(map(str, p["new_clues"])) for p in doc["frozen"]["plates"][kind]]
            expected = [" ".join(p["new_clues"]) for p in orig["plates"][kind]]
            total += len(expected)
            for i, (g, e) in enumerate(zip(golden, expected)):
                if g == e:
                    matched += 1
                else:
                    errors.append(f"{cid}/{kind}/{i}: golden={g!r} v2_json={e!r}")
            if len(golden) != len(expected):
                errors.append(f"{cid}/{kind}: plate count golden={len(golden)} v2={len(expected)}")

    # 动态 N 兜底路径：所有非标注图都应 ok 且 N 与正常路径一致
    mods = load_original(py_repo)
    base = mods["layout"]
    shot_dir = NEW_REPO_ROOT / "testdata" / "screenshots"
    for r in rows:
        if r["annotated"]:
            continue
        img = base.imread_unicode(str(shot_dir / r["file"]))
        L = DYN.detect_layout(img, base, force_fallback=True)
        if not L.get("ok") or L.get("n") != r["n"]:
            errors.append(f"fallback {r['file']}: ok={L.get('ok')} n={L.get('n')} err={L.get('error')}")

    # 原仓库必须保持干净
    st = subprocess.check_output(["git", "-C", str(py_repo), "status", "--porcelain"], text=True).strip()
    head = subprocess.check_output(["git", "-C", str(py_repo), "rev-parse", "HEAD"], text=True).strip()
    if st:
        errors.append("原 Python 仓库不干净: " + st)
    if not head.startswith("f03ffb4"):
        errors.append("原 Python 仓库 HEAD 已变化: " + head)

    print("rows:", len(rows), "| 10x10:", sum(1 for r in rows if r["n"] == 10),
          "| 15x15:", sum(1 for r in rows if r["n"] == 15))
    print("original_samples_clue_match:", f"{matched}/{total}")
    print("python_repo_head:", head, "| clean:", not bool(st))
    if errors:
        print("FAILED:", len(errors))
        for e in errors:
            print(" -", e)
        return 1
    print("PASS: stage-1 baseline verification")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
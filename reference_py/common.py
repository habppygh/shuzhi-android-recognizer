# -*- coding: utf-8 -*-
"""共享工具：只读加载原 Python 基准仓库，不修改原仓库任何文件。"""
from __future__ import annotations

import os
import sys
from pathlib import Path

NEW_REPO_ROOT = Path(__file__).resolve().parents[1]


def resolve_python_repo(explicit: str | None = None) -> Path:
    candidates: list[Path] = []
    if explicit:
        candidates.append(Path(explicit))
    env = os.environ.get("SHUZHI_PY_REPO")
    if env:
        candidates.append(Path(env))
    candidates.extend([
        NEW_REPO_ROOT.parent.parent / "new-chat" / "shuzhi-hint-recognition-v2",
        Path(r"C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2"),
    ])
    for c in candidates:
        if (c / "src" / "layout.py").is_file() and (c / "tools" / "run_recognize_v2.py").is_file():
            return c.resolve()
    raise FileNotFoundError("未找到原 Python 基准仓库，请通过 --python-repo 或 SHUZHI_PY_REPO 指定: " + ", ".join(str(c) for c in candidates))


def load_original(py_repo: Path):
    """按原项目方式挂载 src/ 与 tools/，返回导入好的模块命名空间。"""
    sys.path.insert(0, str(py_repo / "src"))
    sys.path.insert(0, str(py_repo / "tools"))
    sys.path.insert(0, str(py_repo))
    import layout  # noqa: E402
    import inkmask  # noqa: E402
    import char_bands as CB  # noqa: E402
    import m3_templates as T  # noqa: E402
    import run_recognize_v2 as V  # noqa: E402
    return {"repo": py_repo, "layout": layout, "inkmask": inkmask, "CB": CB, "T": T, "V": V}
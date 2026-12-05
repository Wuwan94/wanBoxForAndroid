#!/usr/bin/env python3
# @author 雾晚
"""兼容入口（shim）：真实实现在 tools/diagnostics/check_current_version_docs.py。

原先这里是指向 diagnostics/ 的符号链接；在 core.symlinks=false 的检出（如 Windows）里
符号链接会变成一行路径文本，`python3 tools/check_current_version_docs.py` 就不再是检查器。
改成真实文件转调，退出码与输出保持不变。
"""
import runpy
from pathlib import Path

if __name__ == "__main__":
    runpy.run_path(
        str(Path(__file__).resolve().parent / "diagnostics" / "check_current_version_docs.py"),
        run_name="__main__",
    )

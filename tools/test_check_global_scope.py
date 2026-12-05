"""P2-13 GlobalScope 禁令：仓库本身必须通过检查；新增 GlobalScope 或新增全局包装调用会被拦下。

公共接缝：scan()（扫描源码树）、compare()（与基线比较）、main()（仓库门禁）。
"""
from pathlib import Path
import tempfile
import unittest

import check_global_scope as gate


def tree(files):
    tmp = tempfile.TemporaryDirectory()
    root = Path(tmp.name)
    for rel, text in files.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")
    return tmp, root


class GlobalScopeGateTest(unittest.TestCase):

    def test_repository_passes_the_gate(self):
        self.assertEqual(gate.main([]), 0)

    def test_new_global_scope_launch_is_rejected(self):
        tmp, root = tree({
            "app/src/main/java/a/Foo.kt": "fun f() { GlobalScope.launch { } }\n",
        })
        with tmp:
            violations, _ = gate.scan(root / "app/src/main", root)
        self.assertEqual(1, len(violations))
        self.assertIn("Foo.kt:1", violations[0])

    def test_comments_and_strings_do_not_count(self):
        tmp, root = tree({
            "app/src/main/java/a/Foo.kt": "// GlobalScope was here\nval s = \"GlobalScope\"\n/* runOnDefaultDispatcher */\n",
        })
        with tmp:
            violations, counts = gate.scan(root / "app/src/main", root)
        self.assertEqual([], violations)
        self.assertEqual({}, counts)

    def test_wrapper_calls_may_not_grow_past_baseline(self):
        tmp, root = tree({
            "app/src/main/java/a/Foo.kt":
                "import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher\n"
                "fun f() { runOnDefaultDispatcher { }; runOnDefaultDispatcher { } }\n",
        })
        with tmp:
            _, counts = gate.scan(root / "app/src/main", root)
        rel = "app/src/main/java/a/Foo.kt"
        self.assertEqual({rel: {"runOnDefaultDispatcher": 2}}, counts)
        self.assertEqual([], gate.compare(counts, {rel: {"runOnDefaultDispatcher": 2}}))
        self.assertEqual([], gate.compare(counts, {rel: {"runOnDefaultDispatcher": 3}}))
        self.assertEqual(1, len(gate.compare(counts, {rel: {"runOnDefaultDispatcher": 1}})))
        self.assertEqual(1, len(gate.compare(counts, {})))

    def test_file_with_its_own_scoped_helper_is_not_counted(self):
        tmp, root = tree({
            "app/src/main/java/a/Frag.kt":
                "private fun runOnDefaultDispatcher(block: () -> Unit) = lifecycleScope.launch { }\n"
                "fun g() { runOnDefaultDispatcher { } }\n",
        })
        with tmp:
            _, counts = gate.scan(root / "app/src/main", root)
        self.assertEqual({}, counts)


if __name__ == "__main__":
    unittest.main()

# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""离线评估 GitHub Actions workflow 的 job/step `if:` 与 `needs:`，供单测模拟各类事件。

不派发真实 workflow、不联网。只覆盖本仓库 workflow 用到的语法子集：
- YAML：块映射、块序列、`|` 块文本、引号标量、`[a, b]` 行内列表、整行注释。
  CI 上不依赖 PyYAML；本地有 PyYAML 时由单测交叉核对解析结果。
- 表达式：`${{ }}` 包裹或裸写；`== != && || !` 与括号；字符串/数字/true/false/null；
  上下文 github/inputs/steps/needs/secrets/runner/env；函数 always/success/failure/cancelled、
  contains/startsWith/endsWith。比较语义按 GitHub 文档：类型不同先转数字，字符串比较忽略大小写。
- 状态：未写状态函数的 `if` 隐含 `success() &&`；job 的 success() 指全部 needs 成功；
  step 的 success()/failure() 指本 job 前序 step 是否有失败（continue-on-error 的不算）。
"""
from __future__ import annotations

from dataclasses import dataclass, field
import math
import re

# ---------------------------------------------------------------- YAML subset


def _scalar(text: str):
    text = text.strip()
    if text == "":
        return None
    if text[0] in "'\"" and text[-1] == text[0] and len(text) >= 2:
        inner = text[1:-1]
        return inner.replace("''", "'") if text[0] == "'" else inner
    if text.startswith("[") and text.endswith("]"):
        return [_scalar(part) for part in text[1:-1].split(",") if part.strip()]
    if text in ("true", "false"):
        return text == "true"
    if text in ("null", "~"):
        return None
    if re.fullmatch(r"-?\d+", text):
        return int(text)
    return text


def _indent(line: str) -> int:
    return len(line) - len(line.lstrip(" "))


def _significant(line: str) -> bool:
    stripped = line.strip()
    return bool(stripped) and not stripped.startswith("#")


def load_yaml(text: str):
    lines = text.splitlines()
    node, _ = _parse_block(lines, 0, 0)
    return node


def _next(lines, i):
    while i < len(lines) and not _significant(lines[i]):
        i += 1
    return i


def _parse_block(lines, i, indent):
    i = _next(lines, i)
    if i >= len(lines):
        return None, i
    if lines[i][indent:].startswith("- "):
        return _parse_sequence(lines, i, indent)
    return _parse_mapping(lines, i, indent)


def _parse_sequence(lines, i, indent):
    items = []
    while True:
        i = _next(lines, i)
        if i >= len(lines) or _indent(lines[i]) != indent or not lines[i][indent:].startswith("- "):
            return items, i
        rest = lines[i][indent + 2:]
        if ":" in rest and not rest.lstrip().startswith(("'", '"')):
            lines = lines[:i] + [" " * (indent + 2) + rest] + lines[i + 1:]
            item, i = _parse_mapping(lines, i, indent + 2)
        else:
            item, i = _scalar(rest), i + 1
        items.append(item)


def _parse_mapping(lines, i, indent):
    mapping = {}
    while True:
        i = _next(lines, i)
        if i >= len(lines) or _indent(lines[i]) != indent or lines[i][indent:].startswith("- "):
            if i < len(lines) and _indent(lines[i]) > indent:
                raise ValueError(f"unexpected indentation at line {i + 1}: {lines[i]!r}")
            return mapping, i
        key, sep, value = lines[i][indent:].partition(":")
        if not sep:
            raise ValueError(f"expected mapping at line {i + 1}: {lines[i]!r}")
        key, value = key.strip(), value.strip()
        if value in ("|", "|-", ">"):
            i += 1
            block = []
            while i < len(lines) and (not lines[i].strip() or _indent(lines[i]) > indent):
                block.append(lines[i])
                i += 1
            while block and not block[-1].strip():
                block.pop()
            base = min((_indent(l) for l in block if l.strip()), default=0)
            mapping[key] = "\n".join(l[base:] for l in block) + "\n"
        elif value == "":
            j = _next(lines, i + 1)
            if j < len(lines) and (_indent(lines[j]) > indent or
                                   (_indent(lines[j]) == indent and lines[j][indent:].startswith("- "))):
                mapping[key], i = _parse_block(lines, j, _indent(lines[j]))
            else:
                mapping[key], i = None, i + 1
        else:
            mapping[key], i = _scalar(value), i + 1


# ------------------------------------------------------------ expressions

_TOKEN = re.compile(r"\s*(?:(?P<str>'(?:[^']|'')*')|(?P<num>-?\d+(?:\.\d+)?)|(?P<op>==|!=|&&|\|\||!|\(|\)|,)"
                    r"|(?P<ident>[A-Za-z_][A-Za-z0-9_\-]*(?:\.[A-Za-z_][A-Za-z0-9_\-]*)*))")
STATUS_FUNCTIONS = ("always", "success", "failure", "cancelled")


def _tokens(expr: str):
    pos, out = 0, []
    expr = expr.strip()
    while pos < len(expr):
        match = _TOKEN.match(expr, pos)
        if not match or match.end() == pos:
            raise ValueError(f"cannot tokenize expression at {expr[pos:]!r}")
        pos = match.end()
        kind = match.lastgroup
        out.append((kind, match.group(kind)))
    return out


def _number(value):
    if value is None:
        return 0.0
    if isinstance(value, bool):
        return 1.0 if value else 0.0
    if isinstance(value, (int, float)):
        return float(value)
    if isinstance(value, str):
        if value.strip() == "":
            return 0.0
        try:
            return float(value)
        except ValueError:
            return math.nan
    return math.nan


def loose_equal(left, right) -> bool:
    if type(left) is type(right) or (isinstance(left, str) and isinstance(right, str)):
        if isinstance(left, str):
            return left.lower() == right.lower()
        return left == right
    a, b = _number(left), _number(right)
    return not (math.isnan(a) or math.isnan(b)) and a == b


def truthy(value) -> bool:
    if value is None or value is False:
        return False
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return value != 0 and not math.isnan(value)
    if isinstance(value, str):
        return value != ""
    return True


def strip_expression(text) -> str:
    text = str(text).strip()
    if text.startswith("${{") and text.endswith("}}"):
        return text[3:-2].strip()
    return text


def has_status_function(expr: str) -> bool:
    return any(kind == "ident" and value in STATUS_FUNCTIONS for kind, value in _tokens(strip_expression(expr)))


class _Parser:
    def __init__(self, expr, context, functions):
        self.tokens = _tokens(expr)
        self.pos = 0
        self.context = context
        self.functions = functions

    def peek(self):
        return self.tokens[self.pos] if self.pos < len(self.tokens) else (None, None)

    def take(self, value=None):
        token = self.peek()
        if value is not None and token[1] != value:
            raise ValueError(f"expected {value!r}, got {token!r}")
        self.pos += 1
        return token

    def parse(self):
        value = self.or_()
        if self.pos != len(self.tokens):
            raise ValueError(f"trailing tokens: {self.tokens[self.pos:]}")
        return value

    def or_(self):
        left = self.and_()
        while self.peek()[1] == "||":
            self.take()
            right = self.and_()
            left = left if truthy(left) else right
        return left

    def and_(self):
        left = self.cmp()
        while self.peek()[1] == "&&":
            self.take()
            right = self.cmp()
            left = right if truthy(left) else left
        return left

    def cmp(self):
        left = self.unary()
        while self.peek()[1] in ("==", "!="):
            op = self.take()[1]
            right = self.unary()
            left = loose_equal(left, right) if op == "==" else not loose_equal(left, right)
        return left

    def unary(self):
        if self.peek()[1] == "!":
            self.take()
            return not truthy(self.unary())
        return self.primary()

    def primary(self):
        kind, value = self.take()
        if value == "(":
            inner = self.or_()
            self.take(")")
            return inner
        if kind == "str":
            return value[1:-1].replace("''", "'")
        if kind == "num":
            return float(value)
        if kind == "ident":
            if value in ("true", "false"):
                return value == "true"
            if value == "null":
                return None
            if self.peek()[1] == "(":
                self.take("(")
                args = []
                if self.peek()[1] != ")":
                    args.append(self.or_())
                    while self.peek()[1] == ",":
                        self.take()
                        args.append(self.or_())
                self.take(")")
                return self.call(value, args)
            return self.lookup(value)
        raise ValueError(f"unexpected token {value!r}")

    def call(self, name, args):
        if name in self.functions:
            return self.functions[name](*args)
        lowered = [str(a).lower() if a is not None else "" for a in args]
        if name == "contains":
            haystack = args[0]
            if isinstance(haystack, list):
                return any(loose_equal(item, args[1]) for item in haystack)
            return lowered[1] in lowered[0]
        if name == "startsWith":
            return lowered[0].startswith(lowered[1])
        if name == "endsWith":
            return lowered[0].endswith(lowered[1])
        raise ValueError(f"unsupported function {name}")

    def lookup(self, dotted):
        value = self.context
        for part in dotted.split("."):
            if isinstance(value, dict) and part in value:
                value = value[part]
            else:
                return None
        return value


def evaluate(expr, context: dict, functions: dict):
    return _Parser(strip_expression(expr), context, functions).parse()


# --------------------------------------------------------------- simulator


@dataclass
class Scenario:
    """一次假想的运行：事件、输入、仓库归属，以及哪些 step 会失败。"""

    event: str
    ref: str = "refs/heads/main"
    inputs: dict = field(default_factory=dict)
    head_repo: str = "Wuwan94/wanBoxForAndroid"
    repository: str = "Wuwan94/wanBoxForAndroid"
    failing_steps: set = field(default_factory=set)  # {(job_id, step_name)}
    cache_hit: bool = False


@dataclass
class JobRun:
    result: str  # success | failure | skipped
    steps: dict  # step name -> success | failure | skipped


def _job_needs(job) -> list:
    needs = job.get("needs") or []
    return [needs] if isinstance(needs, str) else list(needs)


def _base_context(workflow, scenario: Scenario) -> dict:
    dispatch_inputs = (((workflow.get("on") or workflow.get(True) or {}).get("workflow_dispatch") or {}).get("inputs") or {})
    typed, raw = {}, {}
    if scenario.event == "workflow_dispatch":
        for name, spec in dispatch_inputs.items():
            value = scenario.inputs.get(name, spec.get("default"))
            typed[name] = value
            raw[name] = ("true" if value else "false") if isinstance(value, bool) else value
    event = {"inputs": raw} if scenario.event == "workflow_dispatch" else {}
    if scenario.event == "pull_request":
        event["pull_request"] = {"head": {"repo": {"full_name": scenario.head_repo}}}
    return {
        "github": {"event_name": scenario.event, "event": event, "repository": scenario.repository,
                   "ref": scenario.ref, "token": "***"},
        "inputs": typed,
        "secrets": {"GITHUB_TOKEN": "***"},
        "runner": {"temp": "/tmp"},
        "env": {},
    }


def simulate(workflow: dict, scenario: Scenario) -> dict:
    jobs = workflow["jobs"]
    done: dict[str, JobRun] = {}
    pending = list(jobs)
    while pending:
        progressed = False
        for job_id in list(pending):
            needs = _job_needs(jobs[job_id])
            if any(n not in done for n in needs):
                continue
            done[job_id] = _run_job(job_id, jobs[job_id], {n: done[n] for n in needs}, workflow, scenario)
            pending.remove(job_id)
            progressed = True
        if not progressed:
            raise ValueError(f"unresolvable needs: {pending}")
    return done


def _run_job(job_id, job, needs, workflow, scenario) -> JobRun:
    context = _base_context(workflow, scenario)
    context["needs"] = {n: {"result": run.result} for n, run in needs.items()}
    all_needs_ok = all(run.result == "success" for run in needs.values())
    functions = {"always": lambda: True, "cancelled": lambda: False,
                 "success": lambda: all_needs_ok, "failure": lambda: any(r.result == "failure" for r in needs.values())}
    condition = job.get("if")
    if condition is None:
        should_run = all_needs_ok
    else:
        should_run = truthy(evaluate(condition, context, functions))
        if not has_status_function(condition):
            should_run = should_run and all_needs_ok
    steps = {}
    if not should_run:
        return JobRun("skipped", {s.get("name") or s.get("uses"): "skipped" for s in job.get("steps", [])})

    failed = False
    context["steps"] = {}
    for step in job.get("steps", []):
        name = step.get("name") or step.get("uses")
        step_functions = {"always": lambda: True, "cancelled": lambda: False,
                          "success": lambda: not failed, "failure": lambda: failed}
        condition = step.get("if")
        if condition is None:
            runs = not failed
        else:
            runs = truthy(evaluate(condition, context, step_functions))
            if not has_status_function(condition):
                runs = runs and not failed
        if not runs:
            outcome = "skipped"
        else:
            outcome = "failure" if (job_id, name) in scenario.failing_steps else "success"
        steps[name] = outcome
        if step.get("id"):
            outputs = {"cache-hit": "true" if scenario.cache_hit else "false"}
            conclusion = "success" if outcome == "failure" and step.get("continue-on-error") else outcome
            context["steps"][step["id"]] = {"outcome": outcome, "conclusion": conclusion, "outputs": outputs}
        if outcome == "failure" and not step.get("continue-on-error"):
            failed = True
    return JobRun("failure" if failed else "success", steps)

# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""Root 模块包的构建来源（package-manifest.json 的 build 段）。

为什么需要：sing-box 以「官方 tag + 仓库内兼容补丁」的形式构建，libcore/go.mod 必须用
`replace github.com/sagernet/sing-box => ../../sing-box-netproxy` 指向打过补丁的本地源树
（没有发布到任何 Go module 代理的 fork，也不应伪装成上游版本）。因此 `go version -m` 里该依赖
永远显示为 `(devel)` 的本地路径，revision 元数据本身不能证明二进制对应哪份源码。

build 段把能复核的事实写进包内清单：
  * singBoxVersion / singBoxPinnedCommit：nb4a.properties 与 get_source.sh 里的 tag 与 pin；
  * compatPatch：兼容补丁文件名与 SHA-256（仓库内文件，任何人可复算）；
  * singBoxSource：replace 目标路径、打完补丁后的源树内容哈希与 HEAD（构建机可得时）；
  * binaries：各二进制内嵌的 Go 工具链版本、vcs.revision / vcs.modified、sing-box 依赖行。
bundle_manager.py 合一打包前按仓库权威值核对；模块安装校验读取并检查格式。
"""
from __future__ import annotations

import hashlib
import os
import pathlib
import re
import shutil
import subprocess

REPO = pathlib.Path(__file__).resolve().parent.parent
GET_SOURCE = 'buildScript/lib/core/get_source.sh'
PATCH_DIR = 'buildScript/lib/core/patches'
SING_BOX_MODULE = 'github.com/sagernet/sing-box'


def _read(repo: pathlib.Path, rel: str) -> str:
    return (repo / rel).read_text(encoding='utf-8')


def singbox_version(repo: pathlib.Path = REPO) -> str:
    values = [line.split('=', 1)[1].strip() for line in _read(repo, 'nb4a.properties').splitlines()
              if line.startswith('SINGBOX_VERSION=')]
    if len(values) != 1 or not values[0]:
        raise ValueError('build provenance: SINGBOX_VERSION missing in nb4a.properties')
    return values[0]


def pinned_commit(repo: pathlib.Path = REPO) -> str:
    match = re.findall(r'^PINNED_COMMIT="([0-9a-f]{40})"$', _read(repo, GET_SOURCE), re.M)
    if len(match) != 1:
        raise ValueError('build provenance: PINNED_COMMIT missing in get_source.sh')
    return match[0]


def compat_patch(repo: pathlib.Path = REPO) -> dict:
    names = re.findall(r'^PATCH_FILE="\$REPO_ROOT/' + re.escape(PATCH_DIR) + r'/([A-Za-z0-9._-]+\.patch)"$',
                       _read(repo, GET_SOURCE), re.M)
    if len(names) != 1:
        raise ValueError('build provenance: PATCH_FILE missing in get_source.sh')
    data = (repo / PATCH_DIR / names[0]).read_bytes()
    return {'name': names[0], 'sha256': hashlib.sha256(data).hexdigest()}


def singbox_replace(repo: pathlib.Path = REPO) -> str:
    targets = re.findall(r'^replace ' + re.escape(SING_BOX_MODULE) + r' => (\S+)\s*$', _read(repo, 'libcore/go.mod'), re.M)
    if len(targets) != 1:
        raise ValueError('build provenance: sing-box replace missing in libcore/go.mod')
    return targets[0]


def source_tree_sha256(source: pathlib.Path) -> str:
    """打完补丁后的源树内容哈希：按路径排序的 (path, sha256(content)) 序列再取 SHA-256。

    文件集合取 git 跟踪文件 + 未忽略的未跟踪文件（补丁新增的文件也计入），与 .git 元数据无关。
    """
    listed = subprocess.run(['git', '-C', str(source), 'ls-files', '-z', '--cached', '--others', '--exclude-standard'],
                            check=True, capture_output=True).stdout
    digest = hashlib.sha256()
    for rel in sorted({p for p in listed.decode('utf-8').split('\0') if p}):
        path = source / rel
        if not path.is_file():  # 已删除但仍在索引里的文件
            continue
        digest.update(rel.encode('utf-8') + b'\0' + hashlib.sha256(path.read_bytes()).hexdigest().encode() + b'\n')
    return digest.hexdigest()


def _source_dir(repo: pathlib.Path) -> pathlib.Path | None:
    configured = os.environ.get('WANBOX_SINGBOX_SOURCE_DIR')
    candidate = pathlib.Path(configured) if configured else (repo / 'libcore' / singbox_replace(repo)).resolve()
    return candidate if (candidate / 'go.mod').is_file() else None


def singbox_source(repo: pathlib.Path = REPO) -> dict:
    info = {'replace': singbox_replace(repo), 'treeSha256': None, 'head': None}
    source = _source_dir(repo)
    if source is None:
        return info
    try:
        info['treeSha256'] = source_tree_sha256(source)
        info['head'] = subprocess.run(['git', '-C', str(source), 'rev-parse', 'HEAD'],
                                      check=True, capture_output=True, text=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        pass
    return info


def parse_go_version_m(text: str) -> dict:
    """解析 `go version -m <binary>` 输出；不是 Go 二进制（或无输出）时记为不可用。"""
    lines = text.splitlines()
    if not lines or not re.search(r': go\d', lines[0]):
        return {'available': False}
    info: dict = {'available': True, 'go': lines[0].rsplit(': ', 1)[1].strip(),
                  'vcsRevision': None, 'vcsModified': None, 'singBoxDep': None}
    for index, line in enumerate(lines):
        fields = line.strip('\t').split('\t')
        if fields[0] == 'build' and len(fields) > 1:
            key, _, value = fields[1].partition('=')
            if key == 'vcs.revision':
                info['vcsRevision'] = value
            elif key == 'vcs.modified':
                info['vcsModified'] = value == 'true'
        elif fields[0] == 'dep' and len(fields) > 2 and fields[1] == SING_BOX_MODULE:
            dep = f'{fields[1]} {fields[2]}'
            nxt = lines[index + 1].strip('\t').split('\t') if index + 1 < len(lines) else []
            if nxt and nxt[0] == '=>':
                dep += ' => ' + ' '.join(f for f in nxt[1:] if f)
            info['singBoxDep'] = dep
    return info


def binary_info(path: pathlib.Path) -> dict:
    go = shutil.which('go')
    if go is None:
        return {'available': False}
    result = subprocess.run([go, 'version', '-m', str(path)], capture_output=True, text=True)
    return parse_go_version_m(result.stdout if result.returncode == 0 else '')


def collect(binaries: dict[str, pathlib.Path], repo: pathlib.Path = REPO) -> dict:
    return {
        'singBoxVersion': singbox_version(repo),
        'singBoxPinnedCommit': pinned_commit(repo),
        'compatPatch': compat_patch(repo),
        'singBoxSource': singbox_source(repo),
        'binaries': {name: binary_info(path) for name, path in sorted(binaries.items())},
    }


def verify(build, repo: pathlib.Path = REPO) -> None:
    """合一打包/发布前的核对：build 段必须存在，且内核、pin、补丁哈希与仓库权威值一致。"""
    if not isinstance(build, dict):
        raise ValueError('build provenance missing from package manifest')
    expected = {
        'singBoxVersion': singbox_version(repo),
        'singBoxPinnedCommit': pinned_commit(repo),
        'compatPatch': compat_patch(repo),
    }
    for key, value in expected.items():
        if build.get(key) != value:
            raise ValueError(f'build provenance mismatch: {key}')
    source = build.get('singBoxSource')
    if not isinstance(source, dict) or source.get('replace') != singbox_replace(repo):
        raise ValueError('build provenance mismatch: singBoxSource')
    tree = source.get('treeSha256')
    if tree is not None and not re.fullmatch(r'[0-9a-f]{64}', str(tree)):
        raise ValueError('build provenance mismatch: singBoxSource.treeSha256')
    if set(build.get('binaries') or {}) != {'bin/rootbox', 'bin/wanboxctl'}:
        raise ValueError('build provenance mismatch: binaries')


def summary(build: dict) -> str:
    """构建日志里打印的一行摘要（不含任何秘密）。"""
    parts = [f"sing-box {build['singBoxVersion']} pin {build['singBoxPinnedCommit'][:12]}",
             f"patch {build['compatPatch']['name']} sha256 {build['compatPatch']['sha256']}",
             f"source {build['singBoxSource']['replace']} tree {build['singBoxSource']['treeSha256']}"]
    for name, info in build['binaries'].items():
        if info.get('available'):
            parts.append(f"{name} {info['go']} rev {info['vcsRevision']} modified={info['vcsModified']}")
        else:
            parts.append(f'{name} buildinfo unavailable')
    return '; '.join(parts)

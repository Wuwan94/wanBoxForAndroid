# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""Add only the already signature/identity verified release APK to a verified module."""
import argparse
import hashlib
import json
import pathlib
import zipfile
import build_provenance
from pack import CONFIG_PROTOCOL_VERSION, manifest, module_version_code

ALLOWED = {'module.prop', 'service.sh', 'customize.sh', 'installer-options.sh', 'uninstall.sh', 'README.md',
 'example.snapshot.json', 'LICENSE', 'LIBCORE-LICENSE', 'bin/rootbox', 'bin/wanboxctl',
 'webroot/index.html', 'webroot/app.mjs', 'webroot/controller.mjs', 'webroot/style.css',
 'package-manifest.json'}

def bundle(source, apk, output):
    if apk.stat().st_size > 128 * 1024 * 1024: raise ValueError('APK too large')
    with zipfile.ZipFile(source) as z:
        entries = z.infolist()
        names = {i.filename for i in entries}
        if 'module.prop' not in names:
            raise ValueError('module.prop missing from source module')
        if len(entries) != len(names) or names != ALLOWED:
            raise ValueError('unexpected module entries')
        if any(i.file_size > 128 * 1024 * 1024 for i in entries) or sum(i.file_size for i in entries) > 256 * 1024 * 1024:
            raise ValueError('module too large')
        files = {i.filename: z.read(i) for i in entries}
    module_prop = files['module.prop'].decode('utf-8')
    if [line for line in module_prop.splitlines() if line.startswith('id=')] != ['id=wanbox']:
        raise ValueError('invalid module identity')
    m = json.loads(files.pop('package-manifest.json'))
    if m['schemaVersion'] != 1 or m['withManager'] or set(m['files']) != set(files): raise ValueError('invalid manifest')
    # 配套字段缺失（旧打包器产物）或与 module.prop / 协议不一致：fail-closed。
    if m.get('configProtocol') != CONFIG_PROTOCOL_VERSION or m.get('moduleVersionCode') != module_version_code(files['module.prop']):
        raise ValueError('module bundle metadata missing or mismatched')
    for name, data in files.items():
        if m['files'][name] != {'size': len(data), 'sha256': hashlib.sha256(data).hexdigest()}: raise ValueError('checksum mismatch')
    # 复审 #2：构建来源缺失或与仓库内的内核 / pin / 兼容补丁哈希不符时 fail-closed，并原样带入合一包。
    build_provenance.verify(m.get('build'))
    with zipfile.ZipFile(apk) as z:
        if 'AndroidManifest.xml' not in z.namelist(): raise ValueError('invalid APK')
        # @author 雾晚 (B 路线): 瘦管理器（-PwanboxThin=true）不含 libgojni.so，
        # 允许 APK 完全没有 native 库；仍拒绝混入非 arm64 ABI。
        if any(i.startswith('lib/') and not i.startswith('lib/arm64-v8a/') for i in z.namelist()): raise ValueError('unexpected APK ABI')
    files['manager.apk'] = apk.read_bytes()
    files['package-manifest.json'] = manifest(files, True, m['build'])
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as z:
        for name, data in files.items(): z.writestr(name, data)

if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('--overwrite', action='store_true')
    for name in ('source', 'apk', 'output'): p.add_argument('--' + name, type=pathlib.Path, required=True)
    args = p.parse_args()
    if args.output.exists() and not args.overwrite:
        raise FileExistsError(f'output already exists (use --overwrite): {args.output}')
    bundle(args.source, args.apk, args.output)

# @author 雾晚
"""Verify the public artifact's exact ABI, compressed JNI payload and ARM64 ELF.

Default mode checks the standalone manager APK (core in the app): ARM64-only
native payload, the libgojni JNI bridge present, no duplicated module core.
Thin mode (--thin, B-route manager) checks the opposite contract: the manager
APK must carry no native libraries at all, because the core ships only inside
the root module.
"""
import inspect
import struct
import sys
import zipfile

def check(condition, message):
    """Explicit gate failure with call-site location (survives python -O)."""
    if not condition:
        caller = inspect.currentframe().f_back
        name = caller.f_code.co_filename.rsplit('/', 1)[-1]
        raise AssertionError(f"{message} (at {name}:{caller.f_lineno})")



def verify(path, thin=False):
    with zipfile.ZipFile(path) as apk:
        native = [i for i in apk.infolist() if i.filename.startswith("lib/") and i.filename.endswith(".so")]
        if thin:
            check(not native, 'thin manager APK must not contain native libraries')
            return
        check({i.filename.split('/')[1] for i in native} == {'arm64-v8a'}, 'unexpected public ABI')
        names = {i.filename for i in native}
        check('lib/arm64-v8a/libgojni.so' in names, 'manager JNI bridge is missing')
        check(not any((name.endswith('/librootbox.so') for name in names)), 'standalone module core duplicated in APK')
        for info in native:
            check(info.compress_type == zipfile.ZIP_DEFLATED, 'JNI must remain compressed for extracted Root loading')
            with apk.open(info) as lib:
                header = lib.read(20)
            check(header[:4] == b'\x7fELF' and header[4] == 2 and (header[5] == 1), 'assertion failed')
            check(struct.unpack_from('<H', header, 18)[0] == 183, 'native library is not ARM64')

if __name__ == "__main__":
    args = sys.argv[1:]
    thin = "--thin" in args
    for path in [a for a in args if a != "--thin"]:
        verify(path, thin=thin)
        if thin:
            print(f"Verified thin manager APK without native payload: {path}")
        else:
            print(f"Verified ARM64-only compressed manager JNI payload: {path}")

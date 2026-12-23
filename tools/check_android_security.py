# @author 雾晚
"""Check both source and merged manifests; fail on exposed control broadcasts."""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parents[1]
manifest = root / "app/src/main/AndroidManifest.xml"
android = "{http://schemas.android.com/apk/res/android}"

def check(condition, message):
    """Explicit gate failure (assert is stripped under python -O)."""
    if not condition:
        raise AssertionError(message)



# Exact component names, exact permissions and exact action sets; no blanket dependency exemption.
def check_exported(manifest):
    application = ET.parse(manifest).getroot().find("application")
    check(application is not None, 'missing application')
    launchers = {"NekoBoxPlus", "LightMode", "DarkMode", "OldNekoBoxPlus", "NekoBox", "Midnight", "Heavens", "BlackWhite", "Text"}
    allow = {
        ("activity", "io.nekohasekai.sagernet.ui.MainActivity"): (None, {"android.service.quicksettings.action.QS_TILE_PREFERENCES", "android.intent.action.VIEW"}),
        ("service", "io.nekohasekai.sagernet.bg.TileService"): ("android.permission.BIND_QUICK_SETTINGS_TILE", {"android.service.quicksettings.action.QS_TILE"}),
        ("receiver", "io.nekohasekai.sagernet.BootReceiver"): (None, {"android.intent.action.BOOT_COMPLETED", "android.intent.action.LOCKED_BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED"}),
        ("service", "androidx.work.impl.background.systemjob.SystemJobService"): ("android.permission.BIND_JOB_SERVICE", set()),
        ("receiver", "androidx.work.impl.diagnostics.DiagnosticsReceiver"): ("android.permission.DUMP", {"androidx.work.diagnostics.REQUEST_DIAGNOSTICS"}),
        ("receiver", "androidx.profileinstaller.ProfileInstallReceiver"): ("android.permission.DUMP", {"androidx.profileinstaller.action." + a for a in ("INSTALL_PROFILE", "SKIP_FILE", "SAVE_PROFILE", "BENCHMARK_OPERATION")}),
    }
    for name in launchers:
        allow[("activity-alias", "io.nekohasekai.sagernet.launcher." + name)] = (None, {"android.intent.action.MAIN"})
    for name in ("OwnBoxWidgetProvider", "OwnBoxWidget1x1", "OwnBoxWidget2x2", "OwnBoxWidget4x1", "OwnBoxWidget4x2"):
        allow[("receiver", "io.nekohasekai.sagernet.widget." + name)] = (None, {"android.appwidget.action.APPWIDGET_UPDATE"})
    for component in application:
        if component.tag not in {"activity", "activity-alias", "service", "receiver", "provider"}:
            continue
        # Old target SDK implicit intent-filter exports are unsafe too, even if a fixture omits exported.
        exported = component.get(android + "exported")
        if exported == "false" or (exported is None and component.find("intent-filter") is None):
            continue
        key = component.tag, component.get(android + "name")
        expected = allow.get(key)
        actual = component.get(android + "permission"), {a.get(android + "name") for a in component.findall("./intent-filter/action")}
        check(expected is not None and actual == expected, f'unauthorized exported component: {key}: {actual}')
        if component.tag == "activity-alias":
            check(component.get(android + 'targetActivity') == 'io.nekohasekai.sagernet.ui.MainActivity', f'unexpected alias target: {key}')

def check_built_variants(variants):
    for variant in variants:
        check(re.fullmatch('[a-zA-Z0-9]+', variant), 'invalid variant')
        manifests = sorted((root / "app/build/intermediates/packaged_manifests" / variant).rglob("AndroidManifest.xml"))
        check(manifests, f'No packaged manifest for {variant}; build that variant first (no source fallback)')
        for path in manifests:
            check_exported(path)
            application = ET.parse(path).getroot().find("application")
            check(application.get(android + 'networkSecurityConfig') == '@xml/network_security_config', 'merged manifest changed TLS policy')
            check(application.get(android + 'usesCleartextTraffic') != 'true', 'merged manifest enabled cleartext traffic')
            print(f"checked packaged manifest: {path.relative_to(root)}")

def main():
    variants = sys.argv[1:]
    check(variants, 'Pass built variants, e.g. ossDebug previewDebug (source-only is not a CI gate)')
    check_built_variants(variants)
    tree = ET.parse(manifest)
    app = tree.getroot().find("application")
    receivers = app.findall("receiver")
    private = [r for r in receivers if r.get(android+"name", "").endswith("WidgetControlReceiver")]
    check(len(private) == 1 and private[0].get(android + 'exported') == 'false', 'widget control must be private')
    widgets = [r for r in receivers if "OwnBoxWidget" in r.get(android+"name", "")]
    check(len(widgets) == 5, 'assertion failed')
    for receiver in widgets:
        actions = [a.get(android+"name") for a in receiver.findall("./intent-filter/action")]
        check(actions == ['android.appwidget.action.APPWIDGET_UPDATE'], actions)
    for name in ["QuickEnableShortcut", "QuickDisableShortcut", "QuickToggleShortcut"]:
        activities = [a for a in app.findall("activity") if a.get(android+"name", "").endswith("."+name)]
        check(len(activities) == 1 and activities[0].get(android + 'exported') == 'false', 'shortcut control must be private')
        matches = list((root/"app/src/main/java").rglob(name+".kt"))
        text = matches[0].read_text(encoding="utf-8")
        check('connection.connect(this, this)' in text and 'connection.disconnect(this)' in text, 'assertion failed')
        check('confirmControl' not in text and 'shortcut_control_confirm' not in text, 'assertion failed')
    db = (root/"app/src/main/java/io/nekohasekai/sagernet/database/SagerDatabase.kt").read_text(encoding="utf-8")
    check('fallbackToDestructiveMigration' not in db and 'deleteDatabase' not in db, 'assertion failed')
    security = ET.parse(root/"app/src/main/res/xml/network_security_config.xml").getroot()
    check(security.find('base-config').get('cleartextTrafficPermitted') == 'false', 'assertion failed')
    check({d.text for d in security.findall('./domain-config/domain')} == {'127.0.0.1', 'localhost'}, 'assertion failed')
    workflow = (root / ".github/workflows/verify-android.yml").read_text(encoding="utf-8")
    step_matches = list(re.finditer(r"(?m)^      - name: (.+)$", workflow))
    steps = {}
    for index, match in enumerate(step_matches):
        end = step_matches[index + 1].start() if index + 1 < len(step_matches) else len(workflow)
        steps[match.group(1)] = workflow[match.start():end]

    trusted_release = (
        "if: ${{ github.event_name == 'workflow_dispatch' || "
        "github.event.pull_request.head.repo.full_name == github.repository }}")
    for name, body in steps.items():
        if "WANBOX_KEYSTORE_" in body or "secrets.WANBOX_KEYSTORE" in body:
            check(trusted_release in body, f'release signing material is not gated: {name}')
    for name in (
        "Prepare key for the unpublished release comparison build",
        "Build and test signed release variants",
        "Measure same variant and ABI APK payload",
        "Validate release database migrations",
        "Upload release APK",
    ):
        check(trusted_release in steps[name], f'trusted-event gate missing: {name}')

    debug_tests = steps["Test debug unit suite and security contracts"]
    check('app:testOssDebugUnitTest' in debug_tests and 'app:testPreviewDebugUnitTest' in debug_tests, 'assertion failed')
    check('tools/check_android_security.py' in debug_tests, 'assertion failed')
    check('WANBOX_KEYSTORE_' not in debug_tests and 'app:assembleOssRelease' not in debug_tests, 'assertion failed')
    debug_emulator = steps["Validate database migrations and external control (debug)"]
    check('app:connectedOssDebugAndroidTest' in debug_emulator, 'assertion failed')
    check('WANBOX_KEYSTORE_' not in debug_emulator, 'assertion failed')
    print("Manifest, migration, TLS and fork-safe CI signing-boundary checks passed")

    check('verify_external_control.sh' in debug_emulator, 'assertion failed')
    check('verify_launcher_shortcuts.sh' not in debug_emulator, 'assertion failed')
    check('verify_launcher_shortcuts.sh' in steps['Validate release database migrations'], 'assertion failed')
    check('ossDebugAndroidTest -name' in debug_emulator, 'assertion failed')
    check('ossReleaseAndroidTest -name' in steps['Validate release database migrations'], 'assertion failed')

if __name__ == "__main__":
    main()

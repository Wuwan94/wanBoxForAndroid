include(":app")
include(":core-contracts", ":core-domain", ":core-testing")
// @author 雾晚: the core modules live under core/<name>; without these mappings Gradle used
// empty <root>/core-* directories and `:core-domain:test` reported NO-SOURCE (never ran).
project(":core-contracts").projectDir = file("core/contracts")
project(":core-domain").projectDir = file("core/domain")
project(":core-testing").projectDir = file("core/testing")
rootProject.name = "NB4A"

// phase2: Macrobenchmark / Baseline Profile module, opt-in only (-PwanboxBenchmark=true) so the
// default, CI and release builds never depend on benchmark artifacts.
if (startParameter.projectProperties["wanboxBenchmark"] == "true") include(":benchmark")

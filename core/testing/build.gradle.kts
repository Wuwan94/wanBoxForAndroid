// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
dependencies {
    api(project(":core-contracts"))
    testImplementation("junit:junit:4.13.2")
}

kotlin {
    jvmToolchain(17)
}

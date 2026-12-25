/*
 * Copyright (c) 2026, OldBlood
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

import java.security.MessageDigest

// OldBlood.jar: no dependencies, Java 11+, the one oldblood.properties setting and the art bundled.
plugins {
    java
}

// The launcher's own version: shown to players and written into bootstrap.json's "launcher" entry.
// Launchers update themselves whenever the published OldBlood.jar differs from theirs (by SHA-256), so
// bumping this is for people, not for the update check.
val launcherVersion = "1.3"

// Tests only; OldBlood.jar itself still has no dependencies.
dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    // no window is ever opened: the choosing box is painted into a picture (build/chooser/*.png)
    systemProperty("java.awt.headless", "true")
    // the launcher's folder in tests: never the player's real .oldblood
    systemProperty("oldblood.home", layout.buildDirectory.dir("test-home").get().asFile.path)
    systemProperty("oldblood.chooser.pictures", layout.buildDirectory.dir("chooser").get().asFile.path)
}

tasks.processResources {
    from(rootProject.file("oldblood.properties"))
    from(rootProject.file("oldblood/art/icon.png"))
    from(rootProject.file("oldblood/art/banner.png"))
    from(rootProject.file("LICENSE")) { into("META-INF") }
}

tasks.jar {
    archiveFileName = "OldBlood.jar"
    manifest {
        attributes["Main-Class"] = "oldblood.launcher.Launcher"
        attributes["Implementation-Title"] = "OldBlood launcher"
        attributes["Implementation-Version"] = launcherVersion
    }
}

// build/libs/OldBlood.json: { version, size, sha256 } of OldBlood.jar, for bootstrap.json (:client:oldbloodClientFiles).
// The jar is reproducible (fixed timestamps and file order), so its SHA-256 only changes when the launcher does.
tasks.register("oldbloodLauncherInfo") {
    dependsOn(tasks.jar)
    inputs.files(tasks.jar)
    val info = layout.buildDirectory.file("libs/OldBlood.json")
    outputs.file(info)
    doLast {
        val jar = tasks.jar.get().archiveFile.get().asFile
        val sha = MessageDigest.getInstance("SHA-256").digest(jar.readBytes()).joinToString("") { "%02x".format(it) }
        info.get().asFile.writeText("{\"version\": \"$launcherVersion\", \"size\": ${jar.length()}, \"sha256\": \"$sha\"}")
    }
}

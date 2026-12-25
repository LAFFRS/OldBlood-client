/*
 * Copyright (c) 2024, LlemonDuck <napkinorton@gmail.com>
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

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Instant

plugins {
    java
    `java-library`
    `maven-publish`
    pmd
    alias(libs.plugins.lombok)

    id("net.runelite.runelite-gradle-plugin.assemble")
    id("net.runelite.runelite-gradle-plugin.index")
    id("net.runelite.runelite-gradle-plugin.jarsign")
}

lombok.version = libs.versions.lombok.get()

java {
    withJavadocJar()
    withSourcesJar()
}

dependencies {
    api("net.runelite:runelite-api:${project.version}")
    implementation(project(":jshell"))
    // OldBlood Voice: Opus voice frames, the same codec the browser uses through WebCodecs.
    implementation(libs.concentus)
    runtimeOnly("net.runelite:injected-client:${project.version}")

    api(libs.rl.http.api)
    api(libs.rl.discord)
    api(libs.rl.awt)
    compileOnly(libs.rl.orange)
    runtimeOnly(libs.rl.jagexauth)

    api(libs.slf4j.api)
    api(libs.logback.classic) {
        exclude("org.slf4j", "slf4j-api")
    }
    api(libs.jopt)
    api(libs.guava) {
        exclude("com.google.code.findbugs", "jsr305")
        exclude("com.google.errorprone", "error_prone_annotations")
        exclude("com.google.j2objc", "j2objc-annotations")
        exclude("org.codehaus.mojo", "animal-sniffer-annotations")
    }
    api(variantOf(libs.guice.core) { classifier("no_aop") }) {
        exclude("com.google.guava", "guava")
    }
    api(libs.gson)
    api(libs.flatlaf.core)
    implementation(libs.flatlaf.extras)
    api(libs.commons.text)
    api(libs.jna.core)
    api(libs.jna.platform)
    api(libs.findbugs)
    compileOnly(libs.jetbrains.annotations)
    api(libs.protobuf)
    api(libs.lwjgl.core)
    api(libs.lwjgl.opengl)
    api(libs.lwjgl.opencl)

    for (platform in listOf(
        "linux",
        "linux-arm64",
        "macos",
        "macos-arm64",
        "windows-x86",
        "windows",
        "windows-arm64",
    )) {
        runtimeOnly(variantOf(libs.lwjgl.core) { classifier("natives-$platform") })
        runtimeOnly(variantOf(libs.lwjgl.opengl) { classifier("natives-$platform") })
    }

    testImplementation(libs.junit)
    testImplementation(libs.hamcrest)
    testImplementation(libs.mockito)
    testImplementation(libs.guice.testlib)
    testImplementation(libs.guice.grapher)
    testImplementation(libs.okhttp.mockserver)
}

val shadowJar = tasks.register<Jar>("shadowJar") {
    dependsOn(configurations.runtimeClasspath)
    manifest {
        attributes["Main-Class"] = "net.runelite.client.RuneLite"
    }

    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    from(sourceSets.main.get().output)
    from(configurations.runtimeClasspath.map { it.map { if (it.isDirectory) it else zipTree(it) } })

    exclude(
        "META-INF/INDEX.LIST",
        "META-INF/*.SF",
        "META-INF/*.DSA",
        "META-INF/*.RSA",
        "**/module-info.class"
    )

    group = BasePlugin.BUILD_GROUP
    archiveClassifier = "shadow"
    archiveFileName = project.name + "-" + project.version + "-shaded.jar"
}
tasks.assemble { dependsOn(shadowJar) }

publishing {
    publications {
        create<MavenPublication>("runelite-client") {
            from(components["java"])
            artifact(shadowJar) { classifier = "shaded" }
        }
    }
}

val assemble = tasks.withType<net.runelite.gradle.assemble.AssembleTask> {
    scriptDirectory = file("src/main/scripts")
    outputDirectory = sourceSets.main.map { File(it.output.resourcesDir, "runelite") }
    longSupport = true
}

tasks.withType<net.runelite.gradle.index.IndexTask> {
    archiveOverlayDirectory = assemble.single().outputDirectory
    indexFile = archiveOverlayDirectory.file("index")
}

tasks.processResources {
    inputs.property("projectVersion", project.version)

    val commit = ByteArrayOutputStream()
    exec {
        commandLine("git", "rev-parse", "--short=7", "HEAD")
        standardOutput = commit
    }

    val dirty = ByteArrayOutputStream()
    exec {
        commandLine("git", "status", "--short")
        standardOutput = dirty
    }

    filesMatching("net/runelite/client/runelite.properties") {
        filter { it.replace("\${project.version}", project.version.toString()) }
        filter { it.replace("\${git.commit.id.abbrev}", commit.toString().trim()) }
        filter { it.replace("\${git.dirty}", dirty.toString().isNotBlank().toString()) }
    }
}

tasks.compileJava {
    options.isFork = true
}

// OldBlood: the one server-address setting (runelite-client/oldblood.properties) goes into the client.
tasks.processResources {
    from(rootProject.file("oldblood.properties")) {
        into("net/runelite/client/oldblood")
    }
    // the OldBlood login screen picture (oldblood/art/login-screen.png)
    // and its moving version: each scene's packed pictures and the logo drawn on them
    from(rootProject.file("oldblood/art")) {
        include("login-screen.png", "login-logo.png", "login-tick-*.png", "login-*.frames", "opening-*")
        into("net/runelite/client/plugins/oldblood")
    }
}

// OldBlood: the files the launcher downloads, laid out for server/data/client-files/client/:
// repository/<jar> for the client and each runtime library, and bootstrap.json listing them with
// their sizes and SHA-256, so the launcher only downloads what changed.
val oldbloodClientFiles = tasks.register("oldbloodClientFiles") {
    group = BasePlugin.BUILD_GROUP
    description = "Builds the OldBlood client files the launcher downloads"
    dependsOn(tasks.jar, configurations.runtimeClasspath, ":launcher:oldbloodLauncherInfo")
    val outDir = layout.buildDirectory.dir("oldblood/client")
    // OldBlood.jar's { version, size, sha256 }: launchers compare themselves with it and update themselves.
    val launcherInfo = rootProject.file("oldblood-launcher/build/libs/OldBlood.json")
    inputs.files(tasks.jar)
    inputs.files(configurations.runtimeClasspath)
    inputs.file(launcherInfo)
    outputs.dir(outDir)
    doLast {
        val out = outDir.get().asFile
        val repo = File(out, "repository")
        project.delete(out)
        repo.mkdirs()
        val jars = listOf(tasks.jar.get().archiveFile.get().asFile) + configurations.runtimeClasspath.get().files.filter { it.isFile && it.name.endsWith(".jar") }
        val artifacts = StringBuilder()
        val seen = HashSet<String>()
        for (jar in jars) {
            require(seen.add(jar.name.lowercase())) { "two runtime jars are both called ${jar.name}" }
            val copy = File(repo, jar.name)
            jar.copyTo(copy, overwrite = true)
            val digest = MessageDigest.getInstance("SHA-256").digest(copy.readBytes())
            val sha = digest.joinToString("") { "%02x".format(it) }
            if (artifacts.isNotEmpty()) artifacts.append(",\n")
            artifacts.append("    {\"name\": \"${copy.name}\", \"size\": ${copy.length()}, \"sha256\": \"$sha\"}")
        }
        val built = Instant.now().toString()
        File(out, "bootstrap.json").writeText(
            "{\n" +
            "  \"version\": \"${project.version}\",\n" +
            "  \"built\": \"$built\",\n" +
            "  \"mainClass\": \"net.runelite.client.RuneLite\",\n" +
            "  \"jvmArgs\": [\"-Xmx2048m\", \"-Xss2m\", \"-XX:CompileThreshold=1500\", \"-Dsun.java2d.noddraw=true\"],\n" +
            "  \"clientArgs\": [],\n" +
            "  \"launcher\": ${launcherInfo.readText().trim()},\n" +
            "  \"artifacts\": [\n$artifacts\n  ]\n" +
            "}\n")
        logger.lifecycle("OldBlood client files: ${jars.size} jars in $out")
    }
}

tasks.jar {
    exclude("**/.clang-format")
}

pmd {
    toolVersion = "7.2.0"
    ruleSetFiles("./pmd-ruleset.xml")
    isConsoleOutput = true
    incrementalAnalysis = true
    isIgnoreFailures = false
    threads = Runtime.getRuntime().availableProcessors()
}
tasks.pmdMain {
    exclude("**/RuntimeTypeAdapterFactory.java")
    exclude("**/net/runelite/client/party/Party.java")
}
tasks.pmdTest { enabled = false }

tasks.checkstyleMain {
    exclude("net/runelite/client/util/RuntimeTypeAdapterFactory.java") // vendored
    exclude("net/runelite/client/party/Party.java") // generated by protobuf
}

tasks.withType<Test> {
    systemProperty("glslang.path", providers.gradleProperty("glslangPath").getOrElse(""))
}

tasks.javadoc {
    title = "RuneLite Client ${project.version} API"
}

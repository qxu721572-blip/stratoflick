import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootEnvSpec

plugins {
    kotlin("multiplatform") version "2.5.0"
}

group = "dev.stratoflick"
version = "1.0.0"

kotlin {
    jvmToolchain(21)

    // Browser build: the game. Compiled as one whole-program UMD file and inlined into a single HTML page,
    // so the booth build runs from a USB stick with no server and no network.
    js {
        outputModuleName.set("stratoflick")
        nodejs()
        binaries.executable()
        compilerOptions {
            freeCompilerArgs.add("-Xir-output-granularity=whole-program")
        }
    }

    // JVM build: the same game core, used for unit/soak tests and to render the demo video frame-by-frame.
    jvm()

    sourceSets {
        jsMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-browser:0.6.1")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Use the Node.js already installed on the machine instead of downloading one.
plugins.withType<NodeJsRootPlugin> { the<NodeJsEnvSpec>().download.set(false) }
plugins.withType<YarnPlugin> { the<YarnRootEnvSpec>().download.set(false) }

// Inline the compiled game into dist/stratoflick.html (and dist/index.html for web hosting).
val assembleWeb by tasks.registering {
    group = "stratoflick"
    description = "Builds the single-file offline booth build into dist/."
    dependsOn("jsProductionExecutableCompileSync")
    val jsDir = layout.buildDirectory.dir("compileSync/js/main/productionExecutable/kotlin")
    val template = layout.projectDirectory.file("web/template.html")
    val outDir = layout.projectDirectory.dir("dist")
    inputs.dir(jsDir)
    inputs.file(template)
    outputs.dir(outDir)
    doLast {
        // Kotlin/JS emits one UMD file per module; inline them all, dependencies first, as plain scripts.
        val dir = jsDir.get().asFile
        val order = listOf(
            "kotlin-kotlin-stdlib.js",
            "kotlin_org_jetbrains_kotlin_kotlin_dom_api_compat.js",
            "kotlinx-browser.js",
            "stratoflick.js"
        )
        val found = dir.listFiles { f -> f.name.endsWith(".js") }!!.map { it.name }.toSet()
        check(found.all { it in order }) { "Unexpected JS module(s): ${found - order.toSet()}" }
        val scripts = order.filter { it in found }.joinToString("\n") { name ->
            val js = dir.resolve(name).readText()
                .replace(Regex("""//# sourceMappingURL=.*"""), "")
                .replace("</script", "<\\/script")
            "<script>\n$js\n</script>"
        }
        val html = template.asFile.readText().replace("<script>\n/*__GAME_JS__*/\n</script>", scripts)
        check(!html.contains("__GAME_JS__") && html.contains("kotlinx-browser")) { "template marker missing" }
        val out = outDir.asFile.apply { mkdirs() }
        out.resolve("stratoflick.html").writeText(html)
        out.resolve("index.html").writeText(html)
        println("Wrote ${out.resolve("stratoflick.html")} (${html.length / 1024} KB)")
    }
}

// Renders the demo video with the game's own engine (needs ffmpeg on PATH).
val renderVideo by tasks.registering(JavaExec::class) {
    group = "stratoflick"
    description = "Renders the demo video (video/stratoflick-demo.mp4) from the JVM build of the game."
    dependsOn("jvmMainClasses")
    val jvm = kotlin.jvm()
    classpath = files(
        jvm.compilations["main"].output.allOutputs,
        jvm.compilations["main"].runtimeDependencyFiles,
    )
    mainClass.set("stratoflick.VideoDirectorKt")
    workingDir = projectDir
    args = (project.findProperty("videoArgs") as String?)?.split(" ") ?: emptyList()
}

// Renders key screens to PNG for review (build/snapshots).
val snapshots by tasks.registering(JavaExec::class) {
    group = "stratoflick"
    description = "Renders key game screens to build/snapshots/*.png using the JVM build."
    dependsOn("jvmMainClasses")
    val jvm = kotlin.jvm()
    classpath = files(
        jvm.compilations["main"].output.allOutputs,
        jvm.compilations["main"].runtimeDependencyFiles,
    )
    mainClass.set("stratoflick.SnapshotsKt")
    workingDir = projectDir
}

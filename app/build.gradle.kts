import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val moduleId = "syskil"
val moduleName = "Syskil"
val moduleVersion = "1.0.0"
val moduleVersionCode = 1

/** Xposed entry point, shared with META-INF/xposed/java_init.list. */
val xposedInit = "io.syskil.module.SyskilInit"
/** Xposed scope the packaged module declares; the app rewrites it per install. */
val xposedScope = listOf("android", "io.syskil")

/* Optional release signing: -Psyskil.keystore=<path> or $SYSKIL_KEYSTORE. */
val releaseKeystore = (project.findProperty("syskil.keystore") as String?)
    ?: System.getenv("SYSKIL_KEYSTORE")


android {
    namespace = "io.syskil"
    compileSdk {
        version = release(37)
    }
    defaultConfig {
        applicationId = "io.syskil"
        minSdk = 26
        targetSdk = 36
        versionCode = moduleVersionCode
        versionName = moduleVersion
        buildConfigField("String", "MODULE_ID", "\"$moduleId\"")
        buildConfigField("String", "MODULE_VERSION", "\"$moduleVersion\"")
        buildConfigField("String", "XPOSED_INIT", "\"$xposedInit\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = false
    }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = project.findProperty("syskil.storePassword") as String?
                    ?: System.getenv("SYSKIL_STORE_PASSWORD")
                keyAlias = project.findProperty("syskil.keyAlias") as String?
                    ?: System.getenv("SYSKIL_KEY_ALIAS")
                keyPassword = project.findProperty("syskil.keyPassword") as String?
                    ?: System.getenv("SYSKIL_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
    /* A single APK: no split by abi/density needed, keeps the Magisk zip small. */
    splits { abi { isEnable = false } }
    /* Xposed module manifest, packaged into the APK itself so LSPosed can
     * install the APK directly without the Magisk zip. */
    sourceSets["main"].assets.srcDirs("src/main/assets")
    /* Xposed manifests are injected into the APK by the LSPosed plugin below;
     * keeping them under assets/ would let AGP fold META-INF into a signed
     * manifest and drop java_init.list. */
}

dependencies {
    /* Xposed API, compiled from third_party/lsposed-api-src by :xposed-api.
     * compileOnly: the framework injects these classes at runtime; packaging
     * them would break loading and trip Xposed-aware integrity checks. */
    compileOnly(project(":xposed-api"))

    testImplementation("junit:junit:4.13.2")

    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}

/* ------------------------------------------------------------------------
 * Magisk / KernelSU / LSPosed module packaging
 * ---------------------------------------------------------------------- */
val moduleOut = layout.buildDirectory.dir("outputs/module")

tasks.register("generateModuleFiles") {
    val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    dependsOn("injectXposedManifest")
    val outDir = moduleOut
    doLast {
        val src = apk.get().asFile
        check(src.exists()) { "APK not found: $src" }
        val out = outDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        src.copyTo(out.resolve("module.apk"), overwrite = true)
        out.resolve("module.prop").writeText(
            """
            id=$moduleId
            name=$moduleName
            version=$moduleVersion
            versionCode=$moduleVersionCode
            author=Syskil
            description=System camera / microphone / network control for chosen apps (LSPosed + root).
            updateJson=
            """.trimIndent() + "\n"
        )
        val xposed = out.resolve("META-INF/xposed").apply { mkdirs() }
        xposed.resolve("java_init.list").writeText("$xposedInit\n")
        xposed.resolve("scope.list").writeText(xposedScope.joinToString("\n") + "\n")
        val riru = out.resolve("meta-inf/com/google/android").apply { mkdirs() }
        riru.resolve("xposed_init").writeText("$xposedInit\n")
        val script = file("src/main/assets/script/post-fs-data.sh").readText()
        out.resolve("post-fs-data.sh").writeText(script)
        out.resolve("post-fs-data.sh").setExecutable(true)
    }
}

tasks.register<Zip>("packageModule") {
    dependsOn("generateModuleFiles")
    from(moduleOut)
    archiveFileName.set("$moduleId-$moduleVersion.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs"))
}

/*
 * LSPosed manifest layout. AGP folds assets/META-INF into the signed manifest
 * and DROPS java_init.list, so the files are kept outside assets and injected
 * into the finished APK below (coexist with AGP 8/9, no packaging API needed).
 */
val xposedManifestSrc = layout.projectDirectory.dir("src/main/module-manifest")

/* Must also run after installDebug; otherwise the installer could see an
 * APK without the Xposed manifest between assembleDebug and this task. */
tasks.register("injectXposedManifest") {
    dependsOn("assembleDebug")
    mustRunAfter("installDebug")
    val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    val manifestDir = xposedManifestSrc
    doLast {
        val apk = apkFile.get().asFile
        val entries = manifestDir.asFile.walkTopDown().filter { it.isFile }.associateBy {
            it.relativeTo(manifestDir.asFile).path.replace(File.separatorChar, '/')
        }
        /* `jar uf` needs a leading META-INF/MANIFEST.MF to know the update
         * target and silently writes nothing here, so rewrite the zip: stream
         * every entry through, then append the Xposed manifest files. */
        val tmp = File(apk.parentFile, apk.name + ".injected")
        ZipFile(apk).use { zin ->
            ZipOutputStream(tmp.outputStream().buffered()).use { zout ->
                for (e in zin.entries()) {
                    if (entries.containsKey(e.name)) continue
                    zout.putNextEntry(ZipEntry(e.name).apply {
                        time = e.time
                        if (e.comment != null) comment = e.comment
                    })
                    if (!e.isDirectory) zin.getInputStream(e).use { it.copyTo(zout) }
                    zout.closeEntry()
                }
                for ((name, f) in entries) {
                    zout.putNextEntry(ZipEntry(name).apply { time = f.lastModified() })
                    f.inputStream().use { it.copyTo(zout) }
                    zout.closeEntry()
                }
            }
        }
        if (!tmp.renameTo(apk) && apk.exists()) {
            tmp.copyTo(apk, overwrite = true)
            tmp.delete()
        }
    }
}

tasks.register("verifyModuleApk") {
    dependsOn("injectXposedManifest")
    doLast {
        val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        ZipFile(apkFile).use { zf ->
            val names = zf.entries().toList().map { it.name }
            check(names.contains("META-INF/xposed/java_init.list")) { "missing META-INF/xposed/java_init.list" }
            val init = zf.getInputStream(zf.getEntry("META-INF/xposed/java_init.list")).readBytes().toString(Charsets.UTF_8)
            check(init.contains("io.syskil.module.SyskilInit")) { "java_init.list points at the wrong class: " + init }
            check(names.contains("classes.dex")) { "missing classes.dex" }
            check(names.none { it.startsWith("de/robv/android/xposed/") }) { "Xposed API leaked into the APK" }
        }
        println("verifyModuleApk: OK (" + apkFile.length() + " bytes)")
    }
}

import java.util.zip.ZipEntry
import java.util.zip.ZipFile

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
val xposedScope = listOf("android", "io.syskil")

val releaseKeystore = (project.findProperty("syskil.keystore") as String?)
    ?: System.getenv("SYSKIL_KEYSTORE")

android {
    namespace = "io.syskil"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "io.syskil"
        minSdk = 26
        targetSdk = 35
        versionCode = moduleVersionCode
        versionName = moduleVersion
        buildConfigField("String", "MODULE_ID", "\"$moduleId\"")
        buildConfigField("String", "MODULE_VERSION", "\"$moduleVersion\"")
        buildConfigField("String", "XPOSED_INIT", "\"$xposedInit\"")
    }
    buildFeatures {
        compose = true
        buildConfig = true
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
}

dependencies {
    compileOnly(files(layout.buildDirectory.dir("xposed-api/classes")))
    /* Kotlin 2.2 no longer pulls the stdlib implicitly for Compose-only apps;
     * the few Kotlin files (Activity + screens) need it to link. */
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.2.20")
    testImplementation("junit:junit:4.13.2")
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

/* ------------------------------------------------------------------------
 * Xposed API: compile the vendored sources (third_party/lsposed-api-src) with
 * plain javac into a class dir used as compileOnly. Gradle 9 does not inject
 * the Android platform classes, so android.jar is on the javac classpath.
 * ---------------------------------------------------------------------- */
val sdkRoot = providers.provider {
    System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: ""
}
fun androidJar(): File {
    val root = sdkRoot.get()
    check(root.isNotEmpty()) { "ANDROID_HOME / ANDROID_SDK_ROOT is not set" }
    return file("$root/platforms/android-35/android.jar")
}
val apiClasses = layout.buildDirectory.dir("xposed-api/classes")

val xposedApi = tasks.register<JavaCompile>("xposedApi") {
    /* Plain javac instead of a java source set: Gradle 9 compiles java
     * sources without the Android platform on the classpath, so android.jar
     * has to be supplied explicitly. Fakes are filtered out afterwards. */
    val apiSrc = fileTree("../third_party/lsposed-api-src") { include("**/*.java") }
    val fakeSrc = fileTree("fakesrc") { include("**/*.java") }
    source(apiSrc, fakeSrc)
    classpath = files(project.provider { androidJar() })
    destinationDirectory.set(apiClasses)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-nowarn", "-proc:none"))
    doLast {
        val keep = listOf("de/robv/", "android/app/AndroidAppHelper")
        apiClasses.get().asFile.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(apiClasses.get().asFile).invariantSeparatorsPath
            if (keep.none { rel.startsWith(it) }) f.delete()
        }
    }
}
tasks.named("preBuild") { dependsOn(xposedApi) }

/* ------------------------------------------------------------------------
 * Magisk / KernelSU / LSPosed module packaging
 * ---------------------------------------------------------------------- */
val moduleOut = layout.buildDirectory.dir("outputs/module")

tasks.register("generateModuleFiles") {
    val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    dependsOn("assembleDebug")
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
        for (name in listOf("post-fs-data.sh", "customize.sh")) {
            file("src/main/assets/script/" + name).copyTo(out.resolve(name), overwrite = true)
            out.resolve(name).setExecutable(true)
        }
    }
}

tasks.register<Zip>("packageModule") {
    dependsOn("generateModuleFiles")
    from(moduleOut)
    archiveFileName.set("$moduleId-$moduleVersion.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs"))
}

tasks.register("verifyModuleApk") {
    dependsOn("assembleDebug")
    doLast {
        val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        ZipFile(apkFile).use { zf ->
            val names = zf.entries().toList().map { it.name }
            check(names.contains("classes.dex")) { "missing classes.dex" }
            check(names.none { it.startsWith("de/robv/android/xposed/") }) { "Xposed API leaked into the APK" }
        }
        println("verifyModuleApk: OK (" + apkFile.length() + " bytes)")
    }
}

/* javac: make sure the Xposed API classes exist before compiling sources. */
tasks.withType<JavaCompile>().configureEach {
    if (name.startsWith("compile") && !name.startsWith("compileDebugInstant")) {
        dependsOn(xposedApi)
    }
}

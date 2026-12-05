/* Compiles the vendored LSPosed / Xposed API sources (third_party/lsposed-api-src)
 * into a javac-consumable jar. The app depends on this project with
 * `compileOnly`, which is the same role the official api-82.jar plays but
 * reproducible without network access to a release asset.
 *
 * fakesrc/ holds minimal stand-ins for LSPosed internals that the API sources
 * only touch from method bodies (org.lsposed.*, libxposed, commons-lang3).
 * They are compiled here and filtered out of the jar.
 */
plugins {
    java
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val androidJar = providers.provider {
    val sdk = (project.findProperty("sdk.dir") as String?)
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: error("ANDROID_HOME / ANDROID_SDK_ROOT is not set")
    file("$sdk/platforms/android-37.0/android.jar")
}

dependencies {
    compileOnly(files(androidJar))
}

sourceSets {
    main {
        java.srcDir("../third_party/lsposed-api-src")
        java.srcDir("fakesrc")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-nowarn", "-proc:none"))
}

/* Ship only what a module can call: de.robv.* and AndroidAppHelper. The
 * fakes in fakesrc compile into the same classes dir, so the jar filters them
 * by package. One jar replaces java.`s default one. */
val apiJar = tasks.register<Jar>("apiJar") {
    dependsOn(tasks.named("classes"))
    archiveBaseName.set("lsposed-api")
    from(layout.buildDirectory.dir("classes/java/main")) {
        include("de/robv/**")
        include("android/app/AndroidAppHelper*")
    }
}

artifacts {
    add("apiElements", apiJar.flatMap { it.archiveFile }) { builtBy(apiJar) }
    add("runtimeElements", apiJar.flatMap { it.archiveFile }) { builtBy(apiJar) }
}

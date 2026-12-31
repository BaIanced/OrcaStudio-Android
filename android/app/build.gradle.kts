import java.util.Properties
import javax.inject.Inject
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val orcaBuildRoot = rootProject.extra["orcaBuildRoot"] as String
val orcaSrc = rootProject.file("../src-orca")

// Upstream OrcaSlicer version and commit, shown in the app's about section (see UPSTREAM.md).
val orcaVersion: String = Regex("""SoftFever_VERSION\s+"([^"]+)"""")
    .find(File(orcaSrc, "version.inc").takeIf { it.exists() }?.readText().orEmpty())?.groupValues?.get(1) ?: "unknown"
val orcaCommit: String = providers.exec {
    commandLine("git", "-C", orcaSrc.path, "rev-parse", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim().ifEmpty { "unknown" }
val sourceUrl: String = providers.gradleProperty("orca.sourceUrl")
    .getOrElse("https://github.com/BaIanced/OrcaStudio-Android")

// Release signing: android/key.properties (storeFile, storePassword, keyAlias, keyPassword), never
// committed. Without it, release builds are signed with the debug key.
val keystoreProperties = Properties().apply {
    rootProject.file("key.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "app.orcaandroid"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Same NDK as CI (NDK_VERSION in .github/workflows/android-apk.yml).
    ndkVersion = "28.2.13676358"

    defaultConfig {
        // Own id so this build installs next to (and never collides with) cl1x's signed Orca-Android.
        applicationId = "io.github.baianced.orcastudio_android"
        minSdk = 29
        targetSdk = 36
        // Updates need a rising code: CI uses the run number, local builds keep 3.
        versionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").map { it.toInt() }.getOrElse(3)
        // CI builds carry their run number ("0.2.0-r23", as the APK file name), so About tells test builds apart.
        versionName = "0.2.0" + providers.environmentVariable("GITHUB_RUN_NUMBER").map { "-r$it" }.getOrElse("")
        // The native core is only built for arm64.
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "ORCA_VERSION", "\"$orcaVersion\"")
        buildConfigField("String", "ORCA_COMMIT", "\"$orcaCommit\"")
        buildConfigField("String", "SOURCE_URL", "\"$sourceUrl\"")
        // Commit the CI build was made from, so "Source code" opens that exact tree. The android-v<ver> release tag
        // only exists for main builds; local builds (no GITHUB_SHA) open the repository instead.
        buildConfigField("String", "SOURCE_COMMIT", "\"${providers.environmentVariable("GITHUB_SHA").getOrElse("")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            keystoreProperties.getProperty("storeFile")?.let { storeFile = rootProject.file(it) }
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // Never fall back to the debug key for a build that ships from main.
            if (System.getenv("GITHUB_REF") == "refs/heads/main" && keystoreProperties.isEmpty) {
                throw GradleException("release key missing on main")
            }
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystoreProperties.isEmpty) "debug" else "release")
        }
        debug {
            // Installs next to a release build. scripts/engine_test.sh uses its own suffix, so a test run
            // never installs over an app with user data.
            applicationIdSuffix = providers.gradleProperty("orca.debugIdSuffix").getOrElse(".debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // The vendor archives are already deflated.
        noCompress += "zip"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Recomposition audit (docs/PERFORMANCE.md): `-Porca.composeReports=true` writes the Compose
// compiler's stability reports and metrics to <build>/compose-reports.
if (providers.gradleProperty("orca.composeReports").orNull == "true") {
    composeCompiler {
        reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
        metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
    }
}

/** Runs android/scripts/pack_resources.py to turn src-orca/resources into app assets. */
abstract class PackOrcaAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: ConfigurableFileCollection

    @get:Input
    abstract val resourcesRoot: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val tabCpp: RegularFileProperty

    @get:InputFile
    abstract val script: RegularFileProperty

    /** The Python to run it with (`orca.python`, e.g. `python` on Windows, where `python3` is a Store stub). */
    @get:Input
    abstract val python: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @TaskAction
    fun pack() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        execOps.exec {
            commandLine(
                python.get(), script.get().asFile.path,
                "--resources", resourcesRoot.get(),
                "--assets", out.path,
                "--tab-cpp", tabCpp.get().asFile.path,
            )
        }
    }
}

val packOrcaAssets = tasks.register<PackOrcaAssets>("packOrcaAssets") {
    // scripts/engine_test.sh stages the assets of a CI APK instead of packing them.
    enabled = !providers.gradleProperty("orca.prebuiltAssets").isPresent
    val res = File(orcaSrc, "resources")
    resourcesRoot.set(res.path)
    resources.from(fileTree(res) {
        include("profiles/**", "info/**", "flush/**", "filament_mixing/**", "printers/**", "custom_gcodes/**", "shapes/**", "calib/**", "handy_models/**",
            "cert/printer.cer")
    })
    script.set(rootProject.file("scripts/pack_resources.py"))
    python.set(providers.gradleProperty("orca.python").orElse("python3"))
    tabCpp.set(File(orcaSrc, "src/slic3r/GUI/Tab.cpp"))
    // No translation catalogs: the app is English only (the 20 desktop .po catalogs were 6.1 MB of the APK).
    // The layout extractor is a second script the packer runs.
    inputs.file(rootProject.file("scripts/extract_settings_layout.py"))
}

/** Copies THIRD_PARTY_NOTICES.md into the assets, where the Open-source licences screen reads it. */
abstract class CopyNotices : DefaultTask() {
    @get:InputFile abstract val notices: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        notices.get().asFile.copyTo(File(outputDir.get().asFile, "THIRD_PARTY_NOTICES.md"), overwrite = true)
    }
}

val copyNotices = tasks.register<CopyNotices>("copyThirdPartyNotices") {
    notices.set(rootProject.file("../THIRD_PARTY_NOTICES.md"))
}

androidComponents {
    onVariants { variant ->
        // A generated source directory, so every task that reads the assets (merge, lint) depends on the copy.
        variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyNotices::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(packOrcaAssets, PackOrcaAssets::outputDir)
        // android/build.sh stages the stripped liborca_jni.so here.
        variant.sources.jniLibs?.addStaticSourceDirectory("$orcaBuildRoot/jniLibs")
        // android/scripts/stage_python.py stages the Python standard library here.
        variant.sources.assets?.addStaticSourceDirectory("$orcaBuildRoot/python-assets")
        // CI stages libopenscad.so and OpenSCAD's resources (fonts, MCAD) here when it has them.
        variant.sources.jniLibs?.addStaticSourceDirectory("$orcaBuildRoot/openscad-jniLibs")
        variant.sources.assets?.addStaticSourceDirectory("$orcaBuildRoot/openscad-assets")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // xz decoder for the vendor profile archives (assets/vendors/*.zip.xz): -11.6 MB APK for ~30 KB of dex.
    implementation("org.tukaani:xz:1.10")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for the JVM tests of the core/ JSON helpers (the stubbed
    // android.jar org.json throws on every call in plain unit tests).
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("junit:junit:4.13.2")
}

// NativeContractTest compares the Kotlin side with these sources: a change in C++ alone has to run the tests again.
tasks.withType<Test>().configureEach { inputs.dir(rootProject.file("core/jni")).withPathSensitivity(PathSensitivity.RELATIVE) }

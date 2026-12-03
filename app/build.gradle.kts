import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing is read from keystore.properties (git-ignored) or environment variables.
// Without either, release builds are signed with the debug key so anyone can build and run them.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun signingValue(key: String, env: String): String? = signing.getProperty(key) ?: System.getenv(env)
val releaseStore = signingValue("storeFile", "SIGNING_STORE_FILE")

android {
    namespace = "dev.vis.cosmos"
    compileSdk {
        // Compose 1.13 needs the 37.1+ API surface.
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.vis.cosmos"
        // 26: variable-font axes (Google Sans Flex, Material Symbols) and OpenGL ES 3.x on every device.
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "1.1.0"
    }

    signingConfigs {
        if (releaseStore != null) {
            create("release") {
                storeFile = rootProject.file(releaseStore)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Follow the system language, and list the translations in Android 13+'s per-app language setting.
    // Library translations for other languages are left out so the app never shows half-translated screens.
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "es")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Leave out the encrypted dependency blob Google Play adds; keeps builds inspectable and F-Droid friendly.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.graphics.shapes)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.material.color.utilities)
    implementation(libs.coroutines.android)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    // Glance runs widget sessions on WorkManager; pin it so its consumer R8 rules match.
    implementation(libs.work.runtime)

    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// ---- Privacy guard ----------------------------------------------------------------------------------------
// The app must run on devices without Google Play Services and must not carry trackers. This task resolves
// the release runtime classpath (including everything pulled in transitively) and fails the build if a
// proprietary or tracking SDK is on it.
abstract class VerifyNoProprietaryDependencies : DefaultTask() {
    @get:Input
    abstract val components: SetProperty<String>

    @get:Input
    abstract val bannedGroups: ListProperty<String>

    @TaskAction
    fun verify() {
        val offenders = components.get().filter { c -> bannedGroups.get().any { c.startsWith("$it:") || c.startsWith("$it.") } }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "Proprietary or tracking dependencies are not allowed in Cosmos:\n" +
                    offenders.sorted().joinToString("\n") { "  - $it" }
            )
        }
        logger.lifecycle("Privacy guard: ${components.get().size} runtime components, none proprietary.")
    }
}

val verifyNoProprietaryDependencies = tasks.register<VerifyNoProprietaryDependencies>("verifyNoProprietaryDependencies") {
    group = "verification"
    description = "Fails if Google Play Services, Firebase, ARCore, ads or analytics SDKs are on the runtime classpath."
    bannedGroups.set(
        listOf(
            "com.google.android.gms",       // Play Services (fused location, ads, vision, ...)
            "com.google.firebase",
            "com.google.ar",                // ARCore
            "com.google.mlkit",
            "com.google.android.play",      // Play Core / in-app review / asset delivery
            "com.google.android.datatransport",
            "com.google.ads",
            "com.android.billingclient",
            "com.android.installreferrer",
            "com.huawei",
            "com.facebook",
            "com.appsflyer",
            "com.adjust",
            "com.amplitude",
            "com.mixpanel",
            "com.segment",
            "com.bugsnag",
            "com.crashlytics",
            "io.sentry",
            "com.microsoft.appcenter",
            "com.onesignal",
            "com.unity3d.ads",
            "com.applovin",
        )
    )
    components.set(
        project.provider {
            configurations.getByName("releaseRuntimeClasspath").incoming.resolutionResult.allComponents
                .map { it.id.displayName }
                .toSet()
        }
    )
}

tasks.named("preBuild") { dependsOn(verifyNoProprietaryDependencies) }

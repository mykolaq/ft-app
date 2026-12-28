import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

data class SigningSpec(
    val props: Properties,
    val storeFile: File,
) {
    val isReady: Boolean
        get() = props.getProperty("storePassword") != null && storeFile.exists()
}

fun loadSigningSpec(candidates: List<File>, defaultStoreFileName: String): SigningSpec {
    val propsFile = candidates.firstOrNull { it.exists() }
    val props = Properties().apply {
        if (propsFile != null) propsFile.inputStream().use { load(it) }
    }
    val rawStoreFile = props.getProperty("storeFile", defaultStoreFileName)
    val configured = File(rawStoreFile)
    val resolved = when {
        configured.isAbsolute -> configured
        propsFile != null -> File(propsFile.parentFile, rawStoreFile)
        else -> rootProject.file(rawStoreFile)
    }
    return SigningSpec(props, resolved)
}

val githubSigning = loadSigningSpec(
    candidates = listOf(rootProject.file("keystore.properties")),
    defaultStoreFileName = "ft-release.jks",
)
// The Play build is signed with an upload key; Google Play signs what users install.
val playSigning = loadSigningSpec(
    candidates = listOf(rootProject.file("keystore-play.properties")),
    defaultStoreFileName = "ft-upload.jks",
)
// Keep the RuStore keystore outside the repository by default so secrets are never tracked.
val rustoreSigning = loadSigningSpec(
    candidates = listOf(
        rootProject.file("keystore-rustore.properties"),
        File(System.getProperty("user.home"), ".keys/ft-rustore/keystore-rustore.properties"),
    ),
    defaultStoreFileName = "ft-rustore.jks",
)

android {
    // Keep every translation available offline to FT's in-app language picker.
    bundle.language.enableSplit = false

    namespace = "app.ft"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "app.ft"
        minSdk = 29
        targetSdk = 36
        versionCode = 232
        versionName = "4.2.5"
    }

    signingConfigs {
        mapOf(
            "release" to githubSigning,
            "upload" to playSigning,
            "rustore" to rustoreSigning,
        ).forEach { (configName, spec) ->
            create(configName) {
                if (spec.isReady) {
                    storeFile = spec.storeFile
                    storePassword = spec.props.getProperty("storePassword")
                    keyAlias = spec.props.getProperty("keyAlias")
                    keyPassword = spec.props.getProperty("keyPassword")
                }
            }
        }
    }

    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "PLAY", "false")
        }
        create("playstore") {
            dimension = "store"
            applicationId = "com.shkomaghdid.ft"
            // Play needs a new code for every upload; 189 is already on Play.
            versionCode = 190
            buildConfigField("boolean", "PLAY", "true")
        }
        create("rustore") {
            dimension = "store"
            applicationId = "app.ft.rustore"
            // Build 232 was already submitted to RuStore.
            versionCode = maxOf(defaultConfig.versionCode!!, 233)
            buildConfigField("boolean", "PLAY", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
            // Default to Android SDK debug key so debug builds work cleanly out-of-the-box
            signingConfig = signingConfigs.getByName("debug")
        }
        create("unsignedTransit") {
            initWith(getByName("release"))
            signingConfig = null
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/*.version", "META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }

    applicationVariants.configureEach {
        if (flavorName == "rustore") {
            val typeSuffix = if (buildType.name == "release") "" else "-${buildType.name}"
            outputs.configureEach {
                (this as? com.android.build.gradle.internal.api.BaseVariantOutputImpl)?.outputFileName =
                    "FT-$versionName-$versionCode-rustore$typeSuffix.apk"
            }
        }
    }
}

androidComponents {
    val releaseSigningByFlavor = mapOf(
        "github" to ("release" to githubSigning),
        "playstore" to ("upload" to playSigning),
        "rustore" to ("rustore" to rustoreSigning),
    )
    releaseSigningByFlavor.forEach { (flavor, config) ->
        val (signingName, spec) = config
        onVariants(selector().withFlavor("store" to flavor).withBuildType("release")) { variant ->
            if (spec.isReady) {
                variant.signingConfig.setConfig(android.signingConfigs.getByName(signingName))
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
        freeCompilerArgs.add("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.14.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.json:json:20240303")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.4.0-alpha18")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.ui:ui:1.8.2")
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    implementation("androidx.compose.foundation:foundation:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.savedstate:savedstate-ktx:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation(project(":server"))
}

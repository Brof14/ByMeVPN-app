import java.util.Base64
import java.io.File
import java.net.URL
import java.security.MessageDigest

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

// Signed device-bound entitlements are opt-in until the matching private key
// is confirmed on the production API. Public releases intentionally remain on
// the same legacy API contract as the working Windows client by default.
val signedEntitlementsEnabled = providers.gradleProperty("enableSignedEntitlements").orNull == "true"
val configuredServerEntitlementPublicKey = providers.gradleProperty("serverEntitlementPublicKey")
    .orElse(providers.environmentVariable("SERVER_ES256_PUBLIC_KEY"))
    .getOrElse("")
val serverEntitlementPublicKey = if (signedEntitlementsEnabled) {
    configuredServerEntitlementPublicKey
} else {
    ""
}
val escapedEntitlementPublicKey = serverEntitlementPublicKey
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\r", "\\r")
    .replace("\n", "\\n")
require(!signedEntitlementsEnabled ||
    (serverEntitlementPublicKey.startsWith("-----BEGIN PUBLIC KEY-----") &&
        serverEntitlementPublicKey.trimEnd().endsWith("-----END PUBLIC KEY-----"))) {
    "Set enableSignedEntitlements=true and provide a PEM SERVER_ES256_PUBLIC_KEY to opt in."
}

// Pin GeoIP/GeoSite data independently from the opaque libv2ray AAR payload.
// Release tags and SHA-256 values make Android builds reproducible.
val xrayRoutingDataRelease = "202612290344"
val xrayRoutingAssets = listOf(
    Triple("geoip.dat", "bymevpn-geoip.dat", "ee2eef2e340ee28729eb2a81929e20fc4662a98151f893f1a04bf4b275606ffc"),
    Triple("geosite.dat", "bymevpn-geosite.dat", "ec84273c9e8512618f0d0afd3b582034b35748b64d903990ba48eb7e9af694dd")
)
val generatedXrayRoutingAssets = layout.buildDirectory.dir(
    "generated/xray-routing-assets/$xrayRoutingDataRelease"
)

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { byte ->
        "%02x".format(byte.toInt() and 0xff)
    }
}

android {
    namespace = "com.example.bymevpn"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bymevpn.app"
        minSdk = 24
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 92
        versionName = "0.0.30"
        buildConfigField("String", "SERVER_ES256_PUBLIC_KEY", "\"$escapedEntitlementPublicKey\"")
    }

    // Direct releases intentionally ship one compact ARM64-v8a APK named ByMeVPN.apk.
    // Play bundles remain unsplit so Play can generate device-specific APKs.
    val enableAbiSplits = gradle.startParameter.taskNames.any {
        it.contains("Release", ignoreCase = true)
    } || providers.gradleProperty("enableAbiSplits").orNull == "true"

    splits {
        abi {
            isEnable = enableAbiSplits
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        val rootDebugKeystore = file("${rootDir}/debug.keystore")
        val debugKeystoreBase64 = file("${rootDir}/debug.keystore.base64")
        val resolvedDebugKeystore = when {
            rootDebugKeystore.exists() -> rootDebugKeystore
            debugKeystoreBase64.exists() -> layout.buildDirectory.file("signing/debug.keystore").get().asFile.apply {
                parentFile.mkdirs()
                val encoded = debugKeystoreBase64.readText().replace(Regex("\\s+"), "")
                writeBytes(Base64.getDecoder().decode(encoded))
            }
            else -> null
        }
        if (resolvedDebugKeystore != null && resolvedDebugKeystore.exists()) {
            create("debugConfig") {
                storeFile = resolvedDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (System.getenv("KEYSTORE_PATH") != null && System.getenv("KEYSTORE_PASSWORD") != null &&
            System.getenv("KEY_ALIAS") != null && System.getenv("KEY_PASSWORD") != null) {
            create("release") {
                storeFile = file(System.getenv("KEYSTORE_PATH"))
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "EXTERNAL_CHECKOUT_ENABLED", "true")
            buildConfigField("boolean", "DIRECT_APK_UPDATES_ENABLED", "false")
            if (providers.gradleProperty("sideBySideDebug").orNull == "true") {
                applicationIdSuffix = ".${providers.gradleProperty("previewSuffix").orElse("preview").get()}"
            }
            signingConfigs.findByName("debugConfig")?.let {
                signingConfig = it
            }
        }
        release {
            buildConfigField("boolean", "EXTERNAL_CHECKOUT_ENABLED", "true")
            buildConfigField("boolean", "DIRECT_APK_UPDATES_ENABLED", "true")
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("play") {
            initWith(getByName("release"))
            // Play is consumption-only until Play Billing and purchase verification exist.
            buildConfigField("boolean", "EXTERNAL_CHECKOUT_ENABLED", "false")
            buildConfigField("boolean", "DIRECT_APK_UPDATES_ENABLED", "false")
            matchingFallbacks += listOf("release")
        }
    }
    val hasLibv2rayAar = file("libs/libv2ray.aar").exists()
    val requireNativeLibv2ray = providers.gradleProperty("requireNativeLibv2ray").orNull == "true"
    require(!requireNativeLibv2ray || hasLibv2rayAar) {
        "Native app/libs/libv2ray.aar is required when -PrequireNativeLibv2ray=true is set."
    }
    if (!hasLibv2rayAar) {
        logger.warn("WARNING: app/libs/libv2ray.aar is missing; building with stub Libv2ray (VPN tunnel disabled).")
    }
    sourceSets.getByName("debug").java.srcDir("src/direct/kotlin")
    sourceSets.getByName("release").java.srcDir("src/direct/kotlin")
    // Unique asset names avoid collisions with the native AAR's geoip.dat/geosite.dat.
    sourceSets.getByName("main").assets.srcDir(generatedXrayRoutingAssets)
    if (!hasLibv2rayAar) {
        sourceSets.getByName("main").java.srcDir("src/stub/kotlin")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

val downloadXrayRoutingAssets = tasks.register("downloadXrayRoutingAssets") {
    outputs.files(
        *xrayRoutingAssets.map { asset ->
            generatedXrayRoutingAssets.map { directory -> directory.file(asset.second) }
        }.toTypedArray()
    )

    doLast {
        val outputDirectory = generatedXrayRoutingAssets.get().asFile
        if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
            throw GradleException("Could not create Xray routing asset directory")
        }

        xrayRoutingAssets.forEach { (upstreamName, packagedName, expectedSha256) ->
            val outputFile = File(outputDirectory, packagedName)
            if (outputFile.isFile && sha256(outputFile) == expectedSha256) {
                logger.lifecycle("Using verified Xray routing database: $packagedName")
                return@forEach
            }

            val temporaryFile = File(outputDirectory, "$packagedName.download")
            val sources = listOf(
                "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/download/$xrayRoutingDataRelease/$upstreamName",
                "https://cdn.jsdelivr.net/gh/Loyalsoldier/v2ray-rules-dat@$xrayRoutingDataRelease/$upstreamName"
            )
            var downloaded = false
            var lastFailure: Exception? = null

            for (source in sources) {
                try {
                    val connection = URL(source).openConnection().apply {
                        connectTimeout = 30_000
                        readTimeout = 180_000
                        setRequestProperty("User-Agent", "ByMeVPN-Android-Build")
                    }
                    connection.getInputStream().use { input ->
                        temporaryFile.outputStream().buffered().use { output -> input.copyTo(output) }
                    }

                    val actualSha256 = sha256(temporaryFile)
                    if (actualSha256 != expectedSha256) {
                        throw GradleException(
                            "SHA-256 mismatch for $upstreamName: expected $expectedSha256, got $actualSha256"
                        )
                    }

                    if (outputFile.exists() && !outputFile.delete()) {
                        throw GradleException("Could not replace stale Xray routing asset $packagedName")
                    }
                    if (!temporaryFile.renameTo(outputFile)) {
                        temporaryFile.copyTo(outputFile, overwrite = true)
                        temporaryFile.delete()
                    }

                    downloaded = true
                    logger.lifecycle("Downloaded and SHA-256 verified $upstreamName ($actualSha256)")
                    break
                } catch (failure: Exception) {
                    temporaryFile.delete()
                    lastFailure = failure
                    logger.warn("Failed to fetch $upstreamName from $source: ${failure.javaClass.simpleName}")
                }
            }

            if (!downloaded) {
                throw GradleException(
                    "Could not download verified $upstreamName from Loyalsoldier release $xrayRoutingDataRelease",
                    lastFailure
                )
            }
        }
    }
}

// Asset merge tasks must package the pinned databases into every Android variant.
tasks.configureEach {
    val consumesRoutingAssets =
        (name.startsWith("merge") && name.endsWith("Assets")) ||
            name.contains("LintVital", ignoreCase = true)
    if (consumesRoutingAssets) {
        dependsOn(downloadXrayRoutingAssets)
    }
}

dependencies {
    if (file("libs/libv2ray.aar").exists()) {
        implementation(files("libs/libv2ray.aar"))
    }
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.11.00"))
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

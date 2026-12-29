import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.serenity.vpn"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.serenity.vpn"
        minSdk = 26
        targetSdk = 36
        versionCode = 102
        versionName = "0.3.0-beta.52"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val libboxLockFile = rootProject.file("libbox.lock.json")
        val libboxTag = if (libboxLockFile.exists()) {
            @Suppress("UNCHECKED_CAST")
            val parsed = groovy.json.JsonSlurper().parse(libboxLockFile) as Map<String, Any?>
            parsed["tag"]?.toString()?.trim().orEmpty().ifEmpty { "unknown" }
        } else {
            "unknown"
        }
        buildConfigField("String", "LIBBOX_TAG", "\"$libboxTag\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        resourceConfigurations += listOf("en", "ru")
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val hasReleaseKeystore = !System.getenv("KEYSTORE_PATH").isNullOrBlank() &&
                file(System.getenv("KEYSTORE_PATH")).exists()
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn("WARNING: KEYSTORE_PATH is not configured; release APK will be unsigned!")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("qa") {
            initWith(getByName("release"))
            applicationIdSuffix = ".qa"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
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

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
            )
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

composeCompiler {
    if (project.findProperty("composeReports")?.toString()?.toBoolean() == true) {
        reportsDestination = layout.buildDirectory.dir("compose_compiler")
        metricsDestination = layout.buildDirectory.dir("compose_compiler")
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)

    implementation(libs.zxing.core)
    implementation(libs.zxing.android.embedded)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

tasks.register("verifyLibboxChecksum") {
    val aarFile = file("libs/libbox.aar")
    val lockFile = rootProject.file("libbox.lock.json")
    val expectedSha256 = if (lockFile.exists()) {
        @Suppress("UNCHECKED_CAST")
        val parsed = groovy.json.JsonSlurper().parse(lockFile) as Map<String, Any?>
        parsed["sha256"]?.toString()?.trim().orEmpty()
    } else {
        "f5eda3e832048ee614adf8b24282f129089c19c8eca62130f699a6cae765f407"
    }
    inputs.file(aarFile).optional()
    inputs.file(lockFile).optional()
    doLast {
        if (!aarFile.exists()) {
            logger.warn("WARNING: libs/libbox.aar not present; skipping checksum verification.")
            return@doLast
        }
        val digest = MessageDigest.getInstance("SHA-256")
        aarFile.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { b -> "%02x".format(b) }
        if (actual != expectedSha256) {
            throw GradleException(
                "libbox.aar SHA-256 mismatch! expected=$expectedSha256 actual=$actual",
            )
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn("verifyLibboxChecksum")
}

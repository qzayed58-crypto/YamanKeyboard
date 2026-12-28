plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val emulatorTestAbi = providers.gradleProperty("emulatorTest").orNull == "true"

android {
    namespace = "com.yaman.keyboard"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.yaman.keyboard"
        minSdk = 24
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += if (emulatorTestAbi) listOf("x86_64") else listOf("armeabi-v7a", "arm64-v8a")
        }
        versionCode = providers.gradleProperty("versionCode").orElse("141").get().toInt()
        versionName = providers.gradleProperty("versionName").orElse("0.1.111").get()
    }

    androidResources {
        noCompress += "gz"
        noCompress += "bin"
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!chinese_pinyin.tsv:!chinese_words.txt:!japanese_readings.tsv:!japanese_words.txt:!korean_suggestions.txt:!suggestion_words_tr.txt:!suggestion_words_id.txt"
    }

    // Release signing is only configured when these env vars exist (CI secrets).
    val ksPath = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        if (ksPath != null) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (ksPath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
}

tasks.withType<Test>().configureEach { testLogging { showStandardStreams = true } }

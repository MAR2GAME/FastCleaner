import com.android.build.api.instrumentation.InstrumentationScope
import com.fastcleaner.build.NotificationIconVisitorFactory
import java.util.Properties
import org.gradle.kotlin.dsl.annotationProcessor
import org.gradle.kotlin.dsl.implementation

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.20"
}
val mar2SdkVersion = "2.0.19"
val releaseStoreFile = file("fastcleaner.jks")
val localReleaseSigning = Properties().apply {
    val signingFile = rootProject.file("key/release-signing.properties")
    if (signingFile.isFile) {
        signingFile.inputStream().use { load(it) }
    }
}
val releaseStorePassword = providers.gradleProperty("releaseStorePassword").orNull
    ?: System.getenv("FASTCLEANER_STORE_PASSWORD")
    ?: localReleaseSigning.getProperty("releaseStorePassword")
val releaseKeyAlias = providers.gradleProperty("releaseKeyAlias").orNull
    ?: System.getenv("FASTCLEANER_KEY_ALIAS")
    ?: localReleaseSigning.getProperty("releaseKeyAlias")
val releaseKeyPassword = providers.gradleProperty("releaseKeyPassword").orNull
    ?: System.getenv("FASTCLEANER_KEY_PASSWORD")
    ?: localReleaseSigning.getProperty("releaseKeyPassword")
val hasReleaseSigning = releaseStoreFile.exists() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

androidComponents.onVariants { variant ->
    variant.instrumentation.transformClassesWith(
        NotificationIconVisitorFactory::class.java, InstrumentationScope.ALL
    ) {}
}

android {
    namespace = "com.fastcleaner.storagemanager"
    compileSdk = 37
    packagingOptions {
        merge ("META-INF/DEPENDENCIES")
    }
    defaultConfig {
        applicationId = "com.fastcleaner.storagemanager"
        minSdk = 29
        targetSdk = 36
        versionCode = 7
        versionName = "1.0.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isDebuggable=false
            isMinifyEnabled = true
            isShrinkResources=true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true

    }
}

configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "androidx.core" && (requested.name == "core" || requested.name == "core-ktx")) {
            useVersion("1.18.0")
            because("AndroidX Core 1.19.0 requires AGP 9.1, while this project targets AGP 8.12.2")
        }
        if (requested.group == "com.unity3d.ads-mediation" && requested.name == "adquality-sdk") {
            useVersion("9.1.1")
            because("Keep the AdQuality API compatible with the mediation adapters")
        }
    }
}
dependencies {
    implementation(files("libs/cloudscan_sdk_5.0.18.20250821.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    implementation(libs.glide)
    annotationProcessor(libs.compiler)
    implementation(libs.baserecyclerviewadapterhelper)
    api(libs.androidx.lifecycle.extensions)
    api(libs.androidx.lifecycle.viewmodel)
    api(libs.androidx.lifecycle.livedata)
    implementation(libs.eventbus)
    implementation(libs.androidx.databinding.runtime)
    implementation(libs.app.update)
    implementation(libs.app.update.ktx)
    implementation(libs.roundedimageview)
    implementation(libs.gson)
    implementation(libs.lottie)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    implementation("com.mar2game.mar2sdk:core:$mar2SdkVersion")
    implementation("com.mar2game.mar2sdk:impl:$mar2SdkVersion")
    debugImplementation("com.mar2game.mar2sdk:debug:$mar2SdkVersion")
    implementation(platform("com.google.firebase:firebase-bom:34.1.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-messaging")
    compileOnly("cn.thinkingdata.android:ThinkingAnalyticsSDK:3.0.3.1")
    implementation("com.google.firebase:firebase-crashlytics-ndk")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("com.google.android.play:integrity:1.6.0")
}

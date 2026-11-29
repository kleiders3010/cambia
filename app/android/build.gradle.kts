plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.jurisgames.cambia"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.jurisgames.cambia"
        // ImageDecoder (HEIC, EXIF rotation, animated first frame) is API 28+.
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    sourceSets["main"].kotlin.directories.add("../shared/src")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The promise in the store text: Cambia can't go online. Any merged manifest (a library's included) that asks for
// the network fails the build.
abstract class NoInternet : DefaultTask() {
    @get:InputFile abstract val manifest: RegularFileProperty

    @TaskAction fun check() {
        val text = manifest.get().asFile.readText()
        for (p in listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.ACCESS_WIFI_STATE")) {
            val asked = Regex("<uses-permission[^>]*android:name=\"$p\"[^>]*>").findAll(text).any { !it.value.contains("tools:node=\"remove\"") }
            if (asked) throw GradleException("${manifest.get().asFile.name} asks for $p: Cambia must never go online")
        }
        logger.lifecycle("no network permission in ${manifest.get().asFile.path}")
    }
}

androidComponents {
    onVariants { v ->
        val name = v.name.replaceFirstChar { it.uppercase() }
        val check = tasks.register<NoInternet>("checkNoInternet$name") {
            manifest.set(v.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST))
        }
        tasks.matching { it.name == "assemble$name" || it.name == "bundle$name" }.configureEach { finalizedBy(check) }
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.17.0")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

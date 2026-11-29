plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

sourceSets["main"].kotlin.srcDir("../shared/src")

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // WebP reading for ImageIO (BSD-3-Clause).
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
    // WebP writing (libwebp in the jar, Apache-2.0).
    implementation("org.sejda.imageio:webp-imageio:0.1.6")
    // PDF pages to pictures and pictures to a PDF (Apache-2.0).
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:1.12.1")
    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "com.jurisgames.cambia.desktop.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "Cambia"
            packageVersion = "1.0.0"
            vendor = "Juris Games"
            description = "Convert photos and PDFs on your own computer; nothing is uploaded"
            modules("java.desktop")
            windows {
                menuGroup = "Cambia"
                perUserInstall = true
                shortcut = true
                upgradeUuid = "3f1c9a52-6b7e-4d2a-9c41-8e5b0d7a2f63"
            }
        }
    }
}

tasks.test {
    // Store / review pictures only when asked: gradlew :desktop:test -Pshots=<folder> [-Pstore=true] [-Plang=es]
    systemProperty("kt.shots", (project.findProperty("shots") as String?) ?: "")
    systemProperty("kt.shots.store", (project.findProperty("store") as String?) ?: "")
    systemProperty("kt.lang", (project.findProperty("lang") as String?) ?: "en")
}

// Desktop and Android carry the same version.
val androidGradle = rootDir.resolve("android/build.gradle.kts")
val desktopPackageVersion = compose.desktop.application.nativeDistributions.packageVersion
val versionMatch by tasks.registering {
    doLast {
        val name = Regex("versionName = \"([^\"]+)\"").find(androidGradle.readText())!!.groupValues[1]
        check(desktopPackageVersion == name) { "desktop packageVersion $desktopPackageVersion is not the Android versionName $name" }
    }
}
tasks.matching { it.name.startsWith("package") || it.name.startsWith("createDistributable") || it.name.startsWith("createRelease") }
    .configureEach { dependsOn(versionMatch) }

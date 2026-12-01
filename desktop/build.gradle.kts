import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

val appVersion = (System.getenv("SIMPLETV_VERSION") ?: "1.0.0").substringBefore('-')

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("com.flyfishxu:kadb:2.1.5")
    implementation("org.jmdns:jmdns:3.6.3")
    implementation("org.conscrypt:conscrypt-openjdk-uber:2.5.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "io.github.mightyx3n.simpletv.desktop.MainKt"
        // The bundled runtime must be Java 25+: the ADB library (Kadb) ships Java 25 class files.
        javaHome = System.getenv("SIMPLETV_DESKTOP_JDK") ?: System.getProperty("java.home")
        jvmArgs += listOf("-Dfile.encoding=UTF-8")
        // Shown by Java itself the moment the installer is opened, before any app code loads (closes when the window opens)
        jvmArgs += listOf("-splash:\$APPDIR/resources/splash.png")
        nativeDistributions {
            appResourcesRootDir.set(project.layout.projectDirectory.dir("appres"))
            targetFormats(TargetFormat.Msi)
            packageName = "SimpleTV Installer"
            packageVersion = appVersion
            description = "Sets up SimpleTV on Android TVs and projectors"
            vendor = "SimpleTV"
            modules("java.naming", "jdk.crypto.ec", "java.net.http", "jdk.unsupported")
            windows { menuGroup = "SimpleTV"; shortcut = true }
        }
    }
}

// The release build puts the signed TV app next to the installer as resources/SimpleTV.apk.
tasks.processResources { from(rootProject.file("desktop/apk")) { include("SimpleTV.apk") } }
tasks.test { useJUnitPlatform() }

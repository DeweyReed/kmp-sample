import org.jetbrains.compose.desktop.application.dsl.AotMode
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.convention.kmp.compose)
}

dependencies {
    implementation(projects.shared)
    implementation(libs.compose.material3)
}

compose.desktop {
    application {
        mainClass = "com.github.deweyreed.souvenir.MainKt"
        buildTypes.release.aot.mode = AotMode.AppCdsPrebuild
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "com.github.deweyreed.souvenir"
            packageVersion = libs.versions.version.name.get()
        }
    }
}

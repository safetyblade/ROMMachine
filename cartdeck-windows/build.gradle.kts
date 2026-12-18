plugins {
    kotlin("jvm") version "2.3.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("org.jetbrains.compose") version "1.10.3"
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test-junit"))
}
tasks.processResources {
    from("native-package") { into("native-runtime") }
    from("../design/cartdeck-v03") {
        include("**/*.svg", "**/*.json")
        into("canonical-design/v03")
    }
}
compose.desktop {
    application {
        mainClass = "dev.prestwich.cartdeck.windows.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "CARTDECK-Windows-Development"
            packageVersion = "0.1.0"
        }
    }
}

tasks.test { testLogging { events("passed", "failed", "skipped"); showStandardStreams = true } }

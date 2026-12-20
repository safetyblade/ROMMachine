pluginManagement { repositories { gradlePluginPortal(); google(); mavenCentral() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "cartdeck-windows"
include(":core")
project(":core").projectDir = file("../cartdeck-core")

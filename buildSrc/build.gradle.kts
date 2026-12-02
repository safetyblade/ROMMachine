repositories {
    google()
    if (System.getenv("CARTDECK_MAVEN_CENTRAL_ROUTE") == "google") {
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    } else {
        mavenCentral()
    }
}

plugins {
    `kotlin-dsl`
}

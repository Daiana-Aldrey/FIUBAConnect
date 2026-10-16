pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

// Descarga automáticamente el Java toolchain requerido si no está instalado local
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        mavenCentral()
    }
}

rootProject.name = "fiuba-connect-backend"

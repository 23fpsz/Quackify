pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven("https://repo.huaweicloud.com/repository/maven/") {
            name = "HuaweiCloud"
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://repo.huaweicloud.com/repository/maven/") {
            name = "HuaweiCloud"
        }
        maven("https://jitpack.io")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "Quackify"
include(":ui")
include(":app")
include(":krespot-model")
include(":krespot-core")
include(":krespot-api")
include(":krespot-library")
include(":krespot-connect")
include(":krespot-player")

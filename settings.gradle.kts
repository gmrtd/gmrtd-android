pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        // gmrtd's Android binding is published as a GitHub release asset, not to a Maven
        // repository. Only the synthetic "gmrtd-release" group resolves from here, and
        // gmrtd/build.gradle.kts checks the downloaded AAR's SHA-256 before using it.
        exclusiveContent {
            forRepository {
                ivy("https://github.com/gmrtd/gmrtd/releases/download") {
                    name = "gmrtdReleases"
                    patternLayout { artifact("v[revision]/[artifact].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup("gmrtd-release") }
        }
    }
}

rootProject.name = "gmrtd-android"

include(":gmrtd", ":sample")

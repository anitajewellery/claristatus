pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ClariStatus"
include(":app")

// CapCraft editor as a library module, straight from the submodule checkout.
// Upstream ships this module as an application; patches/capcraft/ converts it
// to a library (plugin, manifest, handoff) and must be applied first:
//   bash scripts/apply-capcraft-patches.sh
// (CI does this in build-capcraft-apk.yml.) Without the patch Gradle fails
// because an application module cannot be a project dependency.
include(":capcraft")
project(":capcraft").projectDir =
    file("../capcraft/src/crates/capcraft-android/android/app")

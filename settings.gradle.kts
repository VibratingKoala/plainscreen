pluginManagement { repositories { mavenCentral() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.Flyfish233") }
        }
    }
}
rootProject.name = "plainscreen"
include(":core")
include(":device")

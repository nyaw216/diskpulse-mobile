import java.util.Properties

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
    }
}
rootProject.name = "DiskPulse"
include(":core", ":app")

// Opsional, di local.properties: hasil build ditaruh di luar folder yang disinkronkan OneDrive.
val local = Properties().apply { file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
local.getProperty("diskpulse.buildRoot")?.let { root ->
    gradle.beforeProject { layout.buildDirectory = File(root, if (path == ":") "root" else name) }
}

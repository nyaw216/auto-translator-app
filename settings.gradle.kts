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
rootProject.name = "AutoTranslate"
include(":app")

// Folder build boleh dipindah lewat local.properties, supaya tidak ikut tersinkron OneDrive.
val local = Properties().apply { file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
local.getProperty("autotranslate.buildRoot")?.let { root ->
    gradle.beforeProject { layout.buildDirectory = File(root, if (path == ":") "root" else name) }
}

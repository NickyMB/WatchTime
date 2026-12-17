plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

// Przeniesienie katalogu build poza OneDrive na Windowsie zapobiega blokowaniu plików podczas clean/kompilacji
if (rootDir.absolutePath.contains("OneDrive", ignoreCase = true)) {
    val localAppData = System.getenv("LOCALAPPDATA")
    if (!localAppData.isNullOrBlank()) {
        val externalBuildRoot = file("$localAppData/WatchTimeBuild")
        layout.buildDirectory.set(file("$externalBuildRoot/root"))
        subprojects {
            layout.buildDirectory.set(file("$externalBuildRoot/${project.name}"))
        }
    }
}

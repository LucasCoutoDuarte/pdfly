pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "PDFly"
include(":core:model", ":core:domain", ":core:pdf", ":core:data", ":core:work", ":core:vision", ":core:designsystem", ":feature:home", ":feature:tools", ":feature:viewer", ":feature:scanner", ":app")

rootProject.name = "Bench"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
include(":community")
include(":sharebench")

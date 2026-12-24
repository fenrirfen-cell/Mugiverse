// The daily check of Tube. TubeNext may only use what's in the files listed below. It reads YouTube with the app's own reader (TubeNext) and the same NewPipeExtractor version.
val repo = file("../..")
val newPipe = Regex("NewPipeExtractor:(v[0-9.]+)").find(repo.resolve("cloudstreamLibrary/build.gradle.kts").readText())!!.groupValues[1]

plugins {
    kotlin("jvm") version "2.4.10"
    kotlin("plugin.serialization") version "2.4.10"
    application
}

repositories {
    mavenCentral()
    maven("https://jitpack.io")
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
    implementation("com.github.teamnewpipe:NewPipeExtractor:$newPipe")
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(repo.resolve("composeApp/src/commonMain/kotlin/com/nuvio/app/features/tube"))
    kotlin.include("TubeNext.kt", "TubeRules.kt", "TubeVideo.kt", "Check.kt")
}

application { mainClass.set("CheckKt") }

// AGP 9 compiles Kotlin itself (built-in Kotlin). LiteRT-LM is built with a recent Kotlin,
// so pin a Kotlin Gradle plugin new enough to read its metadata.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

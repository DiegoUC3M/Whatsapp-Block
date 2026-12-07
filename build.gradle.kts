// Top-level build file
buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
        constraints {
            libs.bundles.build.security.fixes.get().forEach { add("classpath", it) }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}

val securityFixes = libs.bundles.build.security.fixes.get()
project(":app") {
    plugins.withId("com.android.application") {
        dependencies.constraints {
            securityFixes.forEach { add("androidLintTool", it) }
        }
    }
}

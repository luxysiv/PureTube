// Top-level build file where you can add configuration options common to all sub-projects/modules.
// KGP 2.5.0 không còn gọi Configuration.setVisible() (deprecated từ Gradle 9.9),
// trong khi KSP 2.3+ chạy độc lập với phiên bản compiler của Kotlin.
buildscript {
  dependencies {
    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
  }
}

plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
}

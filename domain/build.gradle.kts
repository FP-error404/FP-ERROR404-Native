plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Flow is part of the pure Kotlin repository contract; no Android API is used.
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}

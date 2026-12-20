plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.jkhx.player.plugin.cloudstream"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Xskip-metadata-version-check")
    }
}

val cloudstreamLibRaw by configurations.creating {
    isTransitive = false
}

// Loại bỏ 3 file WebViewResolver*.class bản JVM stub (ném TODO / bỏ qua WebView)
// để dùng bản Android WebViewResolver thật trong module này mà không bị lỗi DuplicateClasses.
val stripJvmWebViewResolver by tasks.registering(Jar::class) {
    archiveFileName.set("cloudstream-library-jvm-stripped.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    from(provider { cloudstreamLibRaw.map { zipTree(it) } }) {
        exclude("com/lagradost/cloudstream3/network/WebViewResolver*.class")
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:network"))
    implementation(project(":plugin:api"))

    cloudstreamLibRaw(libs.cloudstream.library.jvm)
    implementation(files(stripJvmWebViewResolver))

    implementation(libs.nicehttp) {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation(libs.jsoup)
    implementation(libs.jackson.module.kotlin)
    implementation(libs.rhino)
    implementation("com.fleeksoft.ksoup:ksoup-jvm:0.2.6") {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation("dev.whyoleg.cryptography:cryptography-core-jvm:0.6.0") {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation("dev.whyoleg.cryptography:cryptography-provider-optimal-jvm:0.6.0") {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.26.3") {
        exclude(group = "org.jetbrains.kotlin")
        exclude(group = "org.jetbrains.kotlinx")
    }
    implementation(libs.okhttp)
    implementation(libs.androidx.appcompat)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
}

plugins {
    id("com.android.library")
    id("com.google.protobuf") version "0.9.5"
}

val protobufVersion = "4.33.5"

android {
    namespace = "com.nuvio.sabr"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

protobuf {
    protoc { artifact = "com.google.protobuf:protoc:$protobufVersion" }
    generateProtoTasks {
        all().configureEach {
            builtins { create("java") { option("lite") } }
        }
    }
}

// The app's own player libraries, which it ships itself.
val playerLibraries = files(
    "../app/libs/lib-common-release.aar",
    "../app/libs/lib-datasource-release.aar",
    "../app/libs/lib-exoplayer-release.aar",
    "../app/libs/lib-extractor-release.aar"
)

dependencies {
    implementation(project(":mediaservicecore:mediaserviceinterfaces"))
    implementation(project(":mediaservicecore:sharedutils"))
    implementation(project(":mediaservicecore:youtubeapi"))
    implementation("com.google.protobuf:protobuf-javalite:$protobufVersion")
    implementation("androidx.annotation:annotation:1.9.1")
    compileOnly(playerLibraries)
    compileOnly("com.google.guava:guava:33.3.1-android")

    testImplementation(playerLibraries)
    testImplementation(libs.media3.container)
    testImplementation(libs.media3.decoder)
    testImplementation("androidx.media3:media3-test-utils:1.8.0") { isTransitive = false }
    testImplementation("com.google.truth:truth:1.4.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.14.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test.ext:junit:1.2.1")
}

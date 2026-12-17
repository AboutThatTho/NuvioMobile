import org.gradle.api.NamedDomainObjectContainer

// Nuvio TV Thor: what differs from Nuvio TV (and Nuvio TV Launcher). Applied by one line at the end of
// app/build.gradle.kts, so Nuvio TV and launcher updates never touch these values.
//
// Written without importing the Android Gradle plugin's classes (script plugins can't see them; that is why the
// launcher's own launcher.gradle.kts doesn't compile when applied): everything goes through the `android` extension.
//
// THOR_TV_VERSION / THOR_TV_BUILD come from the build workflow (.github/workflows/thor-tv.yml): the version is
// Nuvio TV's plus our build number (1.2.0-beta.6.thor.12), which the in-app updater compares.

val thorApplicationId = "com.tv.launcher.thor"
val thorUpdateOwner = "AboutThatTho"
val thorUpdateRepo = "nuviomobile"
val thorBuild = (System.getenv("THOR_TV_BUILD") ?: "0").toIntOrNull() ?: 0
val thorVersion = System.getenv("THOR_TV_VERSION")?.takeIf { it.isNotBlank() } ?: "0.0.0-thor.$thorBuild"

// The official Nuvio account server and its publishable (public by design) client key, as the launcher uses them,
// unless local.properties sets its own.
val thorLocal = java.util.Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val thorSupabaseUrl = thorLocal.getProperty("NUVIO_SUPABASE_URL")?.takeIf { it.isNotBlank() } ?: "https://api.nuvio.tv"
val thorSupabaseKey = thorLocal.getProperty("NUVIO_SUPABASE_ANON_KEY")?.takeIf { it.isNotBlank() }
    ?: "sb_publishable_1Clq8rlTVACkdcZuqr6_AD__xUUC_EN"

fun thorQuote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val thorAndroid = extensions.getByName("android")
thorAndroid.withGroovyBuilder {
    "defaultConfig" {
        "setApplicationId"(thorApplicationId)
        "setVersionName"(thorVersion)
        "setVersionCode"(2_000_000 + thorBuild)
        "buildConfigField"("String", "GITHUB_OWNER", thorQuote(thorUpdateOwner))
        "buildConfigField"("String", "GITHUB_REPO", thorQuote(thorUpdateRepo))
    }
    // The release lint check crashes on Kotlin script plugins (a lint bug), so release builds skip it.
    "lint" {
        "setCheckReleaseBuilds"(false)
        "setAbortOnError"(false)
    }
}

@Suppress("UNCHECKED_CAST")
val thorBuildTypes = thorAndroid.withGroovyBuilder { getProperty("buildTypes") } as NamedDomainObjectContainer<Any>
thorBuildTypes.configureEach {
    withGroovyBuilder {
        "buildConfigField"("String", "SUPABASE_URL", thorQuote(thorSupabaseUrl))
        "buildConfigField"("String", "SUPABASE_ANON_KEY", thorQuote(thorSupabaseKey))
        // Keeps the BouncyCastle providers the launcher's ADB setup uses.
        "proguardFiles"("proguard-launcher-rules.pro", "proguard-thor-rules.pro")
    }
}

// The launcher's libraries (as launcher.gradle.kts adds them).
dependencies {
    add("implementation", project(":launcher-manifest"))
    add("fullImplementation", "com.github.MuntashirAkon:libadb-android:3.0.0")
    add("fullImplementation", "org.bouncycastle:bcprov-jdk15to18:1.78")
    // 3D avatars. (1.76+ needs compileSdk 37.)
    add("implementation", "com.google.android.filament:filament-android:1.75.1")
    add("implementation", "com.google.android.filament:gltfio-android:1.75.1")
    add("testImplementation", "org.robolectric:robolectric:4.17")
    add("testImplementation", "net.sf.kxml:kxml2:2.3.0")
    // Screenshots of Nuvio TV Thor's own screens, rendered on the JVM (ThorScreenshots, run by thor-tv-screens.yml).
    add("testImplementation", platform("androidx.compose:compose-bom:2026.05.01"))
    add("testImplementation", "androidx.compose.ui:ui-test-junit4")
    add("debugImplementation", "androidx.compose.ui:ui-test-manifest")
    add("testImplementation", "io.github.takahirom.roborazzi:roborazzi:1.43.0")
    add("testImplementation", "io.github.takahirom.roborazzi:roborazzi-compose:1.43.0")
    add("testImplementation", "io.coil-kt.coil3:coil-test:3.3.0")
}

// Screenshot tests need the app's resources (strings, fonts) and write their pictures when asked to.
thorAndroid.withGroovyBuilder {
    "testOptions" {
        "unitTests" {
            "setIncludeAndroidResources"(true)
        }
    }
}
tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", System.getProperty("roborazzi.test.record") ?: "false")
    systemProperty("robolectric.graphicsMode", "NATIVE")
    maxHeapSize = "3g"
}
configurations.matching { it.name.startsWith("full") }.configureEach {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk18on")
}

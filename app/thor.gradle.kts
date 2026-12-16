import com.android.build.api.dsl.ApplicationExtension

// Nuvio TV Thor: what differs from Nuvio TV Launcher. Applied after launcher.gradle.kts by one line in app/build.gradle.kts,
// so launcher and Nuvio TV updates never touch these values.
//
// THOR_TV_VERSION / THOR_TV_BUILD come from the build workflow (.github/workflows/thor-tv.yml):
// the version is Nuvio TV's plus our build number (1.2.0-beta.6.thor.12), which the in-app updater compares.

val thorApplicationId = "com.tv.launcher.thor"
val thorUpdateOwner = "AboutThatTho"
val thorUpdateRepo = "nuviomobile"
val thorBuild = (System.getenv("THOR_TV_BUILD") ?: "0").toIntOrNull() ?: 0
val thorVersion = System.getenv("THOR_TV_VERSION")?.takeIf { it.isNotBlank() } ?: "0.0.0-thor.$thorBuild"

fun thorQuote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

extensions.configure<ApplicationExtension> {
    defaultConfig {
        applicationId = thorApplicationId
        versionName = thorVersion
        versionCode = 2_000_000 + thorBuild
        buildConfigField("String", "GITHUB_OWNER", thorQuote(thorUpdateOwner))
        buildConfigField("String", "GITHUB_REPO", thorQuote(thorUpdateRepo))
    }
}

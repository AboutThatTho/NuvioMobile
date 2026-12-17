import javax.inject.Inject

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.sentry.android.gradle) apply false
}

// Two pinned upstream libraries are built from third_party, unchanged, with our own changes kept beside them:
// SmartTube's YouTube engine (docs/ONETUBE_ENGINE.md) and BitChord's YouTube Music client (docs/MUSIC_REDESIGN.md).
// A prepare task gathers each module's sources into build/<name>/<module>: the pinned files, minus (or only, see
// `onlyListed`) the ones in the list file, plus our versions from <ourRoot>/<module>/ours. It first checks that every
// file we changed is still the upstream version ours was made from, so a pin bump can't silently lose either change.
abstract class PrepareEngineSources : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val upstream: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.RELATIVE) abstract val fileList: RegularFileProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val ourFiles: ConfigurableFileCollection
    @get:Internal abstract val ourRoot: DirectoryProperty
    /** Module name to its source folders inside the pin. */
    @get:Input abstract val modules: MapProperty<String, List<String>>
    /** false: compile every pinned file except those listed `removed`. true: compile only those listed `use`. */
    @get:Input abstract val onlyListed: Property<Boolean>
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations

    @TaskAction
    fun run() {
        val up = upstream.get().asFile
        val ours = ourRoot.get().asFile
        val roots = modules.get()
        if (roots.values.flatten().any { !File(up, it).isDirectory }) {
            throw GradleException("The pinned upstream code is missing. Run: git submodule update --init --recursive")
        }
        val listed = roots.keys.associateWith { mutableListOf<String>() }
        val stale = mutableListOf<String>()
        fileList.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val parts = line.trim().split(" ")
            val module = parts[1]
            val path = parts[2]
            if (parts[0] != "changed") {
                if ((parts[0] == "use") == onlyListed.get()) listed.getValue(module) += path
                return@forEach
            }
            if (!onlyListed.get()) listed.getValue(module) += path
            val theirs = roots.getValue(module).map { File(up, "$it/$path") }.firstOrNull { it.isFile }
            val now = if (theirs != null) sha1(theirs) else "missing"
            if (now != parts[3]) stale += "  $module/$path (upstream's is now $now)"
        }
        if (stale.isNotEmpty()) {
            throw GradleException(
                "Upstream changed files we keep our own version of:\n${stale.joinToString("\n")}\n" +
                    "Merge each change into <folder>/<module>/ours/<path>, then put the new sha1 on its line " +
                    "in <folder>/engine-files.txt (\"missing\": upstream removed or moved it)."
            )
        }
        fs.sync {
            into(output)
            roots.forEach { (module, dirs) ->
                into(module) {
                    dirs.forEach { dir ->
                        from(File(up, dir)) {
                            if (onlyListed.get()) include(listed.getValue(module)) else exclude(listed.getValue(module))
                        }
                    }
                    from(File(ours, "$module/ours"))
                }
            }
        }
    }

    /** sha1 of the file with Windows line endings and trailing blank lines ignored. */
    private fun sha1(file: File): String {
        var bytes = String(file.readBytes(), Charsets.ISO_8859_1).replace("\r\n", "\n")
        bytes = bytes.trimEnd { it == ' ' || it == '\t' || it == '\r' || it == '\n' || it == '\u000b' || it == '\u000c' }
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(bytes.toByteArray(Charsets.ISO_8859_1))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

tasks.register<PrepareEngineSources>("prepareEngineSources") {
    upstream.set(layout.projectDirectory.dir("third_party/MediaServiceCore"))
    fileList.set(layout.projectDirectory.file("mediaservicecore/engine-files.txt"))
    ourFiles.from(fileTree("mediaservicecore") { include("*/ours/**") })
    ourRoot.set(layout.projectDirectory.dir("mediaservicecore"))
    modules.set(mapOf(
        "youtubeapi" to listOf("youtubeapi/src/main/java"),
        "mediaserviceinterfaces" to listOf("mediaserviceinterfaces/src/main/java"),
        "sharedutils" to listOf("SharedModules/sharedutils/src/main/java"),
        "j2v8" to listOf("SharedModules/j2v8/src/main/java"),
    ))
    onlyListed.set(false)
    output.set(layout.buildDirectory.dir("engine"))
}

tasks.register<PrepareEngineSources>("prepareBitchordSources") {
    upstream.set(layout.projectDirectory.dir("third_party/BitChord"))
    fileList.set(layout.projectDirectory.file("bitchord/engine-files.txt"))
    ourFiles.from(fileTree("bitchord") { include("*/ours/**") })
    ourRoot.set(layout.projectDirectory.dir("bitchord"))
    modules.set(mapOf("shared" to listOf("shared/src/commonMain/kotlin", "shared/src/jvmSharedMain/kotlin")))
    onlyListed.set(true)
    output.set(layout.buildDirectory.dir("bitchord"))
}

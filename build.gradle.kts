import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Properties
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile

plugins {
    eclipse // only for VS Code's Java extension: see eclipse { } below
//    id("fabric-loom") version "1.3.+"
    id("dev.isxander.modstitch.base") version "0.8.5"
}

// VS Code's Java extension can't run owo-lib's annotation processor in this multi-version build, so it's shown a copy of
// the FriendsForLifeConfig that the last Gradle build generated (owo-lib writes it outside its package's folder, which
// the extension doesn't accept). Doesn't affect the jars.
eclipse.classpath.file.whenMerged {
    val generated = file("build/generated/sources/annotationProcessor/java/main/FriendsForLifeConfig.java")
    if (stonecutter.current.isActive && generated.isFile) { // the other versions have no sources in the editor
        val folder = "build/generated/vscode"
        generated.copyTo(file("$folder/net/arcana/friendsforlife/${generated.name}"), overwrite = true)
        (this as org.gradle.plugins.ide.eclipse.model.Classpath).entries
            .add(org.gradle.plugins.ide.eclipse.model.SourceFolder(folder, "bin/main"))
    }
}

val releaseVersion = "1.4.1"
// Fabric Loader, also used by the smoke test server. Targets that need a newer one set deps.fabric_loader.
val fabricLoader = (findProperty("deps.fabric_loader") as String?) ?: "0.17.1"

fun prop(name: String, consumer: (prop: String) -> Unit) {
    (findProperty(name) as? String?)
        ?.let(consumer)
}

val minecraft = property("deps.minecraft") as String;
/** Whether this target's Minecraft is [version] or newer, e.g. mcAtLeast("1.21.5") (Stonecutter's version ordering) */
fun mcAtLeast(version: String) = stonecutter.eval(minecraft, ">=$version")

modstitch {
    minecraftVersion = minecraft

    // Alternatively use stonecutter.eval if you have a lot of versions to target.
    // https://stonecutter.kikugie.dev/stonecutter/guide/setup#checking-versions
    javaVersion = when (minecraft) {
        "1.20.1" -> 17
        "1.21.1" -> 21
        "1.21.10" -> 21
        "26.1.2" -> 25
        else -> throw IllegalArgumentException("Please store the java version for ${property("deps.minecraft")} in build.gradle.kts!")
    }

    // If parchment doesn't exist for a version yet you can safely
    // omit the "deps.parchment" property from your versioned gradle.properties
    parchment {
        prop("deps.parchment") { mappingsVersion = it }
    }

    // This metadata is used to fill out the information inside
    // the metadata files found in the templates folder.
    metadata {
        modId = "friendsforlife"
        modName = "Friends For Life"
        modVersion = releaseVersion
        modGroup = "net.arcana"
        modAuthor = "conbo, jjorge"
        modDescription = "Take your pets on your next adventure with this QoL mod!"

        fun <K : Any, V : Any> MapProperty<K, V>.populate(block: MapProperty<K, V>.() -> Unit) {
            block()
        }

        replacementProperties.populate {
            // You can put any other replacement properties/metadata here that
            // modstitch doesn't initially support. Some examples below.
            put("mod_issue_tracker", "https://github.com/justross/friends-for-life/issues")
            put(
                "pack_format", when (property("deps.minecraft")) {
                    "1.20.1" -> 15
                    "1.21.1" -> 34
                    "1.21.10" -> 46
                    "26.1.2" -> 84
                    else -> throw IllegalArgumentException("Please store the resource pack version for ${property("deps.minecraft")} in build.gradle.kts! https://minecraft.wiki/w/Pack_format")
                }.toString()
            )
        }
    }

    // Fabric Loom (Fabric)
    loom {
        // It's not recommended to store the Fabric Loader version in properties.
        // Make sure it's up to date.
        fabricLoaderVersion = fabricLoader

        // Configure loom like normal in this block.
        configureLoom {
            if (property("deps.minecraft") == "1.21.10") {
                accessWidenerPath.set(
                    file("src/main/resources/friendsforlife.accesswidener")
                )
            }
            runs {
                maybeCreate("client").apply {
                    property("fabric.development", "true")
                    programArgs("--username", "TestPlayer")
                }

                maybeCreate("server").apply {
                    property("fabric.development", "true")
                }
            }
        }
    }

    // ModDevGradle (NeoForge, Forge, Forgelike)
    moddevgradle {
        prop("deps.forge") { forgeVersion = it }
        prop("deps.neoform") { neoFormVersion = it }
        prop("deps.neoforge") { neoForgeVersion = it }
        prop("deps.mcp") { mcpVersion = it }

        // Configures client and server runs for MDG, it is not done by default
        defaultRuns()

        // This block configures the `neoforge` extension that MDG exposes by default,
        // you can configure MDG like normal from here
        configureNeoForge {
            runs.all {
                disableIdeRun()
            }
        }
    }

    mixin {
        // You do not need to specify mixins in any mods.json/toml file if this is set to
        // true, it will automatically be generated.
        addMixinsToModManifest = true

        configs.register("friendsforlife")
        // Happy ghasts are in the game from 1.21.6; before, other mods' mobs have mixins of their own
        configs.register(if (mcAtLeast("1.21.6")) "friendsforlife-happyghast" else "friendsforlife-compat")

        // Most of the time you won't ever need loader specific mixins.
        // If you do, simply make the mixin file and add it like so for the respective loader:
        // if (isLoom) configs.register("friendsforlife-fabric")
        // if (isModDevGradleRegular) configs.register("friendsforlife-neoforge")
        // if (isModDevGradleLegacy) configs.register("friendsforlife-forge")
    }
}

// Stonecutter constants for mod loaders.
// See https://stonecutter.kikugie.dev/stonecutter/guide/comments#condition-constants
var constraint: String = name.split("-")[1]
stonecutter {
    consts(
        "fabric" to constraint.equals("fabric"),
        "neoforge" to constraint.equals("neoforge"),
        "forge" to constraint.equals("forge"),
        "vanilla" to constraint.equals("vanilla")
    )

    // Pure renames in Minecraft 26.1, applied when switching versions instead of a //? if around every use.
    // These have no identifier, so they apply to every file (one with an identifier only applies where a file names it).
    // ResourceLocation is now Identifier. A regex, for whole words only, so CompatResourceLocation is left alone.
    // (Stonecutter allows only one regex replacement without an identifier.)
    regexReplacement {
        direction = eval(current.version, ">=26.1")
        sourcePattern = "\\bResourceLocation\\b"
        targetValue = "Identifier"
        targetPattern = "\\bIdentifier\\b"
        sourceValue = "ResourceLocation"
    }
}

// All dependencies should be specified through modstitch's proxy configuration.
// Wondering where the "repositories" block is? Go to "stonecutter.gradle.kts"
// If you want to create proxy configurations for more source sets, such as client source sets,
// use the modstitch.createProxyConfigurations(sourceSets["client"]) function.
dependencies {
    modstitch.loom {
        modstitchModImplementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api_version")}")

        modstitchModImplementation("io.wispforest:owo-lib:${property("deps.owo_version")}")
//        modstitchModImplementation("com.terraformersmc:modmenu:${property("deps.modmenu_version")}")
        annotationProcessor("io.wispforest:owo-lib:${property("deps.owo_version")}")
    }

    modstitch.moddevgradle {
        // owo-lib's POM lists a Forgified Fabric API build that isn't published anywhere; owo-lib's jar embeds it
        // anyway, and this mod's NeoForge code doesn't use Fabric API, so leave it out
        modstitchModImplementation("io.wispforest:owo-lib-neoforge:${property("deps.owo_version")}") {
            exclude(group = "org.sinytra.forgified-fabric-api")
        }
    }

    // Anything else in the dependencies block will be used for all platforms.
}

// owo-lib's published POM can list older endec versions than the ones it was compiled against and bundles
// (owo-lib-neoforge 0.12.28+1.21.10: POM says endec 0.1.8, jar bundles 0.1.11). In dev runs Gradle's older
// copies win and owo crashes with NoSuchMethodError, so targets that need it pin them to the bundled versions.
// Format: deps.endec_versions=<artifact>:<version>,...
prop("deps.endec_versions") { spec ->
    val pinned = spec.split(",").associate { it.trim().substringBefore(":") to it.trim().substringAfter(":") }
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.wispforest" || requested.group == "io.wispforest.endec") {
                pinned[requested.name]?.let { useVersion(it) }
            }
        }
    }
}

// Jars are named friendsforlife-<version>+<target>.jar, e.g. friendsforlife-1.4.0+1.21.10-neoforge.jar
// (AbstractArchiveTask, not Jar: Loom's remapJar extends org.gradle.jvm.tasks.Jar, which withType<Jar> misses)
tasks.withType<AbstractArchiveTask>().configureEach {
    archiveVersion.set("$releaseVersion+${project.name}")
}

// Ship only this loader's metadata. A Fabric jar that also contains META-INF/mods.toml is loaded by Forge as a
// (broken) native mod instead of being handed to Sinytra Connector, which is how the 1.20.1 Fabric jar runs on Forge.
tasks.named<Jar>("jar") {
    when (project.name.substringAfterLast('-')) {
        "fabric" -> exclude("META-INF/mods.toml", "META-INF/neoforge.mods.toml")
        "neoforge" -> exclude("fabric.mod.json", "META-INF/mods.toml")
    }
}

// ---------------------------------------------------------------------------------------------
// Publishing to Modrinth and CurseForge. See PUBLISHING.md.
//   Dry run, all versions:  ./gradlew chiseledPublish -Ppublish.dry_run=true
//   Publish, all versions:  ./gradlew chiseledPublish   (tokens in secrets.properties, which git ignores)
// ---------------------------------------------------------------------------------------------
val loader = project.name.substringAfterLast('-')
val publishDryRun = (findProperty("publish.dry_run") as String?).toBoolean()

// API tokens: read from secrets.properties in the project root (git-ignored; copy secrets.properties.example),
// falling back to the MODRINTH_TOKEN / CURSEFORGE_TOKEN environment variables.
val secrets = Properties().apply {
    rootProject.file("secrets.properties").takeIf { it.isFile }?.reader()?.use { load(it) }
}
fun token(key: String, envVar: String): String =
    secrets.getProperty(key)?.trim().takeUnless { it.isNullOrEmpty() } ?: System.getenv(envVar).orEmpty().trim()
val modrinthToken = token("modrinth.token", "MODRINTH_TOKEN")
val curseforgeToken = token("curseforge.token", "CURSEFORGE_TOKEN")
val curseforgeApiKey = token("curseforge.api_key", "CURSEFORGE_API_KEY") // only for downloading Homestead; not the upload token
val modrinthId = (findProperty("publish.modrinth_id") as String?).orEmpty()
val curseforgeId = (findProperty("publish.curseforge_id") as String?).orEmpty()
val publishMcVersions = (property("publish.minecraft_versions") as String).split(",").map { it.trim() }
// The Fabric 1.20.1 jar also runs on Forge 1.20.1 through Sinytra Connector (with Forgified Fabric API), so it's
// listed for Forge too, with those as optional dependencies. Its smoke test covers Forge (see connector.forge).
val alsoForge = loader == "fabric" && minecraft == "1.20.1"

/** The first "## " section of CHANGELOG.md, without its heading. */
fun latestChangelog(): String {
    val lines = rootProject.file("CHANGELOG.md").readLines()
    val start = lines.indexOfFirst { it.startsWith("## ") }
    if (start < 0) return ""
    val end = lines.drop(start + 1).indexOfFirst { it.startsWith("## ") }.let { if (it < 0) lines.size else start + 1 + it }
    return lines.subList(start + 1, end).joinToString("\n").trim()
}

// mod-publish-plugin is bundled (and pinned to 0.8.4) by Modstitch, so it is applied here rather than in plugins {}
apply(plugin = "me.modmuss50.mod-publish-plugin")

configure<me.modmuss50.mpp.ModPublishExtension> {
    file.set(modstitch.finalJarTask.flatMap { it.archiveFile })
    displayName.set("Friends For Life $releaseVersion ($minecraft ${when {
        loader == "neoforge" -> "NeoForge"
        alsoForge -> "Fabric/Forge"
        else -> "Fabric"
    }})")
    version.set("$releaseVersion+${project.name}")
    changelog.set(providers.provider { latestChangelog() })
    type.set(
        when ((findProperty("publish.release_type") as String?) ?: "beta") {
            "release" -> STABLE
            "alpha" -> ALPHA
            else -> BETA
        }
    )
    modLoaders.add(loader)
    if (alsoForge) modLoaders.add("forge")
    dryRun.set(publishDryRun)

    modrinth {
        projectId.set(modrinthId)
        accessToken.set(modrinthToken)
        minecraftVersions.addAll(publishMcVersions)
        // Pinned to the owo-lib build this jar is built and smoke-tested against (deps.owo_version), as in 1.3.x:
        // owo-lib builds only work with matching builds of the mod. The plugin looks the version number up on Modrinth.
        // NeoForge needs nothing else: owo-lib's NeoForge builds embed Forgified Fabric API, and this mod's NeoForge
        // code doesn't use Fabric API. On Fabric, the mod and owo-lib both use Fabric API (any version for the game).
        requires {
            slug.set("owo-lib")
            version.set(property("deps.owo_version") as String)
        }
        if (loader == "fabric") requires("fabric-api")
        if (alsoForge) optional("connector", "forgified-fabric-api")
    }

    curseforge {
        projectId.set(curseforgeId)
        accessToken.set(curseforgeToken)
        minecraftVersions.addAll(publishMcVersions)
        clientRequired.set(true)
        serverRequired.set(true)
        requires("owo-lib")
        if (loader == "fabric") requires("fabric-api")
        if (alsoForge) optional("sinytra-connector", "forgified-fabric-api")
    }
}

// Fail before uploading anything if the IDs or tokens are missing (skipped for dry runs).
val publishRequirements = mapOf(
    "publishModrinth" to listOf(
        "publish.modrinth_id in gradle.properties" to { modrinthId.isNotBlank() },
        "modrinth.token in secrets.properties" to { modrinthToken.isNotBlank() },
    ),
    "publishCurseforge" to listOf(
        "publish.curseforge_id in gradle.properties" to { curseforgeId.isNotBlank() },
        "curseforge.token in secrets.properties" to { curseforgeToken.isNotBlank() },
    ),
)
// Building a target on its own, when it isn't the active Stonecutter version, produces a jar with no classes.
// Refuse to upload one (also on dry runs).
val publishedJar = modstitch.finalJarTask.flatMap { it.archiveFile }
tasks.matching { it.name in publishRequirements }.configureEach {
    val requirements = publishRequirements.getValue(name)
    doFirst {
        val jar = publishedJar.get().asFile
        val hasClasses = ZipFile(jar).use { it.getEntry("net/arcana/friendsforlife/Init.class") != null }
        if (!hasClasses) throw GradleException(
            "${jar.name} contains no mod classes. Publish with ./gradlew chiseledPublish, or make ${project.name} the active Stonecutter version first."
        )
        if (publishDryRun) return@doFirst
        val missing = requirements.filterNot { it.second() }.map { it.first }
        if (missing.isNotEmpty()) throw GradleException("Can't run $name, missing: ${missing.joinToString()}")
    }
}

// ---------------------------------------------------------------------------------------------
// Smoke tests: start a real dedicated server with the built jar and the dependencies players install, then check
// that the mod works. The 1.20.1 Fabric jar is also tested on Forge 1.20.1 through Sinytra Connector.
//   All targets:  ./gradlew chiseledSmokeTest
//   One target:   ./gradlew :1.21.1-neoforge:smokeTest   (only for the active Stonecutter version)
// Servers are installed once into .gradle/smoke-test; each run starts from a fresh world. Logs of each run go to
// build/smoke-test/. A run fails if the server doesn't start, a gameplay check (src/selftest) fails, a mod item is
// missing, a crash report is written, or the log shows mixin/dependency failures or errors from this mod.
// ---------------------------------------------------------------------------------------------
// Forge 1.20.1 through Sinytra Connector: the mods it runs this Fabric jar with (smoke test and Prism instance)
prop("connector.forge") {
    // The maven.modrinth artifacts come from the Modrinth repository that Modstitch already adds
    val connectorMods = configurations.create("connectorMods") {
        isTransitive = false
        isCanBeConsumed = false
    }
    (property("connector.mods") as String).split(",").forEach { dependencies.add(connectorMods.name, it.trim()) }
}

// Gameplay checks from the testing checklist (src/selftest, versioned by Stonecutter like src/main). They're only in
// the jar the smoke tests run, which is the release jar plus the selftest classes; SelfTestHook starts them when the
// server runs with -Dfriendsforlife.selftest=true. See SelfTests for what they check.
val selftest: SourceSet = sourceSets.create("selftest") {
    compileClasspath += sourceSets["main"].compileClasspath + sourceSets["main"].output
    runtimeClasspath += sourceSets["main"].runtimeClasspath + sourceSets["main"].output
}
val selftestDevJar = tasks.register<Jar>("selftestDevJar") {
    group = "verification"
    archiveClassifier.set("selftest-dev")
    from(sourceSets["main"].output, selftest.output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    when (loader) { // only this loader's metadata, as in the release jar
        "fabric" -> exclude("META-INF/mods.toml", "META-INF/neoforge.mods.toml")
        "neoforge" -> exclude("fabric.mod.json", "META-INF/mods.toml")
    }
}
// Fabric jars are remapped to intermediary names like the release jar; NeoForge, and Fabric from 26.1 (unobfuscated:
// no intermediary names), run Mojang names as built
val selftestJar: TaskProvider<out AbstractArchiveTask> = if (loader == "fabric" && !mcAtLeast("26.1")) {
    tasks.register<net.fabricmc.loom.task.RemapJarTask>("selftestJar") {
        group = "verification"
        inputFile.set(selftestDevJar.flatMap { it.archiveFile })
        archiveClassifier.set("selftest")
    }
} else selftestDevJar

val smokeMods = configurations.create("smokeTestMods") {
    isTransitive = false
    isCanBeConsumed = false
}
when (loader) {
    "fabric" -> {
        dependencies.add(smokeMods.name, "net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api_version")}")
        dependencies.add(smokeMods.name, "io.wispforest:owo-lib:${property("deps.owo_version")}")
    }
    "neoforge" -> dependencies.add(smokeMods.name, "io.wispforest:owo-lib-neoforge:${property("deps.owo_version")}")
}

class SmokeServer(
    val label: String,
    val dir: File,
    val install: (java: String) -> Unit,
    val command: (java: String) -> List<String>,
    val mods: () -> Collection<File>,
    /** Gameplay checks that must have run and passed, for ones that are skipped without a mod this server has */
    val expectedChecks: List<String> = emptyList(),
) {
    fun with(name: String, extraMods: () -> Collection<File>, expectedChecks: List<String>) =
        SmokeServer("$label with $name", dir, install, command, { mods() + extraMods() }, expectedChecks)
}

/** A property's comma-separated mods, resolved without their dependencies */
fun smokeExtraMods(propertyName: String): Configuration? = (findProperty(propertyName) as String?)?.let { mods ->
    configurations.create(propertyName.split('.', '_').joinToString("") { it.replaceFirstChar(Char::uppercase) }.replaceFirstChar(Char::lowercase)) {
        isTransitive = false
        isCanBeConsumed = false
    }.also { configuration -> mods.split(",").forEach { dependencies.add(configuration.name, it.trim()) } }
}

val smokeRoot = rootProject.file(".gradle/smoke-test/servers")
val argsFile = if (System.getProperty("os.name").startsWith("Windows")) "win_args.txt" else "unix_args.txt"

fun smokeDownload(url: String, to: File) {
    to.parentFile.mkdirs()
    val part = File(to.path + ".part")
    uri(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
    if (!part.renameTo(to)) throw GradleException("Couldn't move $part to $to")
}

fun smokeExec(dir: File, command: List<String>, log: File) {
    val process = ProcessBuilder(command).directory(dir).redirectErrorStream(true).redirectOutput(log).start()
    if (process.waitFor() != 0) throw GradleException("${command.joinToString(" ")} failed, see $log")
}

/** A server installed by a Forge/NeoForge installer, started through its generated JVM args file. */
fun installerServer(label: String, key: String, installerUrl: String, libraryPath: String, mods: () -> Collection<File>): SmokeServer {
    val dir = smokeRoot.resolve(key)
    return SmokeServer(label, dir,
        install = { java ->
            if (!dir.resolve("$libraryPath/$argsFile").isFile) {
                val installer = dir.resolve("installer.jar")
                smokeDownload(installerUrl, installer)
                smokeExec(dir, listOf(java, "-jar", installer.path, "--installServer"), dir.resolve("install.log"))
            }
        },
        command = { java -> listOf(java, "-Xmx2G", "@$libraryPath/$argsFile", "nogui") },
        mods = mods,
    )
}

val smokeServers = buildList {
    when (loader) {
        "fabric" -> {
            val dir = smokeRoot.resolve("fabric-$minecraft-$fabricLoader")
            add(SmokeServer("Fabric $minecraft", dir,
                install = {
                    val launcher = dir.resolve("fabric-server-launch.jar")
                    if (!launcher.isFile) {
                        @Suppress("UNCHECKED_CAST")
                        val installers = groovy.json.JsonSlurper()
                            .parse(uri("https://meta.fabricmc.net/v2/versions/installer").toURL()) as List<Map<String, Any>>
                        val installer = installers.first { it["stable"] == true }["version"]
                        smokeDownload("https://meta.fabricmc.net/v2/versions/loader/$minecraft/$fabricLoader/$installer/server/jar", launcher)
                    }
                },
                command = { java -> listOf(java, "-Xmx2G", "-jar", "fabric-server-launch.jar", "nogui") },
                mods = { smokeMods.files },
            ))
        }
        "neoforge" -> {
            val version = property("deps.neoforge") as String
            add(installerServer("NeoForge $minecraft", "neoforge-$version",
                "https://maven.neoforged.net/releases/net/neoforged/neoforge/$version/neoforge-$version-installer.jar",
                "libraries/net/neoforged/neoforge/$version") { smokeMods.files })
        }
    }
    // Forge through Connector, for targets that set it up (see the Connector section above)
    val connectorMods = configurations.findByName("connectorMods")
    val forge = findProperty("connector.forge") as String?
    if (connectorMods != null && forge != null) {
        val version = "$minecraft-$forge"
        add(installerServer("Forge $minecraft (Connector)", "forge-$version",
            "https://maven.minecraftforge.net/net/minecraftforge/forge/$version/forge-$version-installer.jar",
            "libraries/net/minecraftforge/forge/$version") { connectorMods.files })
    }
    // Each server again with Vanilla Backport, which adds the happy ghast and nautilus to the versions before them
    toList().forEach { server ->
        val mods = smokeExtraMods(if ("Connector" in server.label) "smoke.vanilla_backport_forge" else "smoke.vanilla_backport")
        if (mods != null) add(server.with("Vanilla Backport", { mods.files },
            listOf("happy_ghast", "collar_and_summon_backported_nautilus")))
    }
    // The mobs that add-on mods make tamable (AddonPetKind). Tameable Ribbits is only in the Homestead pack, so it's
    // tested if "Run FFL Homestead" has downloaded that
    smokeExtraMods("smoke.addon_pets")?.let { mods ->
        val ribbitsJar = Regex("overrides/mods/tameableribbits-[^/]*\\.jar")
        val pack = rootProject.file(".gradle/modpacks").listFiles().orEmpty().filter { it.extension == "mrpack" || it.extension == "zip" }
            .sortedByDescending { it.lastModified() }
            .firstOrNull { file -> ZipFile(file).use { zip -> zip.entries().asSequence().any { ribbitsJar.matches(it.name) } } }
        val ribbits = pack?.let {
            zipTree(it).matching { include("overrides/mods/tameableribbits-*.jar") }
        }
        add(first().with("add-on pets", { mods.files + ribbits?.files.orEmpty() },
            listOf("addon_pet_mossbloom", "addon_pet_minisheep", "hamster_items") + if (pack != null) listOf("addon_pet_ribbit") else emptyList()))
    }
    // Horse carts, which are entities tied to a horse that gets summoned (issue #2)
    smokeExtraMods("smoke.horse_carts")?.let { mods ->
        add(first().with("horse carts", { mods.files }, listOf("horse_cart", "horse_cart_left_in_unloaded_chunk_same_dimension",
            "horse_cart_left_in_unloaded_chunk_other_dimension")))
    }
}

val smokeItems = listOf("collar", "pet_roster", "ocarina") + listOf(
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
    "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
).map { "${it}_ocarina" }

// Two pet records written into the world before it starts, to test how loaded copies of a pet are told apart
// (PetData#generation). Pet P was summoned twice (count 2) and is wolf ...0b; pet Q has a pre-1.4.0 record (count 0)
// whose entity never loads.
fun smokeUuid(n: Int) = UUID(0L, n.toLong())
fun smokeUuidNbt(n: Int) = "[I;0,0,0,$n]"
val smokePetP = smokeUuid(1)
val smokePetQ = smokeUuid(2)

/** Minimal NBT writer, enough for the pet records. */
class Nbt(val type: Int, val write: (DataOutputStream) -> Unit)
fun nbtByte(v: Int) = Nbt(1) { it.writeByte(v) }
fun nbtInt(v: Int) = Nbt(3) { it.writeInt(v) }
fun nbtLong(v: Long) = Nbt(4) { it.writeLong(v) }
fun nbtString(v: String) = Nbt(8) { it.writeUTF(v) }
fun nbtUuid(uuid: UUID) = Nbt(11) { out ->
    out.writeInt(4)
    listOf(uuid.mostSignificantBits, uuid.leastSignificantBits).forEach {
        out.writeInt((it ushr 32).toInt()); out.writeInt(it.toInt())
    }
}
fun nbtCompound(vararg entries: Pair<String, Nbt>) = Nbt(10) { out ->
    entries.forEach { (key, value) -> out.writeByte(value.type); out.writeUTF(key); value.write(out) }
    out.writeByte(0)
}
fun nbtList(vararg items: Nbt) = Nbt(9) { out ->
    out.writeByte(10); out.writeInt(items.size); items.forEach { it.write(out) }
}

fun smokePetRecord(pet: UUID, entity: UUID, generation: Int,
                   entityData: Nbt = nbtCompound("id" to nbtString("minecraft:wolf"))) = nbtCompound(
    "FriendsForLifeEntityUUID" to nbtUuid(pet), "EntityUUID" to nbtUuid(entity), "Generation" to nbtInt(generation),
    "OwnerUuid" to nbtUuid(smokeUuid(99)), "OwnerName" to nbtString("SmokeTest"), "collarItem" to nbtCompound(),
    "x" to nbtInt(0), "y" to nbtInt(-60), "z" to nbtInt(0), "tameDate" to nbtLong(0), "homePos" to nbtLong(0),
    "homeDim" to nbtString(""), "EntityData" to entityData,
    "FollowMode" to nbtString("COMPANION"),
)

fun writeSmokePets(worldDir: File) {
    val file = worldDir.resolve("data/friends_for_life_tracked_pets.dat").apply { parentFile.mkdirs() }
    val root = nbtCompound("data" to nbtCompound(
        "pets" to nbtList(
            smokePetRecord(smokePetP, smokeUuid(11), 2), smokePetRecord(smokePetQ, smokeUuid(98), 0),
            // Broken pets the gameplay checks expect to be untracked when the world loads: one that 1.3.x turned into
            // a pig (no type and no position), and one of a type from a removed mod. The first one's pig is entity 40.
            smokePetRecord(smokeUuid(3), smokeUuid(40), 0, nbtCompound("Health" to nbtInt(10))),
            smokePetRecord(smokeUuid(4), smokeUuid(41), 0, nbtCompound("id" to nbtString("removedmod:dragon"))),
        ),
        "recreatedPets" to nbtList(),
    ))
    DataOutputStream(GZIPOutputStream(file.outputStream())).use { out ->
        out.writeByte(10); out.writeUTF(""); root.write(out)
    }
}

fun smokeWolf(x: Int, entity: Int, pet: UUID, generation: Int?): String {
    val petInts = "[I;0,0,0,${pet.leastSignificantBits}]"
    val stamp = generation?.let { ",FriendsForLifeGeneration:$it" } ?: ""
    return "summon minecraft:wolf $x -60 6 {UUID:${smokeUuidNbt(entity)},FriendsForLifeEntityUUID:$petInts$stamp}"
}

// Console commands run once the server is up. Placing the items proves they're registered; summoning and killing
// pets runs the mod's mixins and entity load/unload handling; the wolves at the end test telling pet copies apart.
val smokeCommands = buildList {
    add("forceload add 0 0")
    add("setblock 0 -60 0 minecraft:chest")
    smokeItems.forEach { add("item replace block 0 -60 0 container.0 with friendsforlife:$it") }
    listOf("wolf", "cat", "parrot", "horse", "llama").forEachIndexed { i, mob -> add("summon minecraft:$mob ${2 + i} -60 2") }
    add("kill @e[type=!minecraft:player]")

    add(smokeWolf(2, 10, smokePetP, 1)) // older summon than the record: must be removed
    add(smokeWolf(3, 11, smokePetP, 2)) // the pet: must stay
    add(smokeWolf(4, 12, smokePetP, 2)) // same summon while the pet is loaded: duplicate, removed after 2 ticks
    add(smokeWolf(5, 20, smokePetQ, null)) // unstamped copy (pre-1.4.0) of a pet whose entity isn't loaded: adopted
    add("execute if entity ${smokeUuid(10)} run say FFL-SMOKE old copy survived")
    add("execute unless entity ${smokeUuid(11)} run say FFL-SMOKE current copy removed")
    add("execute if entity ${smokeUuid(12)} run say FFL-SMOKE duplicate survived")
    add("execute unless entity ${smokeUuid(20)} run say FFL-SMOKE adopted copy removed")
    // A collared Companion pet is invulnerable through vanilla's flag, but saves it as false (read through the save
    // code by data get); other entities keep their saved flag
    add("damage ${smokeUuid(11)} 1")
    add("data get entity ${smokeUuid(11)} Invulnerable")
    add("summon minecraft:wolf 6 -60 6 {UUID:${smokeUuidNbt(30)},Invulnerable:1b}")
    add("data get entity ${smokeUuid(30)} Invulnerable")
    add("save-all flush")
}

val smokeProblemPatterns = listOf(
    Regex("(?i)mixin apply failed|InvalidMixinException|MixinApplyError|MixinTransformerError"),
    Regex("Missing or unsupported mandatory dependencies|Incompatible mods? found|Could not execute entrypoint"),
    Regex("/(ERROR|FATAL)].*(friendsforlife|net\\.arcana)"),
    Regex("^\\s+at net\\.arcana\\."),
    Regex("Unknown item 'friendsforlife:"),
)
// Expected while the gameplay checks run: their fake player isn't in the server's player list
val smokeExpectedErrors = listOf(Regex("Could not find player to update pet list for removed pet"))

fun runSmokeServer(server: SmokeServer, java: String, jar: File, log: File): List<String> {
    server.dir.mkdirs()
    server.install(java)
    listOf("world", "logs", "crash-reports", "mods").forEach { server.dir.resolve(it).deleteRecursively() }
    writeSmokePets(server.dir.resolve("world"))
    writeSelftestDatapack(server.dir.resolve("world/datapacks/ffl_selftest"))
    val modsDir = server.dir.resolve("mods").apply { mkdirs() }
    (server.mods() + jar).forEach { it.copyTo(modsDir.resolve(it.name)) }
    server.dir.resolve("eula.txt").writeText("eula=true\n")
    server.dir.resolve("server.properties").writeText(
        listOf(
            "online-mode=false", "server-port=${ServerSocket(0).use { it.localPort }}", "level-type=minecraft\\:flat", "generate-structures=false",
            "spawn-protection=0", "view-distance=4", "simulation-distance=4", "max-tick-time=-1", "sync-chunk-writes=false",
            "pause-when-empty-seconds=0", // 1.21.2+ stops ticking without players; the gameplay checks' fake player doesn't count
        ).joinToString("\n", postfix = "\n")
    )

    val output = Collections.synchronizedList(mutableListOf<String>())
    val started = AtomicBoolean(false)
    val selftestsDone = AtomicBoolean(false)
    val command = server.command(java).toMutableList().apply { add(1, "-Dfriendsforlife.selftest=true") }
    val process = ProcessBuilder(command).directory(server.dir).redirectErrorStream(true).start()
    val reader = kotlin.concurrent.thread(isDaemon = true) {
        process.inputStream.bufferedReader().forEachLine { line ->
            output += line
            if ("Done (" in line) started.set(true)
            if ("FFL-SELFTEST DONE" in line) selftestsDone.set(true)
        }
    }
    val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(10) // first run downloads a lot
    while (!started.get() && process.isAlive && System.nanoTime() < deadline) Thread.sleep(250)
    // The gameplay checks run first: the commands below kill every entity
    val selftestDeadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3)
    while (started.get() && !selftestsDone.get() && process.isAlive && System.nanoTime() < selftestDeadline) Thread.sleep(250)
    if (started.get()) {
        val console = process.outputStream.bufferedWriter()
        try {
            (smokeCommands + "stop").forEach {
                console.write(it); console.newLine(); console.flush()
                Thread.sleep(250)
            }
        } catch (e: IOException) {
            // The server stopped (crashed) while commands were being sent; the checks below report why
        }
        process.waitFor(2, TimeUnit.MINUTES)
    }
    if (process.isAlive) process.destroyForcibly().waitFor()
    reader.join(5000)
    val lines = synchronized(output) { output.toList() }
    log.parentFile.mkdirs()
    log.writeText(lines.joinToString("\n", postfix = "\n"))

    val problems = mutableListOf<String>()
    if (!started.get()) problems += "the server didn't finish starting"
    server.dir.resolve("crash-reports").listFiles()?.forEach { problems += "crash report: ${it.path}" }
    if (started.get()) {
        if (!selftestsDone.get()) problems += "the gameplay checks didn't finish"
        problems += lines.filter { "FFL-SELFTEST FAIL" in it }.map { it.substringAfter("FFL-SELFTEST ") }
        problems += server.expectedChecks.filter { check -> lines.none { it.endsWith("FFL-SELFTEST PASS $check") } }
            .map { "the gameplay check $it didn't pass or didn't run" }
        lines.filter { "FFL-SELFTEST WARN" in it || "FFL-SELFTEST INFO" in it || "FFL-SELFTEST DONE" in it }
            .forEach { logger.lifecycle("    ${server.label}: ${it.substringAfter("FFL-SELFTEST ")}") }
        // The chest's slots ("Replaced a slot at x, y, z"), not entities' ("... on <entity>") from the gameplay checks
        val placed = lines.count { "Replaced a slot" in it && "Replaced a slot on" !in it }
        if (placed != smokeItems.size) problems += "only $placed of ${smokeItems.size} mod items could be placed"
        if (lines.none { "Removing an old copy of pet $smokePetP" in it }) problems += "an old copy of a pet wasn't removed"
        if (lines.none { "Removing a duplicate of pet $smokePetP" in it }) problems += "a duplicate of a pet wasn't removed"
        problems += lines.filter { "FFL-SMOKE" in it && "say " !in it }
        if (lines.none { "Target is invulnerable" in it }) problems += "a collared Companion pet wasn't invulnerable"
        val savedFlags = lines.mapNotNull { Regex("has the following entity data: (\\d)b").find(it)?.groupValues?.get(1) }
        if (savedFlags != listOf("0", "1")) {
            problems += "saved Invulnerable flags were $savedFlags, expected [0, 1] (collared pet, then another wolf)"
        }
    }
    problems += lines.filter { line ->
        smokeProblemPatterns.any { it.containsMatchIn(line) } && smokeExpectedErrors.none { it.containsMatchIn(line) }
    }.distinct().take(25)
    return problems
}

val smokeJava = javaToolchains.launcherFor { languageVersion.set(modstitch.javaVersion.map { JavaLanguageVersion.of(it) }) }
val smokeJar = selftestJar.flatMap { it.archiveFile }

tasks.register("smokeTest") {
    group = "verification"
    description = "Starts a server with this jar on " + smokeServers.joinToString { it.label } + " and checks the mod works"
    dependsOn(selftestJar)
    gradle.sharedServices.registrations.findByName("friendsforlifeSmokeTest")?.let { usesService(it.service) }
    doLast {
        val jar = smokeJar.get().asFile
        if (ZipFile(jar).use { it.getEntry("net/arcana/friendsforlife/Init.class") == null || it.getEntry("net/arcana/friendsforlife/selftest/SelfTests.class") == null }) throw GradleException(
            "${jar.name} contains no mod classes. Use ./gradlew chiseledSmokeTest, or make ${project.name} the active Stonecutter version first."
        )
        val java = smokeJava.get().executablePath.asFile.path
        val failures = smokeServers.mapNotNull { server ->
            val log = layout.buildDirectory.file("smoke-test/${server.label.replace(Regex("[^A-Za-z0-9.]+"), "-")}.log").get().asFile
            logger.lifecycle("Smoke test: ${server.label}...")
            val start = System.nanoTime()
            val problems = runSmokeServer(server, java, jar, log)
            val seconds = (System.nanoTime() - start) / 1_000_000_000
            if (problems.isEmpty()) {
                logger.lifecycle("Smoke test: ${server.label} passed (${seconds}s)")
                null
            } else {
                "${server.label} failed (log: ${log.path}):\n" + problems.joinToString("\n") { "    $it" }
            }
        }
        if (failures.isNotEmpty()) throw GradleException("Smoke test\n" + failures.joinToString("\n"))
    }
}

// ---------------------------------------------------------------------------------------------
// Prism Launcher instances: play-test the built jars as players install them, with a debugger attached.
//   ./gradlew preparePrismInstances  builds every jar and sets up all instances, without launching them
//   ./gradlew runForgeConnector      Forge 1.20.1 through Sinytra Connector (the 1.20.1 Fabric jar), and launches it
//   ./gradlew runNeoForgePrism       NeoForge 1.21.1 and 1.21.10, and launches them
// (registered in stonecutter.gradle.kts, they work whichever version is active). Instances are named
// "FFL <loader> <Minecraft version>", get the dependencies from Modrinth by the version numbers the Modrinth listing
// requires, and run on Java 17 (1.20.1) or 21 (1.21.1+), found in /usr/lib/jvm, /usr/java, ~/.jdks or Prism's java folder.
// Debugger ports, so all can run at once: Forge 1.20.1 5005, NeoForge 1.21.1 5006, NeoForge 1.21.10 5007,
// Fabric 1.20.1 5008, Fabric 1.21.1 5009, Fabric 1.21.10 5010, Fabric 26.1 5011, Homestead 5012.
// Optional overrides (e.g. in ~/.gradle/gradle.properties): prism.command (launcher command), prism.data (Prism data
// folder), prism.java_17 / prism.java_21 (path to a java executable), prism.debug_port_<task prefix> (per target).
// ---------------------------------------------------------------------------------------------
// Test world: each instance gets a superflat world "FFL Test" (cheats on), generated once by the matching smoke-test
// server. On first join a datapack gives the player the collar, roster and plain ocarina, a stack of bones and the
// materials for crafting each mod item once (read from the recipes), summons three wolves, and places a crafting
// table next to a chest with the colored ocarinas. An existing world is never replaced (delete saves/FFL Test in the
// instance to get a new one), but its datapack is updated on every run; the kit is handed out once per player.
// The world is peaceful, and has forever pets owned by the Prism account's player at 5000 -60 5000 (Far Wolf, Far Cat
// and Far Parrot sitting, Far Horse; all Companion mode), far outside the spawn chunks, for testing summoning from
// unloaded chunks. The kit also builds a lit nether portal next to the player, linking to a glass room in the Nether
// with a Nether Wolf, for testing summoning across dimensions.
// Instances also start at 30% master volume with music off (set once; changes made in-game are kept).
val testWorldName = "FFL Test"

/** NBT reader for patching level.dat: compounds are LinkedHashMaps, lists (element type, items); other tags as-is. */
class NbtTag(val type: Int, var value: Any)
fun nbtRead(type: Int, input: DataInputStream): Any = when (type) {
    1 -> input.readByte(); 2 -> input.readShort(); 3 -> input.readInt(); 4 -> input.readLong()
    5 -> input.readFloat(); 6 -> input.readDouble(); 8 -> input.readUTF()
    7 -> ByteArray(input.readInt()).also { input.readFully(it) }
    11 -> IntArray(input.readInt()) { input.readInt() }
    12 -> LongArray(input.readInt()) { input.readLong() }
    9 -> { val element = input.readByte().toInt(); element to MutableList(input.readInt()) { NbtTag(element, nbtRead(element, input)) } }
    10 -> LinkedHashMap<String, NbtTag>().also { map ->
        while (true) {
            val t = input.readByte().toInt(); if (t == 0) break
            val key = input.readUTF(); map[key] = NbtTag(t, nbtRead(t, input))
        }
    }
    else -> throw GradleException("Unknown NBT tag type $type")
}
@Suppress("UNCHECKED_CAST")
fun nbtWrite(tag: NbtTag, out: DataOutputStream) {
    when (tag.type) {
        1 -> out.writeByte((tag.value as Byte).toInt()); 2 -> out.writeShort((tag.value as Short).toInt())
        3 -> out.writeInt(tag.value as Int); 4 -> out.writeLong(tag.value as Long)
        5 -> out.writeFloat(tag.value as Float); 6 -> out.writeDouble(tag.value as Double); 8 -> out.writeUTF(tag.value as String)
        7 -> (tag.value as ByteArray).let { out.writeInt(it.size); out.write(it) }
        11 -> (tag.value as IntArray).let { a -> out.writeInt(a.size); a.forEach { out.writeInt(it) } }
        12 -> (tag.value as LongArray).let { a -> out.writeInt(a.size); a.forEach { out.writeLong(it) } }
        9 -> (tag.value as Pair<Int, List<NbtTag>>).let { (element, items) ->
            out.writeByte(element); out.writeInt(items.size); items.forEach { nbtWrite(it, out) }
        }
        10 -> {
            (tag.value as Map<String, NbtTag>).forEach { (key, child) -> out.writeByte(child.type); out.writeUTF(key); nbtWrite(child, out) }
            out.writeByte(0)
        }
    }
}

/** Turns cheats on and sets the world's display name in a level.dat written by a dedicated server. */
@Suppress("UNCHECKED_CAST")
fun patchLevelDat(file: File) {
    val root = DataInputStream(GZIPInputStream(file.inputStream()).buffered()).use { input ->
        check(input.readByte().toInt() == 10); val name = input.readUTF(); name to NbtTag(10, nbtRead(10, input))
    }
    val data = ((root.second.value as Map<String, NbtTag>)["Data"]?.value as MutableMap<String, NbtTag>?)
        ?: throw GradleException("$file has no Data")
    data["allowCommands"] = NbtTag(1, 1.toByte())
    data["LevelName"] = NbtTag(8, testWorldName)
    data["Difficulty"] = NbtTag(1, 0.toByte()) // peaceful (singleplayer reads it from here, not server.properties)
    DataOutputStream(GZIPOutputStream(file.outputStream())).use { out ->
        out.writeByte(10); out.writeUTF(root.first); nbtWrite(root.second, out)
    }
}

/**
 * Ingredients for crafting each mod item once, totalled per item, from this target's built recipes. Ingredients are
 * "minecraft:x" strings from 1.21.2, {"item": ...} objects before; a list of choices or a tag uses its first item.
 */
fun recipeIngredients(): Map<String, Int> {
    val resources = layout.buildDirectory.dir("resources/main/data/friendsforlife").get().asFile
    val recipes = listOf("recipe", "recipes").map { resources.resolve(it) }.firstOrNull { it.isDirectory }
        ?: throw GradleException("No recipes in $resources")
    fun itemOf(ingredient: Any?): String = when (ingredient) {
        is String -> if (ingredient.startsWith("#")) throw GradleException("Tag ingredient $ingredient: add its item to the test kit by hand") else ingredient
        is Map<*, *> -> ingredient["item"] as String? ?: itemOf("#" + ingredient["tag"])
        is List<*> -> itemOf(ingredient.first())
        else -> throw GradleException("Unknown recipe ingredient $ingredient")
    }
    val totals = sortedMapOf<String, Int>()
    recipes.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }.forEach { file ->
        val recipe = groovy.json.JsonSlurper().parse(file) as Map<*, *>
        val items = (recipe["ingredients"] as List<*>?)?.map(::itemOf) ?: run {
            val key = recipe["key"] as Map<*, *>
            (recipe["pattern"] as List<*>).flatMap { row -> (row as String).filter { it != ' ' }.map { itemOf(key[it.toString()]) } }
        }
        items.forEach { totals.merge(it, 1, Int::plus) }
    }
    return totals
}

/** The datapack that gives the test kit. Function folders are "functions" up to 1.20.x and "function" from 1.21. */
fun dataPackFormat() = when (minecraft) { "1.20.1" -> 15; "1.21.1" -> 48; "1.21.10" -> 88; "26.1.2" -> 101
    else -> throw GradleException("Store the data pack format for $minecraft in dataPackFormat") }

/**
 * The smoke test world's data pack for the gameplay checks: parrots are uncollarable, so the check for the
 * friendsforlife:uncollarable tag has a tamable vanilla mob in it (the mod's own entries are other mods' mobs).
 */
fun writeSelftestDatapack(dir: File) {
    dir.deleteRecursively()
    val format = dataPackFormat()
    dir.resolve("pack.mcmeta").apply { parentFile.mkdirs() }.writeText(
        """{ "pack": { "description": "Friends For Life gameplay checks", "pack_format": $format, "min_format": $format, "max_format": $format } }""" + "\n"
    )
    val entityTypes = if (minecraft == "1.20.1") "entity_types" else "entity_type"
    dir.resolve("data/friendsforlife/tags/$entityTypes/uncollarable.json").apply { parentFile.mkdirs() }
        .writeText("""{ "replace": false, "values": ["minecraft:parrot"] }""" + "\n")
}

fun writeTestKitDatapack(dir: File) {
    dir.deleteRecursively()
    val format = dataPackFormat()
    val functions = if (minecraft == "1.20.1") "functions" else "function"
    dir.resolve("pack.mcmeta").apply { parentFile.mkdirs() }.writeText(
        """{ "pack": { "description": "Friends For Life test kit", "pack_format": $format, "min_format": $format, "max_format": $format } }""" + "\n"
    )
    dir.resolve("data/minecraft/tags/$functions/tick.json").apply { parentFile.mkdirs() }
        .writeText("""{ "values": ["ffl_test:tick"] }""" + "\n")
    val fn = dir.resolve("data/ffl_test/$functions").apply { mkdirs() }
    fn.resolve("tick.mcfunction").writeText("execute as @a[tag=!ffl_test_kit] at @s run function ffl_test:kit\n")
    // Inventory: the collar, roster and plain ocarina, bones, and the materials for crafting each mod item once.
    // A chest next to a crafting table: the colored ocarinas.
    val (colored, carried) = smokeItems.partition { it.endsWith("_ocarina") }
    val ingredients = recipeIngredients()
    if (carried.size + 1 + ingredients.size > 36) throw GradleException("The test kit doesn't fit in the inventory: $carried, $ingredients")
    if (colored.size > 27) throw GradleException("The colored ocarinas don't fit in one chest")
    fn.resolve("kit.mcfunction").writeText(buildList {
        carried.forEach { add("give @s friendsforlife:$it") }
        add("give @s minecraft:bone 64")
        ingredients.forEach { (item, count) -> add("give @s $item $count") }
        add("setblock ~-2 ~ ~ minecraft:crafting_table")
        add("setblock ~-2 ~ ~1 minecraft:chest")
        colored.forEachIndexed { slot, item -> add("item replace block ~-2 ~ ~1 container.$slot with friendsforlife:$item") }
        repeat(3) { add("summon minecraft:wolf ~${2 + it} ~ ~2") }
        if (mcAtLeast("26.1")) {
            // A nautilus to tame (with a pufferfish), collar and ride, in a pool dug into the ground 4 blocks west.
            // It needs water: it runs out of air on land.
            val extras = listOf("minecraft:pufferfish 8", "minecraft:saddle 1", "minecraft:iron_nautilus_armor 1")
            if (colored.size + extras.size > 27) throw GradleException("The nautilus items don't fit in the chest")
            extras.forEachIndexed { i, item -> add("item replace block ~-2 ~ ~1 container.${colored.size + i} with $item") }
            add("fill ~-9 ~-3 ~-2 ~-4 ~-1 ~2 minecraft:water")
            add("summon minecraft:nautilus ~-6 ~-2 ~")
        }
        // A lit nether portal 6 blocks east, linking to the Nether room with the Nether pet (see netherRoomCommands)
        add("fill ~6 ~-1 ~-1 ~6 ~3 ~2 minecraft:obsidian")
        add("fill ~6 ~ ~ ~6 ~2 ~1 minecraft:nether_portal[axis=z]")
        add("tag @s add ffl_test_kit")
    }.joinToString("\n", postfix = "\n"))
}

/** The active account's player in Prism (accounts.json), to own the test world's pet; null if there is none. */
fun prismPlayer(prismData: File): Pair<UUID, String>? {
    val file = prismData.resolve("accounts.json").takeIf { it.isFile } ?: return null
    val accounts = (groovy.json.JsonSlurper().parse(file) as Map<*, *>)["accounts"] as List<*>? ?: return null
    val profile = (accounts.map { it as Map<*, *> }.firstOrNull { it["active"] == true } ?: return null)["profile"] as Map<*, *>?
    val id = (profile?.get("id") as String?)?.takeIf { it.length == 32 } ?: return null
    return UUID.fromString(id.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5")) to (profile?.get("name") as String? ?: "Player")
}

/**
 * The test world's forever pets, owned by the Prism account's player. Far ones outside the spawn chunks, all in chunk
 * (312, 312), 2 blocks apart, at -60 (standing height on the default superflat world); and one in the Nether room
 * (netherRoomCommands). Tamable pets sit; horses can't, and need Tame as well as an owner.
 */
class FarPet(val type: String, val name: String, val x: Int, val sits: Boolean, val y: Int = -60, val z: Int = 5000,
             val dimension: String = "minecraft:overworld", val saddled: Boolean = false,
             /** The body armor item it wears, if any */ val armor: String? = null,
             /** In a sealed tank of water (for pets that run out of air on land) */ val inWater: Boolean = false) {
    val pet: UUID = UUID.randomUUID()
    val entity: UUID = UUID.randomUUID()
}
fun farPets() = listOfNotNull(
    FarPet("wolf", "Far Wolf", 5000, true, armor = "minecraft:wolf_armor".takeIf { minecraft != "1.20.1" }), // wolf armor is from 1.20.5
    FarPet("cat", "Far Cat", 5002, true),
    FarPet("parrot", "Far Parrot", 5004, true), FarPet("horse", "Far Horse", 5006, false, saddled = true),
    // The nautilus is from 26.1 (1.21.11). It's tamable but can't sit; in its tank behind the others, one level down.
    FarPet("nautilus", "Far Nautilus", 5003, false, y = -61, z = 5004, saddled = true, armor = "minecraft:iron_nautilus_armor", inWater = true)
        .takeIf { mcAtLeast("26.1") },
    FarPet("wolf", "Nether Wolf", 0, true, y = 64, z = 0, dimension = "minecraft:the_nether"),
)

/** A sealed glass tank of water around a pet that needs it (see FarPet.inWater) */
fun waterTankCommands(p: FarPet) = listOf(
    "fill ${p.x - 2} ${p.y - 2} ${p.z - 2} ${p.x + 2} ${p.y + 3} ${p.z + 2} minecraft:glass hollow",
    "fill ${p.x - 1} ${p.y - 1} ${p.z - 1} ${p.x + 1} ${p.y + 2} ${p.z + 1} minecraft:water",
).map { "execute in ${p.dimension} run $it" }

/**
 * A glass room in the Nether around 0, 64, 0 (keeps lava out; peaceful removes the mobs) with a lit portal at x=5.
 * The kit's overworld portal is near spawn, so it links to this one: walking through lands next to the Nether pet.
 */
val netherRoomCommands = listOf(
    "forceload add -3 -3 7 3",
    "fill -3 63 -3 7 69 3 minecraft:glass hollow",
    "fill 5 64 -1 5 68 2 minecraft:obsidian",
    "fill 5 65 0 5 67 1 minecraft:nether_portal[axis=z]",
).map { "execute in minecraft:the_nether run $it" }

/** The pet's own data, as NBT for its record's entity snapshot and as SNBT for /summon */
fun farPetTags(p: FarPet, owner: UUID): List<Pair<String, Nbt>> = listOf(
    "Owner" to nbtUuid(owner), "FriendsForLifeEntityUUID" to nbtUuid(p.pet),
    // a text component from 1.21.5, a JSON string before
    "CustomName" to nbtString(if (mcAtLeast("1.21.5")) p.name else "\"${p.name}\""),
) + (if (p.sits) listOf("Sitting" to nbtByte(1)) else listOf("Tame" to nbtByte(1))) +
    when (minecraft) {
        "1.20.1" -> listOfNotNull(
            ("SaddleItem" to nbtCompound("id" to nbtString("minecraft:saddle"), "Count" to nbtByte(1))).takeIf { p.saddled })
        "1.21.1" -> listOfNotNull(
            ("SaddleItem" to nbtCompound("id" to nbtString("minecraft:saddle"), "count" to nbtInt(1))).takeIf { p.saddled },
            p.armor?.let { "body_armor_item" to nbtCompound("id" to nbtString(it), "count" to nbtInt(1)) })
        // Equipment slots from 1.21.5, all in one compound (a pet can wear a saddle and armor, e.g. the nautilus)
        else -> listOfNotNull(
            ("saddle" to nbtCompound("id" to nbtString("minecraft:saddle"), "count" to nbtInt(1))).takeIf { p.saddled },
            p.armor?.let { "body" to nbtCompound("id" to nbtString(it), "count" to nbtInt(1)) },
        ).takeIf { it.isNotEmpty() }?.let { listOf("equipment" to nbtCompound(*it.toTypedArray())) }.orEmpty()
    }

/** Where a saddled pet's saddle is, for /data get (see farPetTags) */
val saddlePath = when (minecraft) { "1.20.1", "1.21.1" -> "SaddleItem.id"; else -> "equipment.saddle.id" }
/** Where an armored pet's body armor is, for /data get */
val bodyArmorPath = if (minecraft == "1.21.1") "body_armor_item.id" else "equipment.body.id"

fun snbtUuid(u: UUID) = listOf(u.mostSignificantBits ushr 32, u.mostSignificantBits, u.leastSignificantBits ushr 32, u.leastSignificantBits)
    .joinToString(",", "[I;", "]") { it.toInt().toString() }

fun farPetSummon(p: FarPet, owner: UUID): String {
    val name = if (mcAtLeast("1.21.5")) "\"${p.name}\"" else "'\"${p.name}\"'"
    val flag = if (p.sits) "Sitting:1b" else "Tame:1b"
    val saddleItem = "{id:\"minecraft:saddle\",${if (minecraft == "1.20.1") "Count:1b" else "count:1"}}"
    val armorItem = "{id:\"${p.armor}\",count:1}"
    val equipment = when (minecraft) {
        "1.20.1", "1.21.1" -> listOfNotNull(
            "SaddleItem:$saddleItem".takeIf { p.saddled }, p.armor?.let { "body_armor_item:$armorItem" })
        // all in one compound: a second equipment key would replace the first (the nautilus wears both)
        else -> listOfNotNull("saddle:$saddleItem".takeIf { p.saddled }, p.armor?.let { "body:$armorItem" })
            .takeIf { it.isNotEmpty() }?.let { listOf(it.joinToString(",", "equipment:{", "}")) }.orEmpty()
    }.joinToString("") { ",$it" }
    return "execute in ${p.dimension} run summon minecraft:${p.type} ${p.x} ${p.y} ${p.z} {UUID:${snbtUuid(p.entity)},Owner:${snbtUuid(owner)}," +
        "FriendsForLifeEntityUUID:${snbtUuid(p.pet)},$flag,CustomName:$name$equipment}"
}

/** The pet's record. Its entity snapshot is the pet as summoned, so summoning works before its chunk ever loads in game. */
fun farPetRecord(p: FarPet, owner: Pair<UUID, String>): Nbt {
    val entity = nbtCompound(
        *(listOf("id" to nbtString("minecraft:${p.type}"), "EntityType" to nbtString("minecraft:${p.type}"),
            "UUID" to nbtUuid(p.entity)) + farPetTags(p, owner.first)).toTypedArray()
    )
    val collar = if (minecraft == "1.20.1") nbtCompound("id" to nbtString("friendsforlife:collar"), "Count" to nbtByte(1))
        else nbtCompound("id" to nbtString("friendsforlife:collar"), "count" to nbtInt(1))
    return nbtCompound(
        "FriendsForLifeEntityUUID" to nbtUuid(p.pet), "EntityUUID" to nbtUuid(p.entity), "Generation" to nbtInt(0),
        "OwnerUuid" to nbtUuid(owner.first), "OwnerName" to nbtString(owner.second), "collarItem" to collar,
        "x" to nbtInt(p.x), "y" to nbtInt(p.y), "z" to nbtInt(p.z), "tameDate" to nbtLong(System.currentTimeMillis()),
        "EntityData" to entity, "FollowMode" to nbtString("COMPANION"),
    )
}

/**
 * Generates the test world with a smoke-test server and returns its folder (inside the server's folder). extraPets are
 * more forever pets (with records, like the far ones); setup runs before the pets are summoned, cleanup after.
 */
fun generateTestWorld(server: SmokeServer, java: String, jar: File, log: File, owner: Pair<UUID, String>?,
                      extraPets: List<FarPet> = emptyList(), setup: List<String> = emptyList(), cleanup: List<String> = emptyList()): File {
    server.dir.mkdirs()
    server.install(java)
    val world = server.dir.resolve("prism-world")
    listOf("prism-world", "logs", "crash-reports", "mods").forEach { server.dir.resolve(it).deleteRecursively() }
    writeTestKitDatapack(world.resolve("datapacks/ffl_test"))
    val pets = if (owner == null) emptyList() else farPets() + extraPets
    if (owner != null) {
        val file = world.resolve("data/friends_for_life_tracked_pets.dat").apply { parentFile.mkdirs() }
        val root = nbtCompound("data" to nbtCompound(
            "pets" to nbtList(*pets.map { farPetRecord(it, owner) }.toTypedArray()), "recreatedPets" to nbtList(),
        ))
        DataOutputStream(GZIPOutputStream(file.outputStream())).use { out -> out.writeByte(10); out.writeUTF(""); root.write(out) }
    }
    val commands = setup + (if (owner == null) emptyList() else buildList {
        add("forceload add 5000 5000")
        addAll(netherRoomCommands)
        pets.forEach { p ->
            if (p.inWater) addAll(waterTankCommands(p))
            add(farPetSummon(p, owner.first))
            add("execute unless entity ${p.entity} run say FFL-WORLD ${p.name} wasn't summoned")
            if (p.saddled) add("data get entity ${p.entity} $saddlePath") // checked below
            if (p.armor != null) add("data get entity ${p.entity} $bodyArmorPath")
        }
        add("forceload remove 5000 5000")
        add("execute in minecraft:the_nether run forceload remove -3 -3 7 3")
    }) + cleanup
    val modsDir = server.dir.resolve("mods").apply { mkdirs() }
    (server.mods() + jar).forEach { it.copyTo(modsDir.resolve(it.name)) }
    server.dir.resolve("eula.txt").writeText("eula=true\n")
    server.dir.resolve("server.properties").writeText(
        listOf(
            "online-mode=false", "server-port=${ServerSocket(0).use { it.localPort }}", "level-name=prism-world", "level-type=minecraft\\:flat", "difficulty=peaceful",
            "spawn-protection=0", "view-distance=4", "simulation-distance=4",
        ).joinToString("\n", postfix = "\n")
    )
    val lines = Collections.synchronizedList(mutableListOf<String>())
    val process = ProcessBuilder(server.command(java)).directory(server.dir).redirectErrorStream(true).start()
    val reader = kotlin.concurrent.thread(isDaemon = true) {
        process.inputStream.bufferedReader().forEachLine { line ->
            lines += line
            if ("Done (" in line) process.outputStream.bufferedWriter().apply {
                (commands + "save-all flush" + "stop").forEach { write(it); newLine(); flush(); Thread.sleep(500) }
            }
        }
    }
    if (!process.waitFor(10, TimeUnit.MINUTES)) process.destroyForcibly().waitFor()
    reader.join(5000)
    log.parentFile.mkdirs()
    log.writeText(synchronized(lines) { lines.joinToString("\n", postfix = "\n") })
    val problems = synchronized(lines) {
        lines.filter { line ->
            "say " !in line && (Regex("Failed to load function|Couldn't load data ?pack|FFL-WORLD .|Untracking pet").containsMatchIn(line) ||
                smokeProblemPatterns.any { it.containsMatchIn(line) })
        }
    }.toMutableList()
    // /data get prints the pet's name in its reply ("Far Horse has the following entity data: ...")
    fun dataLine(p: FarPet, value: String) = synchronized(lines) {
        lines.any { "${p.name} has the following entity data" in it && value in it }
    }
    pets.filter { it.saddled && !dataLine(it, "minecraft:saddle") }.forEach { problems += "${it.name} has no saddle" }
    pets.filter { it.armor != null && !dataLine(it, it.armor) }.forEach { problems += "${it.name} has no ${it.armor}" }
    // The mod rewrites the pet records when the world saves; the far pets must still be in them. From 26.1 that's in
    // data/friendsforlife/: the records are written where earlier versions keep them, and the mod moves them there.
    val petsFile = world.resolve(if (mcAtLeast("26.1")) "data/friendsforlife/friends_for_life_tracked_pets.dat"
        else "data/friends_for_life_tracked_pets.dat")
    if (pets.isNotEmpty()) {
        @Suppress("UNCHECKED_CAST")
        val saved = if (!petsFile.isFile) emptySet() else {
            val root = DataInputStream(GZIPInputStream(petsFile.inputStream()).buffered()).use { it.readByte(); it.readUTF(); nbtRead(10, it) } as Map<String, NbtTag>
            ((root["data"]?.value as Map<String, NbtTag>?)?.get("pets")?.value as Pair<Int, List<NbtTag>>?)?.second.orEmpty()
                .mapNotNull { ((it.value as Map<String, NbtTag>)["FriendsForLifeEntityUUID"]?.value as IntArray?)?.toList() }.toSet()
        }
        pets.filter { p -> snbtUuid(p.pet).removePrefix("[I;").removeSuffix("]").split(",").map { it.toInt() } !in saved }
            .forEach { problems += "${it.name} isn't in the saved pet records" }
    }
    if (synchronized(lines) { lines.none { "Done (" in it } } || problems.isNotEmpty() || !world.resolve("level.dat").isFile) {
        throw GradleException("Couldn't generate the test world on ${server.label} (log: $log)\n" + problems.joinToString("\n"))
    }
    patchLevelDat(world.resolve("level.dat"))
    world.resolve("session.lock").delete()
    return world
}

// Sets up every Prism instance of this target (preparePrismInstances runs it for all targets)
val prismPrepareAll = tasks.register("prismPrepare") {
    group = "friendsforlife"
    description = "Builds this jar and sets up its Prism instances"
}

// A java executable of the given major version: the prism.java_<major> property, else the first JDK found
fun findJava(major: Int, prismData: File): File? {
    (findProperty("prism.java_$major") as String?)?.let { return file(it) }
    val home = System.getProperty("user.home")
    return listOf(file("/usr/lib/jvm"), file("/usr/java"), file("$home/.jdks"), prismData.resolve("java"))
        .flatMap { it.listFiles()?.sortedBy { f -> f.name }.orEmpty() }
        .filter { it.resolve("bin/java").canExecute() }
        .firstOrNull { jdk ->
            val version = jdk.resolve("release").takeIf { it.isFile }?.readLines()
                ?.firstOrNull { it.startsWith("JAVA_VERSION=") }?.substringAfter("=")?.trim('"')
            version != null && (version.substringBefore('.') == major.toString())
        }?.resolve("bin/java")
}

/**
 * Sets [settings] in a Prism instance.cfg, in its [General] section, removing other copies of those keys. Prism adds
 * other sections (e.g. [UI]) when it saves the file, and ignores instance settings outside [General], so appending to
 * the end of the file doesn't work once Prism has saved it. Values with commas must be quoted (Qt reads a list).
 * Prism must be closed: a running Prism writes its own copy back.
 */
fun writePrismSettings(cfg: File, settings: Map<String, String>) {
    val kept = cfg.readLines().filterNot { line -> settings.keys.any { line.startsWith("$it=") } }.toMutableList()
    var general = kept.indexOf("[General]")
    if (general < 0) {
        kept.add(0, "[General]")
        general = 0
    }
    // At the end of [General]: before the next section, or the blank line that comes before it
    var end = (general + 1 until kept.size).firstOrNull { kept[it].startsWith("[") } ?: kept.size
    while (end > general + 1 && kept[end - 1].isBlank()) end--
    kept.addAll(end, settings.map { (key, value) -> "$key=$value" })
    cfg.writeText(kept.joinToString("\n") + "\n")
}

/**
 * Prism's "Wrapper command" for the test instances: runs the game on a virtual X display (e.g. an Xvfb on :99) while
 * .gradle/ffl-test/headless names one, so automated UI tests and screenshots don't take over the desktop or its input.
 * Delete that file to play on the desktop again. Written on each setup; returns its path.
 */
fun prismDisplayWrapper(): String {
    val script = rootProject.file(".gradle/ffl-test/display-wrapper.sh")
    script.parentFile.mkdirs()
    script.writeText("""
        #!/usr/bin/env bash
        # Written by Friends For Life's Gradle build (see prismDisplayWrapper in build.gradle.kts).
        # While the file "headless" next to this script exists, the game runs on the X display named in it (e.g. :99),
        # without sound.
        dir="${'$'}(dirname "${'$'}(readlink -f "${'$'}0")")"
        if [[ -f "${'$'}dir/headless" ]]; then
          export DISPLAY="${'$'}(tr -d '[:space:]' < "${'$'}dir/headless")"
          unset WAYLAND_DISPLAY
          export ALSOFT_DRIVERS=null # no sound: OpenAL Soft (Minecraft's audio) opens no output device
        fi
        exec "${'$'}@"
    """.trimIndent() + "\n")
    script.setExecutable(true)
    return script.path
}

/**
 * Prism's log window stays closed for the test instances, also when a game is stopped from outside (an automated
 * test), which Prism counts as a crash. The log is still in the instance's logs folder and Prism's Minecraft Log tab.
 */
val prismConsoleSettings = mapOf("OverrideConsole" to "true", "ShowConsole" to "false",
    "ShowConsoleOnError" to "false", "AutoCloseConsole" to "true")

/** The test instances' games open in a maximized window */
val prismWindowSettings = mapOf("OverrideWindow" to "true", "LaunchMaximized" to "true")

fun registerPrismInstance(
    taskPrefix: String,
    label: String,
    instanceName: String,
    loaderComponent: String,
    mods: Configuration,
    defaultDebugPort: Int,
    serverLabel: String,
) {
    val home = System.getProperty("user.home")
    val prismData = file((findProperty("prism.data") as String?) ?: "$home/.local/share/PrismLauncher")
    // Prism's instance folder is configurable (Settings > Launcher > Folders); relative paths are inside its data folder
    val prismInstances = prismData.resolve("prismlauncher.cfg").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.startsWith("InstanceDir=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { prismData.resolve(it) } ?: prismData.resolve("instances")
    val instanceDir = prismInstances.resolve(instanceName)
    val debugPort = (findProperty("prism.debug_port_$taskPrefix") as String?) ?: defaultDebugPort.toString()
    val debugArgs = "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=$debugPort"
    val javaMajor = modstitch.javaVersion.get()
    val modJar = modstitch.finalJarTask.flatMap { it.archiveFile }

    val prepare = tasks.register("${taskPrefix}Prepare") {
        group = "friendsforlife"
        description = "Installs this jar and its dependencies into the $label Prism instance"
        dependsOn(modstitch.finalJarTask)
        inputs.files(mods)
        gradle.sharedServices.registrations.findByName("friendsforlifeSmokeTest")?.let { usesService(it.service) }
        doLast {
            // Replacing the mods of a running game can crash it
            if (ProcessHandle.allProcesses().anyMatch { p ->
                    p.info().command().orElse("").substringAfterLast('/').startsWith("java") &&
                        p.info().commandLine().orElse("").contains(instanceDir.path + "/")
                }) {
                logger.warn("Skipped '$instanceName': its game is running. Close it and run this again to update it.")
                return@doLast
            }
            val jar = modJar.get().asFile
            if (ZipFile(jar).use { it.getEntry("net/arcana/friendsforlife/Init.class") == null }) throw GradleException(
                "${jar.name} contains no mod classes. Use ./gradlew \"Run $instanceName\" or preparePrismInstances (in IDEA: friendsforlife group of the root project), or make ${project.name} the active Stonecutter version first."
            )
            val modsDir = instanceDir.resolve(".minecraft/mods").apply { mkdirs() }

            // Prism settings: created once (Prism edits the file afterwards), debug args kept in place
            val cfg = instanceDir.resolve("instance.cfg")
            if (!cfg.exists()) {
                cfg.writeText(
                    """
                    [General]
                    ConfigVersion=1.2
                    InstanceType=OneSix
                    name=$instanceName
                    iconKey=default
                    notes=Managed by Friends For Life's Gradle build. Its mods are replaced on each run.
                    """.trimIndent() + "\n"
                )
            }
            val java = findJava(javaMajor, prismData)
            if (java == null) logger.warn("No Java $javaMajor found for '$instanceName'; Prism will use its default. Set prism.java_$javaMajor.")
            // Quoted: Prism's settings (Qt INI) read an unquoted comma as a list separator, and then drop the whole line
            writePrismSettings(cfg, mapOf("OverrideJavaArgs" to "true", "JvmArgs" to "\"$debugArgs\"",
                "OverrideJavaLocation" to (java != null).toString(), "JavaPath" to (java?.path ?: ""),
                "OverrideCommands" to "true", "WrapperCommand" to prismDisplayWrapper()) + prismConsoleSettings + prismWindowSettings)
            instanceDir.resolve("mmc-pack.json").writeText(
                """
                {
                    "components": [
                        { "uid": "net.minecraft", "version": "$minecraft", "important": true },
                        $loaderComponent
                    ],
                    "formatVersion": 1
                }
                """.trimIndent() + "\n"
            )

            // Replace the jars installed last time; mods added to the folder by hand are left alone
            val installed = modsDir.resolve(".friendsforlife-installed")
            if (installed.exists()) installed.readLines().forEach { modsDir.resolve(it).delete() }
            val jars = mods.files + jar
            jars.forEach { it.copyTo(modsDir.resolve(it.name), overwrite = true) }
            installed.writeText(jars.joinToString("\n") { it.name } + "\n")

            // Game options, set once (a marker file records it) so changes made in-game afterwards are kept.
            // Keys are the same on every supported version; Minecraft fills in the rest.
            val options = instanceDir.resolve(".minecraft/options.txt")
            val optionsSet = instanceDir.resolve(".minecraft/.friendsforlife-options-set")
            if (!optionsSet.exists()) {
                val defaults = mapOf("soundCategory_master" to "0.3", "soundCategory_music" to "0.0")
                val kept = if (options.isFile) options.readLines().filterNot { it.substringBefore(':') in defaults } else emptyList()
                options.writeText((kept + defaults.map { (key, value) -> "$key:$value" }).joinToString("\n") + "\n")
                optionsSet.writeText("Delete this file to have the Friends For Life build set the volume options again.\n")
            }

            val save = instanceDir.resolve(".minecraft/saves/$testWorldName")
            if (!save.exists()) {
                val server = smokeServers.first { it.label == serverLabel }
                logger.lifecycle("Generating the '$testWorldName' world for '$instanceName' on a ${server.label} server...")
                val log = layout.buildDirectory.file("prism/$taskPrefix-world.log").get().asFile
                val player = prismPlayer(prismData)
                if (player == null) logger.warn("No active Prism account found, so the test world has no far pet")
                val world = generateTestWorld(server, smokeJava.get().executablePath.asFile.path, jar, log, player)
                world.copyRecursively(save)
                world.deleteRecursively() // the server's copy holds the player's UUID and name; keep only the instance's
            } else {
                writeTestKitDatapack(save.resolve("datapacks/ffl_test")) // the world loads it when opened
            }
            logger.lifecycle("'$instanceName' (Java ${java?.path ?: "Prism's default"}, debugger port $debugPort):\n  " +
                jars.joinToString("\n  ") { it.name })
        }
    }

    prismPrepareAll.configure { dependsOn(prepare) }
    registerPrismLaunch(taskPrefix, label, instanceName, prepare, debugPort)
}

fun registerPrismLaunch(taskPrefix: String, label: String, instanceName: String, prepare: TaskProvider<Task>, debugPort: String) {
    val home = System.getProperty("user.home")
    tasks.register("${taskPrefix}Launch") {
        group = "friendsforlife"
        description = "Launches Friends For Life on $label (Prism Launcher)"
        dependsOn(prepare)
        doLast {
            val prism = (findProperty("prism.command") as String?)?.split(" ")
                ?: System.getenv("PATH").orEmpty().split(File.pathSeparator)
                    .map { File(it, "prismlauncher") }.firstOrNull { it.canExecute() }?.let { listOf(it.path) }
                ?: File("$home/Applications").listFiles()
                    ?.firstOrNull { it.name.startsWith("PrismLauncher") && it.name.endsWith(".AppImage") }?.let { listOf(it.path) }
                ?: throw GradleException("Prism Launcher not found. Set prism.command in ~/.gradle/gradle.properties.")
            val log = layout.buildDirectory.file("prism/$taskPrefix.log").get().asFile.apply { parentFile.mkdirs() }
            ProcessBuilder(prism + listOf("--launch", instanceName))
                .redirectErrorStream(true).redirectOutput(log).start()
            // A launch sent while Prism is still starting from the previous one is dropped (runNeoForgePrism launches two)
            Thread.sleep(10_000)
            logger.lifecycle("Launching '$instanceName' through Prism (output: ${log.path}).")
            logger.lifecycle("Attach a debugger to localhost:$debugPort, e.g. IDEA's 'Attach to $label'.")
        }
    }
}

// Forge 1.20.1 through Sinytra Connector, which runs this Fabric jar on Forge (1.20.1-fabric only)
prop("connector.forge") { forgeVersion ->
    val connectorMods = configurations.getByName("connectorMods")
    registerPrismInstance("forgeConnector", "Forge $minecraft through Sinytra Connector",
        "FFL Forge $minecraft Connector", """{ "uid": "net.minecraftforge", "version": "$forgeVersion" }""", connectorMods, 5005,
        "Forge $minecraft (Connector)")
}

// NeoForge, with owo-lib downloaded from Modrinth by the same version number the Modrinth listing requires
if (loader == "neoforge") {
    val neoforgeMods = configurations.create("neoforgePrismMods") {
        isTransitive = false
        isCanBeConsumed = false
    }
    dependencies.add(neoforgeMods.name, "maven.modrinth:owo-lib:${property("deps.owo_version")}")
    registerPrismInstance("neoForgePrism", "NeoForge $minecraft", "FFL NeoForge $minecraft",
        """{ "uid": "net.neoforged", "version": "${property("deps.neoforge")}" }""", neoforgeMods,
        if (minecraft == "1.21.1") 5006 else 5007, "NeoForge $minecraft")
}

// Homestead, a Fabric 1.20.1 modpack that ships this mod (1.3.1 in Homestead 2.0.2), for reproducing players' bugs
// among its ~370 mods and checking the fixes on a world from the old version (1.20.1-fabric only):
//   ./gradlew "Run FFL Homestead" -Phomestead.ffl=pack   the pack as players have it, with its own Friends For Life
//   ./gradlew "Run FFL Homestead"                        the same instance and worlds, with the jar built here
// prism.homestead is the pack on CurseForge, as <project id>:<version>. Its files are looked up with a CurseForge API key
// (curseforge.api_key, see PUBLISHING.md), needed only the first time: the pack and its file list are kept in
// .gradle/modpacks. Mods whose authors don't allow downloads by other programs are listed with their links; they're
// picked up from ~/Downloads. A different pack version (or source) starts with an empty mods folder, and the old one is
// kept beside it as mods-before-<time>. The pack is installed into the
// "FFL Homestead" instance (mods, configs, resource packs: about 1 GB; client-side files only). Later runs only switch
// the Friends For Life jar and download what's missing; configs and worlds are kept. Debugger port 5012.
/**
 * Every modded mob in Homestead that can be a pet, already the player's but not collared, south of spawn (0 -60 0):
 * sitting ones in a fenced area from z=10, a paddock with the horses from z=24, a pool with the nautiluses and a
 * harnessed, claimed happy ghast to the east, and chests with a collar for each at z=8.
 * Summoned once per world, when the player joins or comes near. From a scan of the pack's (2.0.2) mods for classes that
 * extend TamableAnimal or AbstractHorse, plus AddonPetKind's.
 */
fun homesteadPetCommands(owner: UUID): List<String> {
    val sitting = listOf("capybara", "chameleon", "mossbloom").map { "clutter:$it" } +
        listOf("fernling", "mushling", "mystical_elk").map { "cozystudioscore:$it" } +
        listOf("deeperdarker:sculk_snapper", "duckling:duck", "friendsandfoes:glare", "hexalia:cacofey", "ribbits:ribbit") +
        listOf("dog", "minisheep", "owl", "red_wolf").map { "wildernature:$it" } + listOf("spawn:ant", "spawn:hamster") +
        listOf("baby_creeper", "baby_enderman", "baby_iron_golem", "baby_skeleton").map { "squish:$it" }
    val horses = listOf("american_paint", "andalusian", "appaloosa", "arabian", "belgian", "clydesdale", "friesian", "haflinger",
        "icelandic", "morgan", "mustang", "percheron", "quarter", "shire", "thoroughbred").map { "icys-better-horses:${it}_horse" } + "vinery:mule"
    val swimming = listOf("minecraft:nautilus", "minecraft:zombie_nautilus")
    val owned = "Tags:[\"ffl_pet\"],PersistenceRequired:1b,Owner:${snbtUuid(owner)}"
    val collars = sitting.size + horses.size + swimming.size + 1
    return buildList {
        add("fill -1 -60 8 0 -60 8 minecraft:chest[facing=north]")
        repeat(collars) { add("item replace block ${-(it / 27)} -60 8 container.${it % 27} with friendsforlife:collar") }
        // Fenced, as some of them don't sit
        add("fill -18 -60 10 18 -60 20 minecraft:oak_fence outline")
        add("setblock 0 -60 10 minecraft:oak_fence_gate")
        sitting.forEachIndexed { i, type ->
            val extra = if (type == "ribbits:ribbit") "TameableRibbitsOwner:${snbtUuid(owner)},TameableRibbitsSitting:1b" else "Sitting:1b"
            add("summon $type ${-15 + i % 11 * 3} -60 ${12 + i / 11 * 4} {$owned,$extra}")
        }
        add("fill -15 -60 24 15 -60 40 minecraft:oak_fence outline")
        add("fill -14 -60 25 14 -60 39 minecraft:air")
        add("setblock 0 -60 24 minecraft:oak_fence_gate")
        horses.forEachIndexed { i, type -> add("summon $type ${-12 + i % 6 * 5} -60 ${27 + i / 6 * 4} {$owned,Tame:1b}") }
        add("fill 20 -63 10 30 -61 20 minecraft:water")
        swimming.forEachIndexed { i, type -> add("summon $type ${23 + i * 4} -62 15 {$owned}") }
        add("summon minecraft:happy_ghast 26 -52 30 {Tags:[\"ffl_pet\"],PersistenceRequired:1b,FriendsForLifeClaimant:${snbtUuid(owner)}," +
            "ArmorItems:[{},{},{id:\"minecraft:white_harness\",Count:1b},{}]}")
    }
}

prop("prism.homestead") homestead@{ packId ->
    // The pack is Fabric 1.20.1: elsewhere (e.g. the property set in ~/.gradle) it would break preparePrismInstances
    if (loader != "fabric" || minecraft != "1.20.1") return@homestead
    val instanceName = "FFL Homestead"
    val home = System.getProperty("user.home")
    val prismData = file((findProperty("prism.data") as String?) ?: "$home/.local/share/PrismLauncher")
    val instanceDir = (prismData.resolve("prismlauncher.cfg").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.startsWith("InstanceDir=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { prismData.resolve(it) } ?: prismData.resolve("instances")).resolve(instanceName)
    val debugPort = (findProperty("prism.debug_port_homesteadPrism") as String?) ?: "5012"
    val javaMajor = modstitch.javaVersion.get()
    val modJar = modstitch.finalJarTask.flatMap { it.archiveFile }
    val usePackJar = when (val choice = (findProperty("homestead.ffl") as String?) ?: "built") {
        "pack" -> true
        "built" -> false
        else -> throw GradleException("homestead.ffl is '$choice'; use 'pack' or 'built'")
    }
    val downloadHosts = setOf("edge.forgecdn.net", "mediafilez.forgecdn.net", "mediafiles.forgecdn.net") // CurseForge's
    val packProject = packId.substringBefore(':')
    val packVersion = packId.substringAfter(':', "")
    if (packProject.toIntOrNull() == null || packVersion.isEmpty()) throw GradleException("prism.homestead is '$packId'; expected <CurseForge project id>:<version>")

    val prepare = tasks.register("homesteadPrismPrepare") {
        group = "friendsforlife"
        description = "Installs the Homestead modpack, with this jar in place of its Friends For Life, into a Prism instance"
        dependsOn(modstitch.finalJarTask)
        doLast {
            if (ProcessHandle.allProcesses().anyMatch { p ->
                    p.info().command().orElse("").substringAfterLast('/').startsWith("java") &&
                        p.info().commandLine().orElse("").contains(instanceDir.path + "/")
                }) {
                logger.warn("Skipped '$instanceName': its game is running. Close it and run this again to update it.")
                return@doLast
            }
            val jar = modJar.get().asFile
            if (ZipFile(jar).use { it.getEntry("net/arcana/friendsforlife/Init.class") == null }) throw GradleException(
                "${jar.name} contains no mod classes. Use ./gradlew \"Run $instanceName\", or make ${project.name} the active Stonecutter version first."
            )
            fun download(url: String, target: File, sha1: String?) {
                val uri = URI(url.replace(" ", "%20").replace("[", "%5B").replace("]", "%5D")) // CurseForge doesn't encode these
                if (uri.scheme != "https" || uri.host !in downloadHosts) throw GradleException("Not downloading $url: unexpected host")
                val part = File(target.parentFile.apply { mkdirs() }, target.name + ".part")
                val digest = MessageDigest.getInstance("SHA-1")
                uri.toURL().openStream().use { input ->
                    DigestOutputStream(part.outputStream(), digest).use { input.copyTo(it) }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (sha1 != null && actual != sha1) {
                    part.delete()
                    throw GradleException("$url has SHA-1 $actual, expected $sha1")
                }
                target.delete()
                if (!part.renameTo(target)) throw GradleException("Couldn't write ${target.path}")
            }
            /** Calls the CurseForge API (https://docs.curseforge.com) and returns the whole response */
            fun curseforge(path: String, body: Any? = null): Map<*, *> {
                if (curseforgeApiKey.isEmpty()) throw GradleException("Downloading Homestead from CurseForge needs an API key: create one at " +
                    "https://console.curseforge.com and set curseforge.api_key in secrets.properties (it isn't the upload token).")
                val connection = URI("https://api.curseforge.com/v1/$path").toURL().openConnection() as HttpURLConnection
                connection.instanceFollowRedirects = false // don't send the key anywhere else
                connection.connectTimeout = 30_000
                connection.readTimeout = 60_000
                connection.setRequestProperty("x-api-key", curseforgeApiKey)
                connection.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(groovy.json.JsonOutput.toJson(body).toByteArray()) }
                }
                val status = connection.responseCode
                if (status == 401 || status == 403) throw GradleException("CurseForge refused the API key for ${path.substringBefore('?')} (HTTP $status). Check curseforge.api_key in secrets.properties.")
                if (status != 200) throw GradleException("CurseForge answered HTTP $status for $path")
                return connection.inputStream.use { groovy.json.JsonSlurper().parse(it) as Map<*, *> }
            }
            fun dataList(response: Map<*, *>) = (response["data"] as List<*>).map { it as Map<*, *> }
            fun id(value: Any?) = (value as Number).toInt()
            fun sha1Of(file: Map<*, *>) = (file["hashes"] as List<*>?).orEmpty().map { it as Map<*, *> }
                .firstOrNull { id(it["algo"]) == 1 }?.get("value") as String?

            val packDir = rootProject.file(".gradle/modpacks")
            val packFile = packDir.resolve("homestead-$packVersion.zip")
            if (!packFile.isFile) {
                // By id, not slug: API keys can be refused for mods/search and still work for the rest
                val project = curseforge("mods/$packProject")["data"] as Map<*, *>
                val releases = mutableListOf<Map<*, *>>()
                while (true) {
                    val page = dataList(curseforge("mods/$packProject/files?gameVersion=$minecraft&pageSize=50&index=${releases.size}"))
                    releases += page
                    if (page.size < 50) break
                }
                val version = Regex("(?<![\\d.])" + Regex.escape(packVersion) + "(?!\\.?\\d)")
                val release = releases.filter { it["isServerPack"] != true }
                    .firstOrNull { version.containsMatchIn(it["displayName"].toString()) || version.containsMatchIn(it["fileName"].toString()) }
                    ?: throw GradleException("CurseForge has no ${project["name"]} $packVersion for $minecraft. It has: " +
                        releases.filter { it["isServerPack"] != true }.joinToString { it["displayName"].toString() })
                val url = release["downloadUrl"] as String?
                    ?: throw GradleException("CurseForge doesn't allow downloading ${release["fileName"]} from here; download it from " +
                        "${(project["links"] as Map<*, *>)["websiteUrl"]}/files/${id(release["id"])} and save it as ${packFile.path}")
                logger.lifecycle("Downloading ${release["fileName"]} from CurseForge...")
                download(url, packFile, sha1Of(release))
            }
            val game = instanceDir.resolve(".minecraft").apply { mkdirs() }
            fun inGame(path: String): File = game.resolve(path).also {
                if (!it.canonicalFile.startsWith(game.canonicalFile)) throw GradleException("${packFile.name} has a file outside the game folder: $path")
            }
            val fabricLoaderVersion: String
            val packJars: List<String> // the pack's own Friends For Life
            val packFflJar: File // ...downloaded beside the pack
            ZipFile(packFile).use { zip ->
                val manifest = groovy.json.JsonSlurper().parse(zip.getInputStream(zip.getEntry("manifest.json"))) as Map<*, *>
                val versions = manifest["minecraft"] as Map<*, *>
                if (versions["version"] != minecraft) throw GradleException("${packFile.name} is for Minecraft ${versions["version"]}, not $minecraft")
                fabricLoaderVersion = (versions["modLoaders"] as List<*>).map { (it as Map<*, *>)["id"] as String }
                    .firstOrNull { it.startsWith("fabric-") }?.removePrefix("fabric-") ?: throw GradleException("${packFile.name} isn't a Fabric pack")

                // The manifest only has ids. What they are is looked up once and kept beside the pack
                val fileList = packDir.resolve("${packFile.nameWithoutExtension}-files.json")
                if (!fileList.isFile) {
                    val listed = (manifest["files"] as List<*>).map { it as Map<*, *> }.filter { it["required"] != false }
                    val found = listed.map { id(it["fileID"]) }.distinct().chunked(200)
                        .flatMap { dataList(curseforge("mods/files", mapOf("fileIds" to it))) }.associateBy { id(it["id"]) }
                    val projects = listed.map { id(it["projectID"]) }.distinct().chunked(200)
                        .flatMap { dataList(curseforge("mods", mapOf("modIds" to it))) }.associateBy { id(it["id"]) }
                    val unknown = listed.filter { id(it["fileID"]) !in found || id(it["projectID"]) !in projects }
                    if (unknown.isNotEmpty()) throw GradleException("CurseForge no longer has ${unknown.size} of the pack's files: " +
                        unknown.joinToString { "project ${it["projectID"]} file ${it["fileID"]}" })
                    val entries = listed.map {
                        val file = found.getValue(id(it["fileID"]))
                        val project = projects.getValue(id(it["projectID"]))
                        val folder = when (val type = id(project["classId"])) {
                            6 -> "mods"
                            12 -> "resourcepacks"
                            6552 -> "shaderpacks"
                            6945 -> "datapacks"
                            else -> throw GradleException("${project["name"]} is of an unknown CurseForge type ($type)")
                        }
                        mapOf("path" to "$folder/${file["fileName"]}", "size" to file["fileLength"], "sha1" to sha1Of(file), "url" to file["downloadUrl"],
                            "name" to project["name"], "page" to "${(project["links"] as Map<*, *>)["websiteUrl"]}/download/${id(file["id"])}")
                    }
                    fileList.writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(entries)))
                }
                val files = (groovy.json.JsonSlurper().parse(fileList) as List<*>).map { it as Map<*, *> }
                packJars = files.map { it["path"] as String }.filter { Regex("mods/friendsforlife-[^/]*\\.jar").matches(it) }

                // Configs, resource packs etc. that come inside the pack: once per pack version, so changes made in the
                // instance afterwards are kept
                val installedPack = game.resolve(".friendsforlife-pack")
                val installing = game.resolve(".friendsforlife-pack-installing") // left behind by an interrupted install
                if (!installedPack.isFile || installedPack.readText().trim() != "curseforge:$packId") {
                    logger.lifecycle("Installing ${packFile.name} into '$instanceName'...")
                    // Another pack's mods would load beside this one's
                    val oldMods = game.resolve("mods")
                    if (oldMods.isDirectory && !(installing.isFile && installing.readText().trim() == packId)) {
                        val kept = game.resolve("mods-before-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")))
                        if (!oldMods.renameTo(kept)) throw GradleException("Couldn't move ${oldMods.path} to ${kept.path}")
                        logger.lifecycle("The previous mods are kept in ${kept.path}")
                    }
                    installing.writeText(packId + "\n")
                    val prefix = (manifest["overrides"] as String? ?: "overrides") + "/"
                    zip.entries().asSequence().filter { it.name.startsWith(prefix) && !it.isDirectory }.forEach { entry ->
                        val target = inGame(entry.name.removePrefix(prefix)).apply { parentFile.mkdirs() }
                        zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                    }
                }
                val wanted = files.filter { usePackJar || it["path"] !in packJars }
                val missing = wanted.filter { inGame(it["path"] as String).let { f -> !f.isFile || f.length() != (it["size"] as Number).toLong() } }
                val (blocked, downloadable) = missing.partition { it["url"] == null }
                if (downloadable.isNotEmpty()) {
                    logger.lifecycle("Downloading ${downloadable.size} of the pack's ${wanted.size} files (${downloadable.sumOf { (it["size"] as Number).toLong() } / (1 shl 20)} MiB)...")
                    downloadable.parallelStream().forEach { download(it["url"] as String, inGame(it["path"] as String), it["sha1"] as String?) }
                }
                // Files their authors only allow downloading from CurseForge's site
                val toDownload = blocked.filter {
                    val saved = File(System.getProperty("user.home"), "Downloads/" + (it["path"] as String).substringAfterLast('/'))
                    val sha1 = if (saved.isFile) MessageDigest.getInstance("SHA-1").digest(saved.readBytes()).joinToString("") { b -> "%02x".format(b) } else null
                    val usable = sha1 != null && saved.length() == (it["size"] as Number).toLong() && (it["sha1"] == null || it["sha1"] == sha1)
                    if (usable) saved.copyTo(inGame(it["path"] as String).apply { parentFile.mkdirs() }, overwrite = true)
                    !usable
                }
                if (toDownload.isNotEmpty()) throw GradleException("${toDownload.size} of the pack's files can only be downloaded in a browser. " +
                    "Save them in ~/Downloads and run this again:\n" + toDownload.joinToString("\n") { "    ${it["name"]}: ${it["page"]}" })
                installedPack.writeText("curseforge:$packId\n")
                installing.delete()

                // The pack's own Friends For Life, kept beside the pack: the test world is generated with it, so it's a
                // world from the version players have
                val packJarFile = files.firstOrNull { it["path"] in packJars }
                    ?: throw GradleException("${packFile.name} has no Friends For Life jar")
                packFflJar = packDir.resolve((packJarFile["path"] as String).substringAfterLast('/'))
                if (!packFflJar.isFile) download(packJarFile["url"] as String? ?: throw GradleException("CurseForge doesn't allow downloading ${packJarFile["path"]}"),
                    packFflJar, packJarFile["sha1"] as String?)
            }

            // Prism settings: created once (Prism edits the file afterwards), debug args kept in place.
            // Prism's default 4 GB isn't enough for the pack.
            val cfg = instanceDir.resolve("instance.cfg")
            if (!cfg.exists()) {
                cfg.writeText(
                    """
                    [General]
                    ConfigVersion=1.2
                    InstanceType=OneSix
                    name=$instanceName
                    iconKey=default
                    notes=Managed by Friends For Life's Gradle build. The Homestead modpack; its Friends For Life jar is replaced on each run.
                    OverrideMemory=true
                    MinMemAlloc=1024
                    MaxMemAlloc=8192
                    """.trimIndent() + "\n"
                )
            }
            val java = findJava(javaMajor, prismData)
            if (java == null) logger.warn("No Java $javaMajor found for '$instanceName'; Prism will use its default. Set prism.java_$javaMajor.")
            // Quoted: Prism's settings (Qt INI) read an unquoted comma as a list separator, and then drop the whole line
            writePrismSettings(cfg, mapOf("OverrideJavaArgs" to "true",
                "JvmArgs" to "\"-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=$debugPort\"",
                "OverrideJavaLocation" to (java != null).toString(), "JavaPath" to (java?.path ?: ""),
                "OverrideCommands" to "true", "WrapperCommand" to prismDisplayWrapper()) + prismConsoleSettings + prismWindowSettings)
            instanceDir.resolve("mmc-pack.json").writeText(
                """
                {
                    "components": [
                        { "uid": "net.minecraft", "version": "$minecraft", "important": true },
                        { "uid": "net.fabricmc.intermediary", "version": "$minecraft" },
                        { "uid": "net.fabricmc.fabric-loader", "version": "$fabricLoaderVersion" }
                    ],
                    "formatVersion": 1
                }
                """.trimIndent() + "\n"
            )

            // Exactly one Friends For Life: the pack's or the one built here (the pack has the other mods it needs)
            val modsDir = game.resolve("mods").apply { mkdirs() }
            val installed = modsDir.resolve(".friendsforlife-installed")
            if (installed.exists()) installed.readLines().filter { it.isNotBlank() }.forEach { modsDir.resolve(it).delete() }
            if (usePackJar) {
                installed.delete()
            } else {
                packJars.forEach { inGame(it).delete() }
                jar.copyTo(modsDir.resolve(jar.name), overwrite = true)
                installed.writeText(jar.name + "\n")
            }
            logger.lifecycle("'$instanceName' (Java ${java?.path ?: "Prism's default"}, debugger port $debugPort) has " +
                (if (usePackJar) "the pack's own ${packJars.joinToString { it.substringAfterLast('/') }}" else jar.name))

            // Test world: the "FFL Test" world of the other instances (far pets, Nether wolf, kit), generated once with
            // the pack's own Friends For Life, plus what's needed to reproduce bugs players had with it in Homestead.
            // Near spawn (0 -60 0), in a row 6 blocks north:
            //   Cart Horse (-0): a forever pet (collared, saddled), for the cart-cargo duplication of issue #2: put an
            //                    Upgraded Saddle and a Horse Cart on it (Icy's Better Horses), a chest on the cart, sand in
            //                    the chest, summon it, empty the chest, summon again without it unloading
            //   Fresh Horse (+4): tamed and saddled but not collared, for collaring it in game
            //   Boat Wolf (-4):  tamed, not collared, sitting in a boat: collaring a pet that rides something saved it
            //                    without its type in 1.3.x, and it came back from a summon as a pig
            // A chest 2 blocks west, 1 north of the player has the Icy's items, chests, sand and spare collars.
            val save = game.resolve("saves/$testWorldName")
            if (!save.exists()) {
                val server = smokeServers.first { it.label == "Fabric $minecraft" }
                logger.lifecycle("Generating the '$testWorldName' world for '$instanceName' on a ${server.label} server with ${packFflJar.name}...")
                val log = layout.buildDirectory.file("prism/homesteadPrism-world.log").get().asFile
                val player = prismPlayer(prismData)
                if (player == null) logger.warn("No active Prism account found, so the test world has no pets. Sign in to Prism, " +
                    "delete ${save.path} and run this again.")
                val owner = player?.let { snbtUuid(it.first) }
                val cartHorse = FarPet("horse", "Cart Horse", 0, false, z = -6, saddled = true)
                val area = "-16 -16 15 15"
                val setup = listOf("setworldspawn 0 -60 0", "gamerule spawnRadius 0", "forceload add $area") + if (owner == null) emptyList() else listOf(
                    "summon minecraft:horse 4 -60 -6 {Tame:1b,Owner:$owner,SaddleItem:{id:\"minecraft:saddle\",Count:1b},CustomName:'\"Fresh Horse\"'}",
                    "summon minecraft:boat -4 -60 -6 {Type:\"oak\",Passengers:[{id:\"minecraft:wolf\",Owner:$owner,Sitting:1b,CustomName:'\"Boat Wolf\"'}]}",
                    "execute unless entity @e[type=minecraft:horse,name=\"Fresh Horse\"] run say FFL-WORLD Fresh Horse wasn't summoned",
                    "execute unless entity @e[type=minecraft:wolf,name=\"Boat Wolf\"] run say FFL-WORLD Boat Wolf wasn't summoned",
                )
                val world = generateTestWorld(server, smokeJava.get().executablePath.asFile.path, packFflJar, log, player,
                    extraPets = listOf(cartHorse), setup = setup, cleanup = listOf("forceload remove $area"))
                world.copyRecursively(save)
                world.deleteRecursively() // the server's copy holds the player's UUID and name; keep only the instance's
            }
            // The pack's modded pets are added by the kit instead (homesteadPetCommands): the server above lacks its mods.
            // Updated on every run (the world loads them when opened)
            writeTestKitDatapack(save.resolve("datapacks/ffl_test"))
            val kit = save.resolve("datapacks/ffl_homestead").apply { deleteRecursively() }
            kit.resolve("pack.mcmeta").apply { parentFile.mkdirs() }
                .writeText("""{ "pack": { "description": "Friends For Life Homestead test kit", "pack_format": 15 } }""" + "\n")
            kit.resolve("data/minecraft/tags/functions/tick.json").apply { parentFile.mkdirs() }
                .writeText("""{ "values": ["ffl_homestead:tick"] }""" + "\n")
            val functions = kit.resolve("data/ffl_homestead/functions").apply { mkdirs() }
            val petOwner = prismPlayer(prismData)?.first
            functions.resolve("tick.mcfunction").writeText("execute as @a[tag=!ffl_homestead_kit] at @s run function ffl_homestead:kit\n" +
                if (petOwner == null) "" else "execute as @a[tag=!ffl_homestead_pets,x=0,y=-60,z=0,distance=..48] run function ffl_homestead:pets\n")
            if (petOwner != null) functions.resolve("pets.mcfunction")
                .writeText((homesteadPetCommands(petOwner) + "tag @s add ffl_homestead_pets").joinToString("\n", postfix = "\n"))
            functions.resolve("kit.mcfunction").writeText((listOf("setblock ~-2 ~ ~-1 minecraft:chest") + listOf(
                "icys-better-horses:upgraded_saddle 1", "icys-better-horses:upgraded_saddle 1",
                "icys-better-horses:horse_cart_gear 1", "icys-better-horses:horse_cart_gear 1",
                "minecraft:chest 4", "minecraft:sand 64", "minecraft:sand 64", "minecraft:sand 64",
                "friendsforlife:collar 1", "friendsforlife:collar 1",
            ).mapIndexed { slot, item -> "item replace block ~-2 ~ ~-1 container.$slot with $item" } +
                "tag @s add ffl_homestead_kit").joinToString("\n", postfix = "\n"))
        }
    }
    prismPrepareAll.configure { dependsOn(prepare) }
    registerPrismLaunch("homesteadPrism", "Homestead (Fabric $minecraft)", instanceName, prepare, debugPort)
}

// Fabric, with Fabric API and owo-lib from Modrinth
if (loader == "fabric") {
    val fabricMods = configurations.create("fabricPrismMods") {
        isTransitive = false
        isCanBeConsumed = false
    }
    dependencies.add(fabricMods.name, "maven.modrinth:fabric-api:${property("deps.fabric_api_version")}")
    dependencies.add(fabricMods.name, "maven.modrinth:owo-lib:${property("deps.owo_version")}")
    prop("prism.modmenu") { dependencies.add(fabricMods.name, "maven.modrinth:modmenu:$it") }
    registerPrismInstance("fabricPrism", "Fabric $minecraft", "FFL Fabric $minecraft",
        """{ "uid": "net.fabricmc.intermediary", "version": "$minecraft" },
                        { "uid": "net.fabricmc.fabric-loader", "version": "${findProperty("prism.fabric_loader") ?: fabricLoader}" }""", fabricMods,
        when (minecraft) { "1.20.1" -> 5008; "1.21.1" -> 5009; "1.21.10" -> 5010; else -> 5011 }, "Fabric $minecraft")
}

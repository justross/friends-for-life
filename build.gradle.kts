import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.Collections
import java.util.Properties
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile

plugins {
//    id("fabric-loom") version "1.3.+"
    id("dev.isxander.modstitch.base") version "0.5.12"
}

val releaseVersion = "1.4.0"
val fabricLoader = "0.17.1" // also used by the smoke test server

fun prop(name: String, consumer: (prop: String) -> Unit) {
    (findProperty(name) as? String?)
        ?.let(consumer)
}

val minecraft = property("deps.minecraft") as String;

modstitch {
    minecraftVersion = minecraft

    // Alternatively use stonecutter.eval if you have a lot of versions to target.
    // https://stonecutter.kikugie.dev/stonecutter/guide/setup#checking-versions
    javaTarget = when (minecraft) {
        "1.20.1" -> 17
        "1.21.1" -> 21
        "1.21.10" -> 21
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

        fun <K, V> MapProperty<K, V>.populate(block: MapProperty<K, V>.() -> Unit) {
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
        enable {
            prop("deps.forge") { forgeVersion = it }
            prop("deps.neoform") { neoFormVersion = it }
            prop("deps.neoforge") { neoForgeVersion = it }
            prop("deps.mcp") { mcpVersion = it }
        }

        // Configures client and server runs for MDG, it is not done by default
        defaultRuns()

        // This block configures the `neoforge` extension that MDG exposes by default,
        // you can configure MDG like normal from here
        configureNeoforge {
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

// ModDevGradle 2.0.74 (pinned by Modstitch 0.5.12) ships NeoFormRuntime 1.0.13, which can't build
// NeoForge 1.21.10's Minecraft artifacts. Targets that need a newer one set deps.neoform_runtime.
findProperty("deps.neoform_runtime")?.let { nfrtVersion ->
    plugins.withId("net.neoforged.moddev") {
        extensions.getByType<net.neoforged.nfrtgradle.NeoFormRuntimeExtension>().version.set(nfrtVersion.toString())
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
// Fabric jars are remapped to intermediary names like the release jar; NeoForge runs Mojang names as built
val selftestJar: TaskProvider<out AbstractArchiveTask> = if (loader == "fabric") {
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
)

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

fun smokePetRecord(pet: UUID, entity: UUID, generation: Int) = nbtCompound(
    "FriendsForLifeEntityUUID" to nbtUuid(pet), "EntityUUID" to nbtUuid(entity), "Generation" to nbtInt(generation),
    "OwnerUuid" to nbtUuid(smokeUuid(99)), "OwnerName" to nbtString("SmokeTest"), "collarItem" to nbtCompound(),
    "x" to nbtInt(0), "y" to nbtInt(-60), "z" to nbtInt(0), "tameDate" to nbtLong(0), "homePos" to nbtLong(0),
    "homeDim" to nbtString(""), "EntityData" to nbtCompound("id" to nbtString("minecraft:wolf")),
    "FollowMode" to nbtString("COMPANION"),
)

fun writeSmokePets(worldDir: File) {
    val file = worldDir.resolve("data/friends_for_life_tracked_pets.dat").apply { parentFile.mkdirs() }
    val root = nbtCompound("data" to nbtCompound(
        "pets" to nbtList(smokePetRecord(smokePetP, smokeUuid(11), 2), smokePetRecord(smokePetQ, smokeUuid(98), 0)),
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
    val modsDir = server.dir.resolve("mods").apply { mkdirs() }
    (server.mods() + jar).forEach { it.copyTo(modsDir.resolve(it.name)) }
    server.dir.resolve("eula.txt").writeText("eula=true\n")
    server.dir.resolve("server.properties").writeText(
        listOf(
            "online-mode=false", "server-port=25599", "level-type=minecraft\\:flat", "generate-structures=false",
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
        lines.filter { "FFL-SELFTEST WARN" in it || "FFL-SELFTEST INFO" in it || "FFL-SELFTEST DONE" in it }
            .forEach { logger.lifecycle("    ${server.label}: ${it.substringAfter("FFL-SELFTEST ")}") }
        val placed = lines.count { "Replaced a slot" in it }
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

val smokeJava = javaToolchains.launcherFor { languageVersion.set(modstitch.javaTarget.map { JavaLanguageVersion.of(it) }) }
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
// Fabric 1.20.1 5008, Fabric 1.21.1 5009, Fabric 1.21.10 5010.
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
fun writeTestKitDatapack(dir: File) {
    dir.deleteRecursively()
    val format = when (minecraft) { "1.20.1" -> 15; "1.21.1" -> 48; else -> 88 } // 1.21.10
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
             val dimension: String = "minecraft:overworld", val saddled: Boolean = false, val armored: Boolean = false) {
    val pet: UUID = UUID.randomUUID()
    val entity: UUID = UUID.randomUUID()
}
fun farPets() = listOf(
    FarPet("wolf", "Far Wolf", 5000, true, armored = minecraft != "1.20.1"), // wolf armor is from 1.20.5 FarPet("cat", "Far Cat", 5002, true),
    FarPet("parrot", "Far Parrot", 5004, true), FarPet("horse", "Far Horse", 5006, false, saddled = true),
    FarPet("wolf", "Nether Wolf", 0, true, y = 64, z = 0, dimension = "minecraft:the_nether"),
)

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
    "CustomName" to nbtString(if (minecraft == "1.21.10") p.name else "\"${p.name}\""),
) + (if (p.sits) listOf("Sitting" to nbtByte(1)) else listOf("Tame" to nbtByte(1))) +
    (if (!p.saddled) emptyList() else when (minecraft) {
        "1.20.1" -> listOf("SaddleItem" to nbtCompound("id" to nbtString("minecraft:saddle"), "Count" to nbtByte(1)))
        "1.21.1" -> listOf("SaddleItem" to nbtCompound("id" to nbtString("minecraft:saddle"), "count" to nbtInt(1)))
        // an equipment slot from 1.21.5
        else -> listOf("equipment" to nbtCompound("saddle" to nbtCompound("id" to nbtString("minecraft:saddle"), "count" to nbtInt(1))))
    }) +
    (if (!p.armored) emptyList() else when (minecraft) {
        "1.21.1" -> listOf("body_armor_item" to nbtCompound("id" to nbtString("minecraft:wolf_armor"), "count" to nbtInt(1)))
        else -> listOf("equipment" to nbtCompound("body" to nbtCompound("id" to nbtString("minecraft:wolf_armor"), "count" to nbtInt(1))))
    })

/** Where a saddled pet's saddle is, for /data get (see farPetTags) */
val saddlePath = when (minecraft) { "1.20.1", "1.21.1" -> "SaddleItem.id"; else -> "equipment.saddle.id" }
/** Where an armored pet's wolf armor is, for /data get */
val bodyArmorPath = if (minecraft == "1.21.1") "body_armor_item.id" else "equipment.body.id"

fun snbtUuid(u: UUID) = listOf(u.mostSignificantBits ushr 32, u.mostSignificantBits, u.leastSignificantBits ushr 32, u.leastSignificantBits)
    .joinToString(",", "[I;", "]") { it.toInt().toString() }

fun farPetSummon(p: FarPet, owner: UUID): String {
    val name = if (minecraft == "1.21.10") "\"${p.name}\"" else "'\"${p.name}\"'"
    val flag = if (p.sits) "Sitting:1b" else "Tame:1b"
    val saddle = if (!p.saddled) "" else when (minecraft) {
        "1.20.1" -> ",SaddleItem:{id:\"minecraft:saddle\",Count:1b}"
        "1.21.1" -> ",SaddleItem:{id:\"minecraft:saddle\",count:1}"
        else -> ",equipment:{saddle:{id:\"minecraft:saddle\",count:1}}"
    }
    val armor = if (!p.armored) "" else when (minecraft) {
        "1.21.1" -> ",body_armor_item:{id:\"minecraft:wolf_armor\",count:1}"
        else -> ",equipment:{body:{id:\"minecraft:wolf_armor\",count:1}}"
    }
    return "execute in ${p.dimension} run summon minecraft:${p.type} ${p.x} ${p.y} ${p.z} {UUID:${snbtUuid(p.entity)},Owner:${snbtUuid(owner)}," +
        "FriendsForLifeEntityUUID:${snbtUuid(p.pet)},$flag,CustomName:$name$saddle$armor}"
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

/** Generates the test world with a smoke-test server and returns its folder (inside the server's folder). */
fun generateTestWorld(server: SmokeServer, java: String, jar: File, log: File, owner: Pair<UUID, String>?): File {
    server.dir.mkdirs()
    server.install(java)
    val world = server.dir.resolve("prism-world")
    listOf("prism-world", "logs", "crash-reports", "mods").forEach { server.dir.resolve(it).deleteRecursively() }
    writeTestKitDatapack(world.resolve("datapacks/ffl_test"))
    val pets = if (owner == null) emptyList() else farPets()
    if (owner != null) {
        val file = world.resolve("data/friends_for_life_tracked_pets.dat").apply { parentFile.mkdirs() }
        val root = nbtCompound("data" to nbtCompound(
            "pets" to nbtList(*pets.map { farPetRecord(it, owner) }.toTypedArray()), "recreatedPets" to nbtList(),
        ))
        DataOutputStream(GZIPOutputStream(file.outputStream())).use { out -> out.writeByte(10); out.writeUTF(""); root.write(out) }
    }
    val commands = if (owner == null) emptyList() else buildList {
        add("forceload add 5000 5000")
        addAll(netherRoomCommands)
        pets.forEach { p ->
            add(farPetSummon(p, owner.first))
            add("execute unless entity ${p.entity} run say FFL-WORLD ${p.name} wasn't summoned")
            if (p.saddled) add("data get entity ${p.entity} $saddlePath") // checked below
            if (p.armored) add("data get entity ${p.entity} $bodyArmorPath")
        }
        add("forceload remove 5000 5000")
        add("execute in minecraft:the_nether run forceload remove -3 -3 7 3")
    }
    val modsDir = server.dir.resolve("mods").apply { mkdirs() }
    (server.mods() + jar).forEach { it.copyTo(modsDir.resolve(it.name)) }
    server.dir.resolve("eula.txt").writeText("eula=true\n")
    server.dir.resolve("server.properties").writeText(
        listOf(
            "online-mode=false", "server-port=25599", "level-name=prism-world", "level-type=minecraft\\:flat", "difficulty=peaceful",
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
    pets.filter { it.saddled }.forEach { p ->
        if (synchronized(lines) { lines.none { "has the following entity data" in it && "minecraft:saddle" in it } }) {
            problems += "${p.name} has no saddle"
        }
    }
    pets.filter { it.armored }.forEach { p ->
        if (synchronized(lines) { lines.none { "has the following entity data" in it && "minecraft:wolf_armor" in it } }) {
            problems += "${p.name} has no wolf armor"
        }
    }
    // The mod rewrites the pet records when the world saves; the far pets must still be in them
    val petsFile = world.resolve("data/friends_for_life_tracked_pets.dat")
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
    val javaMajor = if (minecraft == "1.20.1") 17 else 21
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
            val managed = listOf("OverrideJavaArgs=", "JvmArgs=", "OverrideJavaLocation=", "JavaPath=")
            val lines = cfg.readLines().filterNot { line -> managed.any { line.startsWith(it) } }
            val javaLines = if (java != null) listOf("OverrideJavaLocation=true", "JavaPath=${java.path}") else {
                logger.warn("No Java $javaMajor found for '$instanceName'; Prism will use its default. Set prism.java_$javaMajor.")
                emptyList()
            }
            cfg.writeText((lines + "OverrideJavaArgs=true" + "JvmArgs=$debugArgs" + javaLines).joinToString("\n") + "\n")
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
        when (minecraft) { "1.20.1" -> 5008; "1.21.1" -> 5009; else -> 5010 }, "Fabric $minecraft")
}

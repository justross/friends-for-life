plugins {
    id("dev.kikugie.stonecutter")
}
stonecutter active "1.20.1-fabric"

stonecutter registerChiseled tasks.register("chiseledBuild", stonecutter.chiseled) { 
    group = "project"
    ofTask("build")
}

// Builds and publishes every version to Modrinth and CurseForge. See PUBLISHING.md.
stonecutter registerChiseled tasks.register("chiseledPublish", stonecutter.chiseled) {
    group = "publishing"
    ofTask("publishMods")
}

// Starts a real server with every built jar (and Forge 1.20.1 through Connector) and checks the mod works.
// See "Smoke tests" in build.gradle.kts.
stonecutter registerChiseled tasks.register("chiseledSmokeTest", stonecutter.chiseled) {
    group = "verification"
    ofTask("smokeTest")
}

// Lets only one smoke test server run at a time, even in parallel builds: each uses 2 GB or more. With enough memory,
// -Psmoke.parallel=3 runs that many versions at once.
abstract class OneAtATime : BuildService<BuildServiceParameters.None>
gradle.sharedServices.registerIfAbsent("friendsforlifeSmokeTest", OneAtATime::class) {
    maxParallelUsages.set((findProperty("smoke.parallel") as String?)?.toInt() ?: 1)
}

// Runs the 1.20.1 Fabric jar on Forge through Sinytra Connector, in a Prism Launcher instance. See build.gradle.kts.
stonecutter registerChiseled tasks.register("runForgeConnector", stonecutter.chiseled) {
    group = "friendsforlife"
    versions { _, version -> version.project == "1.20.1-fabric" }
    ofTask("forgeConnectorLaunch")
}

// Builds every jar and sets up a Prism Launcher instance for each loader and version, without launching them.
// See build.gradle.kts.
stonecutter registerChiseled tasks.register("preparePrismInstances", stonecutter.chiseled) {
    group = "friendsforlife"
    ofTask("prismPrepare")
}

// Runs the NeoForge 1.21.1 and 1.21.10 jars in Prism Launcher instances, with only owo-lib. See build.gradle.kts.
stonecutter registerChiseled tasks.register("runNeoForgePrism", stonecutter.chiseled) {
    group = "friendsforlife"
    versions { _, version -> version.project.endsWith("-neoforge") }
    ofTask("neoForgePrismLaunch")
}

// One task per Prism instance, e.g. "Run FFL Fabric 1.21.10": builds that jar, sets up the instance and launches it.
// Use these (not a version's own *PrismLaunch task, which only works for the active version). See build.gradle.kts.
stonecutter.versions.map { it.project }.forEach { target ->
    val minecraft = target.substringBeforeLast('-')
    val instances = when (target.substringAfterLast('-')) {
        "fabric" -> mapOf("Run FFL Fabric $minecraft" to "fabricPrismLaunch")
        "neoforge" -> mapOf("Run FFL NeoForge $minecraft" to "neoForgePrismLaunch")
        else -> emptyMap()
    } + if (target == "1.20.1-fabric") mapOf("Run FFL Forge $minecraft Connector" to "forgeConnectorLaunch",
        "Run FFL Homestead" to "homesteadPrismLaunch") else emptyMap()
    instances.forEach { (name, launchTask) ->
        stonecutter registerChiseled tasks.register(name, stonecutter.chiseled) {
            group = "friendsforlife"
            versions { _, version -> version.project == target }
            ofTask(launchTask)
        }
    }
}

// Deletes every Prism instance the build set up (instance.cfg notes say "Managed by ... Friends For Life"), worlds
// included, so instances for old versions don't pile up. Instances whose game is running are skipped; other
// instances are never touched. The next preparePrismInstances or "Run FFL ..." task sets them up again.
tasks.register("cleanPrismInstances") {
    group = "friendsforlife"
    description = "Deletes the Prism instances set up by this build (worlds included)"
    doLast {
        val home = System.getProperty("user.home")
        val prismData = file((findProperty("prism.data") as String?) ?: "$home/.local/share/PrismLauncher")
        val instances = prismData.resolve("prismlauncher.cfg").takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("InstanceDir=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { prismData.resolve(it) } ?: prismData.resolve("instances")
        val managed = instances.listFiles().orEmpty().filter { dir ->
            dir.resolve("instance.cfg").takeIf { it.isFile }?.readLines()
                ?.any { it.startsWith("notes=Managed by") && "Friends For Life" in it } == true
        }.sortedBy { it.name }
        if (managed.isEmpty()) {
            logger.lifecycle("No Friends For Life Prism instances in ${instances.path}")
            return@doLast
        }
        // Games, i.e. Java processes started for an instance (not e.g. a shell that mentions its path)
        val running = ProcessHandle.allProcesses().toList()
            .filter { it.info().command().orElse("").substringAfterLast('/').startsWith("java") }
            .mapNotNull { it.info().commandLine().orElse(null) }
        managed.forEach { dir ->
            if (running.any { (dir.path + "/") in it }) {
                logger.warn("Skipped '${dir.name}': its game is running")
            } else if (dir.deleteRecursively()) {
                logger.lifecycle("Deleted '${dir.name}'")
            } else {
                logger.warn("Couldn't fully delete ${dir.path}")
            }
        }
    }
}

allprojects {
    repositories {
        mavenCentral()
        mavenLocal()
        maven("https://maven.neoforged.net/releases")
        maven("https://maven.fabricmc.net/")
        // Owo
        maven("https://maven.wispforest.io")
        maven("https://maven.wispforest.io/releases")
        // owo-lib 0.13 (Minecraft 26.1) depends on kdl4j, which is only on JitPack
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.kdl-org") }
        }
        maven {
            name = "Terraformers"
            url = uri("https://maven.terraformersmc.com/")
        }
    }
}

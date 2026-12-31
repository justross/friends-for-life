pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
        mavenCentral()

        // Modstitch
        maven("https://maven.isxander.dev/releases/")

        // Loom platform
        maven("https://maven.fabricmc.net/")

        // MDG platform
        maven("https://maven.neoforged.net/releases/")

        // Stonecutter
        maven("https://maven.kikugie.dev/releases")
        maven("https://maven.kikugie.dev/snapshots")
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.6+"
}

stonecutter {
    kotlinController = true
    centralScript = "build.gradle.kts"

    create(rootProject) {
        /**
         * @param mcVersion The base minecraft version.
         * @param loaders A list of loaders to target, supports "fabric" (1.14+), "neoforge"(1.20.6+), "vanilla"(any) or "forge"(<=1.20.1)
         */
        fun mc(mcVersion: String, name: String = mcVersion, loaders: Iterable<String>) =
            loaders.forEach { vers("$name-$it", mcVersion) }

        // Configure your targets here!
        mc("1.20.1", loaders = listOf("fabric"))
        mc("1.21.1", loaders = listOf("fabric", "neoforge"))
        mc("1.21.10", loaders = listOf("fabric", "neoforge"))
        // Built against 26.1.2, listed for all of 26.1.x. No NeoForge: owo-lib has no NeoForge build for 26.1.
        mc("26.1.2", name = "26.1", loaders = listOf("fabric"))

        // This is the default target.
        // https://stonecutter.kikugie.dev/stonecutter/guide/setup#settings-settings-gradle-kts
        vcsVersion = "1.20.1-fabric"
    }
}

rootProject.name = "FriendsForLife"


// IDEA runs root-project tasks by path (":chiseledBuild"), but Stonecutter 0.6 only recognises a chiseled task by its
// bare name, so it would build the inactive versions without their sources (jars with no classes). Use bare names
// for the chiseled tasks registered in stonecutter.gradle.kts; keep this pattern in step with them.
val chiseledRootTasks = Regex("chiseled.+|runForgeConnector|runNeoForgePrism|preparePrismInstances|Run FFL .+")
gradle.startParameter.setTaskNames(gradle.startParameter.taskNames.map { name ->
    if (name.startsWith(":") && chiseledRootTasks.matches(name.substring(1))) name.substring(1) else name
})

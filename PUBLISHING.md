# Building and publishing

## Build every version

```sh
./gradlew chiseledBuild
```

Jars land in `versions/<target>/build/libs/friendsforlife-<version>+<target>.jar`
(ignore the `-dev.jar` files in the Fabric targets). Build through `chiseledBuild`: building a single target
that isn't the active Stonecutter version produces an empty jar.

## One-time setup

1. In `gradle.properties`, fill in:
   - `publish.modrinth_id`: the project slug or ID from the Modrinth URL
   - `publish.curseforge_id`: the numeric **Project ID** from the CurseForge project page sidebar
2. Create API tokens:
   - Modrinth: Settings → PATs, with the *Create versions* scope
   - CurseForge: https://legacy.curseforge.com/account/api-tokens
3. Copy `secrets.properties.example` to `secrets.properties` and paste the tokens in:
   ```properties
   modrinth.token=...
   curseforge.token=...
   ```
   `secrets.properties` is in `.gitignore`, so it never gets committed. (The `MODRINTH_TOKEN` /
   `CURSEFORGE_TOKEN` environment variables also work, e.g. for CI; the file takes priority.)

`curseforge.api_key` in the same file isn't needed for publishing. It's a CurseForge API key (from
https://console.curseforge.com) that `./gradlew "Run FFL Homestead"` downloads the Homestead modpack with.

## Releasing

1. Bump `releaseVersion` at the top of `build.gradle.kts`.
2. Add a `## <version>` section at the top of `CHANGELOG.md`. The newest section becomes the release notes.
3. Preview what will be uploaded. This builds everything and prints each upload without sending it:
   ```sh
   ./gradlew chiseledPublish -Ppublish.dry_run=true
   ```
4. Publish all 5 targets to both sites:
   ```sh
   ./gradlew chiseledPublish
   ```
   Uploads go out as **beta** by default. Override with `-Ppublish.release_type=release` (or `alpha`),
   or change `publish.release_type` in `gradle.properties`.

To publish a single target (e.g. `./gradlew :1.21.10-neoforge:publishMods`, or `publishModrinth` for one site),
first make it the active Stonecutter version ("Set active project to ..."). A target that isn't active builds
an empty jar on its own; the upload tasks check for this and refuse. `chiseledPublish` always builds correctly.

If an ID or token is missing, the upload task fails before anything is sent.

## Per-target settings

Each `versions/<target>/gradle.properties` has `publish.minecraft_versions`, the game versions that
jar is listed under (comma-separated). For example, set it to `1.21.9,1.21.10` if you've verified
the 1.21.10 jar also works on 1.21.9.

Every upload declares owo-lib as a required dependency; Fabric uploads also require Fabric API.

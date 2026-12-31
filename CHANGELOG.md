# Changelog

The newest `## ` section is used as the release notes when publishing (see PUBLISHING.md).

## 1.4.1

- Added support for Minecraft 26.1, 26.1.1 and 26.1.2 (Fabric only: owo-lib has no NeoForge build for 26.1)
- Added support for Nautiluses, including Vanilla Backport's on 1.20.1 and 1.21.1
- Added support for Happy Ghasts on 1.21.10 and 26.1, and on 1.20.1 and 1.21.1 with Vanilla Backport. The first player to put a harness on one claims it, and only they can collar it, even if someone else swaps the harness. If a dispenser harnessed it, or it was harnessed before this update, take the harness off and put it on again first
- Added support for mobs that other mods make tameable on 1.20.1: the Mossbloom (Clutter with Tameable Mossbloom), the Minisheep (WilderNature with Tameable Minisheep) and Ribbits (with Tameable Ribbits)
- Pets that are being ridden can't be summoned or sent home anymore, and neither can a Happy Ghast with a player standing on it, so nobody falls off
- Fixed items carried by the Spawn mod's Hamsters being duplicated when they're summoned on 1.20.1
- Nautiluses are summoned or sent home into the nearest water within 8 blocks, and stay where they are if there is none (on land they can't move, and Guardians dry out)
- Added a Manage page to the roster. Give a pet to another online player (they accept or decline from chat), or release it, which makes it wild again and gives you its collar back. Both are confirmed by holding the button, and only work on a summoned pet
- Added a Collar Pet key (unbound by default, under Friends For Life in Controls). Look at one of your pets and press it to put a collar on it, or to take its collar off (also for pets whose own mod uses sneak + right-click, like the Spawn mod's Hamsters). It only targets your own pets, so other mobs in the way don't get the click, and the collar can be anywhere in your inventory
- Fixed pets changing appearance after respawning or being summoned when a resource pack gives mobs random skins (OptiFine or Entity Texture Features random entity textures)
- Worlds upgraded to 26.1 keep their pets, homes and ocarina bindings (the mod's save files are moved to 26.1's new location the first time they're loaded)
- Added commands for operators to deal with any player's pet, e.g. a broken one or one whose owner has left: `/friendsforlife pets [owner]` lists every pet with links to `/friendsforlife untrack <pet>` (takes it off the roster, leaving the mob tamed), `release <pet>` (makes a loaded pet wild) and `remove <pet>` (deletes the mob too, even in an unloaded chunk)
- Added the `friendsforlife:uncollarable` entity type tag for mobs a collar can't go on. It includes Ars Nouveau's animated blocks, summons and familiars, and data packs can add more
- Fixed a server crash when a Guardian mode pet was downed while its owner was offline. Without a home block for the pet or its offline owner, it now goes to the world spawn
- Fixed the roster crashing on 1.20.1 and 1.21.1 when a pet's name isn't valid JSON (e.g. names set by Cozy's Improved Wolves)
- Fixed pets sent home going back to their owner, e.g. after being hurt. Only telling a pet to sit ends its stay at home now, and pets keep wandering around their home after their chunk reloads
- Fixed wolves and other mobs losing their own wandering after being summoned from home
- Guardian mode pets now attack mobs like any tamed pet (only Companions stay out of fights)
- Fixed old copies of a pet coming back (with the items in their chests) when their chunk loaded after the pet was released, uncollared or untracked
- Fixed a server crash on 1.21.10 and 26.1 when a pet sent home wandered while its owner was offline
- Fixed a pet that was told to sit and stood up again wandering off instead of following its owner
- Fixed a pet given to another player still wandering around its old owner's home
- Fixed the collar being lost when it was taken off with a full inventory
- Fixed the Collar Pet key not working on horses, donkeys, mules, llamas and camels
- Fixed a released Guardian pet being unable to die, and a downed pet being sent home twice when hit again straight away
- Fixed pet names showing with quotes or as raw text on 1.21.1 when playing on a server
- Fixed the Ocarina sending a pet home in the player's dimension instead of its home's
- Fixed horses, donkeys and llamas not being saved when their chunk unloaded on Fabric, so a summon could bring back an older state
- Fixed a held Release or Give button on the roster's Manage page acting on another pet if the pet disappeared meanwhile, and the roster crashing when a pet was downed while it was open with no pets
- Fixed changing a pet's mode on the roster being ignored while the pet wasn't loaded: it now takes effect the next time the pet loads
- Players can only see their own pets now: `/listpets <player>` is for operators, and servers no longer send players the positions of other players' pets
- Servers now check that a player owns the pet they summon or change, and limit how often a player can offer pets to others

## 1.4.0

- Added support for Minecraft 1.21.10 (Fabric and NeoForge)
- Added the `/listpets` command on NeoForge (it was only available on Fabric)
- Added support for Forge 1.20.1 through Sinytra Connector, using the Fabric 1.20.1 jar (with Forgified Fabric API and the Fabric build of owo-lib)
- Fixed pets turning into pigs when summoned. Pets collared while riding something (a boat, a minecart, a seat, another mob) were saved without their type in 1.3.x. Pets that haven't turned into pigs yet are repaired automatically
- Pets that already turned into pigs, and pets of unknown types (e.g. from a removed mod), are untracked when the world loads, and their leftover pigs are removed
- Fixed pets sometimes being duplicated when summoned, e.g. on the first summon after a restart while the pet was in an unloaded chunk, or after another mod moved the pet. Leftover copies are removed when their chunk loads, including duplicates made by earlier versions once the pet has been summoned again
- Fixed horses' heads being cut off at the top of the roster
- Fixed horses showing no saddle in the roster on 1.20.1 and 1.21.1 (and llamas showing no carpet on 1.20.1)
- Fixed collared pets staying invulnerable after the mod is removed. Pets are only invulnerable while the mod is installed (pets saved by 1.3.x are updated the next time they're saved). If the mod was already removed, use `/kill` or `/data merge entity <pet> {Invulnerable:0b}`

# KillBoard + RankWeapons (Paper 1.21+)

Two plugins:
- **KillBoard** - Top 10 ladder, floating billboard at spawn, rank above heads, rank stealing, bot support.
- **RankWeapons** - one legendary weapon per rank (#1 Gravity Mace ... #10 Shadow Blade). Needs KillBoard.

## Build the jars
**On a PC (Java 21 + Maven):**
    mvn package
Jars: `killboard/target/KillBoard-1.0.0.jar` and `rankweapons/target/RankWeapons-1.0.0.jar`

**No PC? Use GitHub:** create a repo, upload this whole folder (keep the `.github` folder), open the
*Actions* tab -> "Build plugins" -> Run workflow. Download the `plugins` artifact when it finishes.

If your server is not 1.21.4, change `<paper.version>` in the root `pom.xml` (any 1.21.x, now set to 1.21.11).

## Install
Put BOTH jars in `plugins/`, restart. KillBoard must load first (RankWeapons `depend`s on it).

## Setup
1. Stand on flat, open ground and look at the spot where you want the billboard, then run
   `/kb board create spawn`  (optional size: `/kb board create spawn 21 12`, default 15 wide x 10 tall).
   A real block billboard (stepped base, two gold/lantern pillars with sparkles, glowing gold frame with purple
   crying-obsidian accents, dark panel) is built 4 blocks in front of you, facing you, with the Top 10
   (rank + name, gold/silver/bronze colours) written on BOTH sides in huge text (readable from 50+ blocks).
   Already built the old version? Run `/kb board rebuild spawn` to upgrade it.
2. Text looks mirrored? `/kb board flip spawn`. Text too high/low? `/kb board height spawn -0.5`.
   Bigger/smaller text: `/kb board scale spawn 1.2`. Remove it: `/kb board remove spawn` (old blocks come back).
3. The billboard blocks are protected from players (non-admins), TNT, creepers, pistons and endermen.
   Change the blocks in `plugins/KillBoard/config.yml` -> `structure:`.
4. If the text disappears when you walk away: raise `entity-tracking-range.display` in `spigot.yml` (default 128 is fine).
5. Bots: if your Vex bots are fake players they already count. Label them with `/kb bot add <botname>`.
   If they are named mobs (Zombie/Villager with custom name), set `bots.count-named-mobs: true` in KillBoard/config.yml.

## Custom textures (resource pack)
The pack is in `resourcepack/RankWeapons-Pack.zip` (SHA-1 `dad802f44407c62573baf2ec12de867d256b97c7`).
1. Put it online with a direct link. Easiest: it is already inside your GitHub repo, so the link is
   `https://github.com/<user>/<repo>/raw/main/resourcepack/RankWeapons-Pack.zip`
2. Start the server once, then open `plugins/RankWeapons/config.yml`, paste that link in `resource-pack.url`
   (sha1 is already filled in), save, restart.
3. Players now get the pack on join and see the custom icons. Until `url` is set, normal item looks are used.
Made for Minecraft 1.21.11 (players need 1.21.4+). Do not re-zip the pack, or the SHA-1 changes.
The weapons are real 3D models (in hand, on the ground); inventory slots show a flat icon.
Credit: the Gravity Mace inventory icon uses the 'Knightfall' texture from *Custom Mace Textures* by Julian2Craft & ghostley (Modrinth).

## Commands (/kb)
top, rank [player], set <player|bot> <1-10>, remove <player|bot>, reset confirm, bot add|remove|list,
title <text>, reload, board create|move|remove|rebuild|scale|height|bg|flip|list|refresh
Permission for admin commands: `killboard.admin` (op by default).
RankWeapons (admin = `rankweapons.admin`, op by default):
`/rw give <player> <weapon|all>`, `/rw giveall <weapon|all>`, `/rw clear <player|all>`, `/rw list`, `/rw sync`.
Weapon can be the name (`flame_sword`), part of it (`flame`) or the rank number (`2`).
Given weapons are "event weapons": not tied to a rank, never auto-removed, can be dropped/stored, powers work the same.

## Rules
- Kill a ranked player and you take their rank (if you were already better, nothing changes; if you were ranked lower, you swap).
- Empty Top 10 slots are filled by the first kill from an unranked player.
- Same killer + same victim within 60s gives no rank change (anti farm). Change in config.yml.
- Venom Spear / Wind Spear are real 1.21.11 spears (Netherite / Diamond) with Lunge III, normal spear charge/jab still works.
- The weapon follows the rank automatically. Weapons never drop on the ground and can't be put in chests.

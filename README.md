# Crime Server Essentials 0.7.17

Version 0.7.17 adds `/back`, returning players to their previous teleport or death location across dimensions with the existing destination safety checks. Return points persist across reconnects and normal restarts; successful returns swap the two locations. Grant `crimeserveressentials.command.back` through LuckPerms. See [behavior, permissions and limits](docs/BACK.md). Install the updated server JAR and restart; existing clients remain compatible.

Version 0.7.16 adds a configurable two-line Multiplayer server-list MOTD with colours and formatting. Edit `[serverlist]` in `config/crime/crimeserveressentials-common.toml`, then run `/cse reload` and refresh the Multiplayer list. The default is “Calemi & Kray's Organized Crime” / “Your city. Your story.” See [MOTD configuration, server icon and player counts](docs/SERVER_LIST.md). Install the updated server JAR and restart; existing clients remain compatible.

Version 0.7.15 directly synchronizes the server's `kubejs/assets` into clients' `kubejs/assets` over the Minecraft connection. It transfers only missing/changed files, conservatively removes previously managed files, verifies downloads and automatically reloads resources only when assets changed, before entering the world. Unchanged joins and cached assets after a fresh client launch need no extra reload. Install this version on both server and clients. See [asset sync configuration, limits and recovery](docs/KUBEJS_ASSET_SYNC.md).

Version 0.7.14 adds configurable plot production licences. AE2 Inscribers using the four circuit presses progress when their plot's team owner or any current teammate has `crimeserveressentials.licence.ae2_processors`, including offline players. Otherwise processing pauses with contents intact; machines store no ownership. Includes whole block-entity tick and right-click item adapters, plus an API for additional processing and multiblock adapters. CPlots gains no dependencies. See [licence configuration, grants and API](docs/PRODUCTION_LICENCES.md). Install the updated server JAR and restart.

Version 0.7.13 adds native subcommand adapters for LuckPerms 5.4.150 and WorldEdit 7.3.8, plus CPlots 1.0.30's command-only administrator check. Grants such as `crimeserveressentials.command.lp.user.info`, `crimeserveressentials.command.worldedit.version` and `crimeserveressentials.command.cplots.plots.maintenance.status` work without parent/root grants. Native command events, aliases and server-backed suggestions are gated; gameplay protections remain separate. Replace the server JAR and restart. See the [mod command audit and setup examples](docs/MOD_COMMAND_ADAPTERS.md).

Version 0.7.12 adds independent subcommand grants. Grant `crimeserveressentials.command.crime.unstuck` for `/crime unstuck` and `/crime unstuck cancel` without granting `/crime` or `/crime reload`. Existing root grants still authorize the whole root, so remove the old root/bundle grant when narrowing access. Suggestions and help show only permitted branches, and live changes refresh without reconnecting. Install the updated server JAR and restart; existing clients remain compatible. See [subcommand setup](docs/COMMAND_PERMISSIONS.md#subcommand-grants).

Version 0.7.11 supports FTB Quests 2101.1.37's boolean reward API and cancellable pre-claim event, fixing the server crash when a command reward is claimed during login. Command rewards retain their queue reservations, permission checks and duplicate-delivery protection. The optional FTB Quests integration now requires 2101.1.37 or later within 2101.1.x; use matching FTB Quests versions on server and clients. Install the updated CSE server JAR and restart.

Version 0.7.10 extends the configuration-to-play handover deadline from 15 to 60 seconds, allowing large modpacks to finish client registry and block-state cache rebuilding before joining. Install the server JAR and restart; existing clients remain compatible. Normal gameplay timeouts and keepalive intervals retain their native values.

Version 0.7.9 fixes scheduled-function player provenance, isolates queued command authority, preserves command-block functions using `execute as`, and makes rejected FTB command rewards retryable. Claims are reserved while queued and retained once execution begins to prevent duplicate effects. CSE command rewards at native level 2 or higher work without player grants; passive features and bypass permissions remain protected. Replace the server JAR and restart; 0.7.7 clients remain compatible.

Version 0.7.8 restores server-defined FTB Quests command rewards without granting players access to those commands. Rewards retain FTB's configured native permission level and player identity; their authority expires with the command queue. It also permits native level-2 command blocks and command-block minecarts to use FTB `change_progress`, while other editor commands stay restricted. Normal player commands, OP restrictions, permissions and feature protections remain enforced. Replace the server JAR and restart; 0.7.7 clients remain compatible. See [quest reward authority](docs/COMMAND_PERMISSIONS.md#ftb-quests-command-rewards).

Version 0.7.7 fixes client login failures while NeoForge merges command suggestions. Install it on affected clients and restart the game; updating only the server cannot fix the client hook. Server command visibility, permission checks, OP restrictions and live revocation remain enforced.

Version 0.7.6 fixes trade-audit compatibility with CEconomy 1.0.23, including the crash when opening a trading post. Replace the server JAR and restart. Existing 0.7.0–0.7.5 clients remain protocol-compatible.

Version 0.7.5 adds `crimeserveressentials.command.<modid>.*` to authorize a mod's commands together, including separate roots and aliases. For example, `crimeserveressentials.command.worldedit.*` authorizes WorldEdit commands and its native tool permissions without a separate `worldedit.*` grant. Individual root denials still block those roots. Loaded command bundles appear in LuckPerms suggestions; unidentified/shared roots still need individual grants. See [mod-wide grants](docs/COMMAND_PERMISSIONS.md#mod-wide-grants).

Version 0.7.4 fixes the disclaimer scrollbar: drag its thumb or click its track to scroll. Reaching the bottom enables acknowledgement, and both confirmation boxes are still required before accepting. Install this version on affected clients to receive the GUI fix.

Version 0.7.3 makes `crimeserveressentials.command.<root>` the command authority for vanilla, CrimeServerEssentials and standard NeoForge permission checks. A contextual transient bridge supplies LuckPerms' native permissions when a LuckPerms command-root grant is active, so manually granting `luckperms.*` is no longer required. Player identity is preserved and OP status is unchanged. Individual tag unlocks, colours, exemptions, bypasses and passive feature permissions remain separate. See [supported systems and grant examples](docs/COMMAND_PERMISSIONS.md).

Version 0.7.2 registers the mod's permissions with NeoForge for LuckPerms autocomplete, including `.exempt` nodes, bypass nodes and the command/tag nodes loaded at startup. This makes the nodes discoverable without granting them automatically.

Version 0.7.1 requires `crimeserveressentials.command.<root>` for every player command, including vanilla and other mods' commands, in addition to existing permissions. Players receive no command access until these nodes are granted through LuckPerms. OP does not bypass the gate. See the [server-wide command allowlist and grant examples](docs/COMMAND_PERMISSIONS.md). Tags also stay hidden until their individual permissions are granted.

Version 0.7.0 adds 40 personal milestone tags, real online playtime tracking and a dedicated FTB tag reward. The release ZIP includes the [quest/config overlay and installation instructions](milestone-delivery/INSTALL-MILESTONES.md).

Current JAR: **crimeserveressentials-0.7.17.jar**; the documented ZIP can be generated with `releasePackage`. See the [upgrade checklist, new settings and permission grants](docs/UPGRADING.md), [release changes](CHANGELOG.md) and the [plain-language changelog](changelog-neoforge.md). Install 0.7.7 on affected clients for the login fix, and use the updated server JAR for the current release. The CEconomy 1.0.23 fix and mod-wide grants are retained; older 0.7.x versions remain protocol-compatible, but affected clients must update. Affected clients need 0.7.4 or later for the disclaimer scrollbar fix. Affected oωo/Accessories clients still need the compatibility fix introduced in 0.6.3.

Version 0.6.8 makes `/help` a clickable index of mods with available commands. `/help worldedit [page]`, `/help minecraft [page]` and `/help csessentials [page]` open that group's commands. Listings, categories and completion remain permission-filtered.

Version 0.6.7 fixes `/msg @p` command rewards targeting the executing player, including FTB Quests rewards. Self messages deliver once and preserve existing `/reply` targets. Player permissions and message restrictions still apply.

Version 0.6.6 adds Essentials-style `/help [search term] [page]` and `/help csessentials [page]`, including aliases and permitted subcommands. Listings and completion use each player's live permissions. `/crime help` retains category browsing.

Version 0.6.5 allows command blocks to use /msg, /tell and /w with target selectors such as @p, @a and @r, including filters. Messages use the command source's display name and retain incoming-message toggles. This change is server-side; see [command-block messaging](docs/EXTRA_COMMANDS.md#command-block-messaging).

Version 0.6.4 preserves a commanded flight speed when scrolling in spectator mode. Install 0.6.4 on the server and the affected clients for this fix. Spectator scrolling remains available when no CSE flight-speed command is active, and the spectator menu still scrolls normally.

Version 0.6.3 fixes oωo/Accessories network codec compatibility with NeoForge 21.1.262. The optional compatibility bridge preserves NeoForge's packet-direction checks and works on both client and server.

The current Create pack also requires `maxThreads = 1` in each server/client installation's existing `config/fml.toml` to avoid intermittent startup registrations. See the [upgrade instructions](docs/UPGRADING.md).

Version 0.6.2 adds whole-transaction audit admission, ordered failed-write retries with bounded restart journals, permission-controlled quarantine review/export, and cancellation of pending snapshot restores/copies. See [audit reliability and quarantine administration](docs/AUDIT.md).

Version 0.6.1 adds staff-note corrections and withdrawal, retaining original text/authorship and a complete attributed revision history. See [staff-note commands and permissions](docs/STAFF_TOOLS.md#staff-note-corrections-and-withdrawal).

Also included: `/dossier` combines current restrictions, punishment history and staff notes with audit/snapshot links; optional death and pre-clear inventory backups improve recovery coverage; `/cse doctor` combines protection health and privately alerts authorised staff to failures.

Compressed, changed-only inventory snapshots check online players every 15 minutes and retain history for 90 days, including armour, offhand and Curios equipment/cosmetics. Optional death snapshots and committed pre-clear backups add labelled recovery points. Staff can view, restore to the original player, or copy to themselves with separate permissions, confirmations and durable safety backups. See [inventory snapshots, commands and recovery limits](docs/SNAPSHOTS.md).

The modded audit module records world, inventory and CEconomy activity, with immediate lossless payload compression, staff inspection and guarded block/chunk rollback and restore. Audit history has no automatic retention; `/csaudit purge <7d|1m|6m|1y>` previews permanent deletion of older history before confirmation. See [audit commands, permissions, coverage and recovery limits](docs/AUDIT.md).

Permission-based AFK kicking is available in 0.3.0. See [AFK setup, exact configuration, LuckPerms permissions and testing](AFK.md) and the [AFK changelog](CHANGELOG-AFK.md). It defaults to disabled. Set `player-idle-timeout=0` manually before enabling it.

An Essentials-style **Minecraft 1.21.1 mod**, built with Java 21 and **NeoForge 21.1.262**. Server utilities and chat use LuckPerms as the only player permission authority. The client provides a custom tag selection screen with live search, previews and group-controlled unlocks.

## Install

Successful `gradlew.bat build` runs publish the verified JAR into `../LATEST BUILT JARS` (the shared C&K Organized Crime workspace folder). Only the latest Crime Server Essentials JAR is kept there; other mods' files are preserved. JAR intermediates use its `.staging/` directory; `build/libs` is no longer the release location. Run `gradlew.bat releasePackage` to also create the documented ZIP and SHA-256 checksums in `dist/`.

1. Install NeoForge 21.1.262 or a later **21.1.x** release on the server.
2. Install **LuckPerms NeoForge 5.4.150** for live-server testing. Its download is labelled 1.21.4, but [the LuckPerms issue tracker reports it working on 1.21.1 and resolving the 5.4.140 login capability error](https://github.com/LuckPerms/LuckPerms/issues/4183). Development, unit tests and the multiplayer server fixture pin this same version through Modrinth version `dKAPoPGd`.
3. Put `crimeserveressentials-0.7.17.jar` from the release ZIP or `../LATEST BUILT JARS` in the server's `mods` folder, replacing the previous JAR.
4. Grant the desired permission nodes through `/lp` or the LuckPerms web editor.

## Presentation and tab list

Clients fit long tab decorations to the actual pixel width, keeping account names clear of ping/score columns. Decorations shorten first; exceptionally narrow rows scale the account name. Server metadata and chat names are retained in full. The health footer uses a separate heading and metrics line for readability.

`/help` shows a permission-filtered mod index. `/help <mod> [page]` opens that mod's command list with clickable syntax and navigation. `/help csessentials [page]` lists this mod's commands, aliases and subcommands; `/crime help` retains its category index. Command/description search also remains available. See [command help, unreadable-item diagnostics and exact styling scope](docs/COMMAND_HELP.md). The 0.6.8 package includes the JAR and current documentation; historical verification remains labelled by release.

Command feedback uses a consistent emerald heading, readable text and coloured states, for example `CRIME » God mode DISABLED for Ashley1.` `/lag` shows a compact health panel with tick capacity, average/p95 tick time, memory and per-dimension activity, plus a clickable profiling action. Audit lookups show five readable entries per page, clickable details/navigation and snapshot tooltips.

The tab list displays the current LuckPerms prefix, selected authorised chat tag and account username. A branded header shows visible players online/server capacity; the footer shows ping on its own line, then SERVER HEALTH with estimated TPS and average milliseconds per tick (MSPT), followed by a community message. Lower MSPT means more spare tick time; 50 MSPT consumes the full 20-TPS tick budget. Updates apply within about one second, including permission/context or tag changes. Counts respect the viewer's vanish visibility. Standard Minecraft tab-list packets provide this presentation without requiring this mod on the client.

All mod configuration files live under `config/crime/`. On first startup after upgrading, existing settings and tags from the old `config/` location are copied into this folder if the new files do not already exist. The originals are retained as backups; future edits belong in `config/crime/`.

In `config/crime/crimeserveressentials-common.toml`, edit:

```toml
[tablist]
enabled = true
serverName = "&#00b88cCalemi & Kray's Organized Crime"
subtitle = "Your city. Your story."
footer = "Respect the rules • Enjoy the city"
```

`serverName` supports the existing `&` colour/format codes; subtitle/footer are plain text. `/cse reload` applies presentation configuration. Tab names retain account usernames so staff can identify players consistently. The selected tag still requires both `crimeserveressentials.tags` and its individual tag grant; the LuckPerms prefix follows current metadata. The displayed TPS capacity is inferred from tick duration; `/lag profile` measures ticks over its sampling interval.

Higher LuckPerms priorities appear higher in the tab list. Priority is the highest explicit weight among groups inherited in the player's current context. When none of those groups has a weight, the highest applicable prefix priority is used; otherwise priority defaults to zero. Equal priorities retain vanilla tie ordering. Changes refresh within about one second. Install 0.5.4 on clients for priority sorting; Minecraft 1.21.1 has no native tab-order field, so unmodded clients retain vanilla order while still receiving the names/header/footer. This does not change scoreboard teams, collision or overhead-name rules.

```text
lp group owner setweight 100
lp group admin setweight 80
lp group staff setweight 60
lp group vip setweight 20
lp group default setweight 0
```

Install the same JAR on clients to use the custom `/tags` screen and see AFK/LuckPerms prefixes above players' heads. LuckPerms is required on the dedicated server only. Clients without this mod can still use the utility/chat commands, `/afk` announcements and `/tags select <id>` / `/tags clear`. Integrated single-player servers are not supported. The mod does not bundle LuckPerms or its API.

## Commands and permissions

The 0.5.0 additions include portable cartography/grindstone/loom/smithing/stonecutter menus, guarded inventory clearing, trash, XP/item controls, moderation, travel/spawn commands, diagnostics, vanish with optional JourneyMap 6.0.9 radar filtering, and private messaging/ignore/mute/social spy. Version 0.5.1 adds `/reply` and `/r`, `/warn`, paginated `/warnings` punishment history, permanent `/ban` and `/banip`, and mute reasons. Version 0.5.2 adds a mandatory first-join [disclaimer and acknowledgement screen](docs/DISCLAIMER.md). Version 0.5.3 adds LuckPerms-configured feed cooldowns, a searchable staff punishment history screen, and optional timed freezes. See [staff tools configuration](docs/STAFF_TOOLS.md) and [complete command syntax and permissions](docs/EXTRA_COMMANDS.md).

From 0.7.3, `crimeserveressentials.command.<root>` grants supply the CSE command permissions listed below automatically, including targeting and subcommands. The tables retain the legacy native permission names for reference. Individual tag unlocks, colour/formatting features, exemptions, bypasses and passive visibility/alerts remain separately granted. Root nodes are denied unless LuckPerms grants them, including for OP players. Groups, inheritance, wildcards and online contexts apply. Server console/RCON remain trusted. Command blocks may use /msg, /tell and /w at their normal command level; other CSE commands still deny command blocks and arbitrary non-player sources. See [command authority](docs/COMMAND_PERMISSIONS.md) for supported systems and limits.

| Command | Permission | Targeting another player |
| --- | --- | --- |
| `/fly` | `crimeserveressentials.fly` | `crimeserveressentials.fly.others` |
| `/fly on` / `/fly off` | `crimeserveressentials.fly` | same as above |
| `/fly <player> [on\|off]` | `crimeserveressentials.fly` | same as above |
| `/fly on <player>` / `/fly off <player>` | `crimeserveressentials.fly` | same as above |
| `/speed fly <0–10> [player]` | `crimeserveressentials.speed.fly` | `crimeserveressentials.speed.fly.others` |
| `/speed <0–10>` | `crimeserveressentials.speed.fly` while flying; `crimeserveressentials.speed.walk` otherwise | Use an explicit type to target another player |
| `/speed walk <0–10> [player]` | `crimeserveressentials.speed.walk` | `crimeserveressentials.speed.walk.others` |
| `/heal [player]` | `crimeserveressentials.heal` | `crimeserveressentials.heal.others` |
| `/feed [player]` | `crimeserveressentials.feed` | `crimeserveressentials.feed.others` |
| `/repair [player]` | `crimeserveressentials.repair` | `crimeserveressentials.repair.others` |
| `/gmc [player]` | `crimeserveressentials.gamemode.creative` | `crimeserveressentials.gamemode.creative.others` |
| `/gms [player]` | `crimeserveressentials.gamemode.survival` | `crimeserveressentials.gamemode.survival.others` |
| `/gmsp [player]` | `crimeserveressentials.gamemode.spectator` | `crimeserveressentials.gamemode.spectator.others` |
| `/gma [player]` | `crimeserveressentials.gamemode.adventure` | `crimeserveressentials.gamemode.adventure.others` |
| `/afk` | `crimeserveressentials.afk` | Own status only |
| `/anvil` | `crimeserveressentials.anvil` | Own portable menu |
| `/workbench` | `crimeserveressentials.workbench` | Own portable menu |
| `/furnace` | `crimeserveressentials.furnace` | Own temporary furnace |
| `/burn <player> [seconds]` | `crimeserveressentials.burn` | Single online target; 10 seconds by default, maximum 300 |
| `/spawnmob <mob>[:data][,<passenger>[:data]] [amount] [player]` | `crimeserveressentials.spawnmob` | `.others` for a named player; `.stack` for passengers; [syntax and examples](docs/EXTRA_COMMANDS.md#mob-spawning) |
| `/invsee <player-or-UUID>` | `crimeserveressentials.invsee` | Main inventory, armour and offhand |
| `/invsee <player-or-UUID> curios [page]` | Base invsee node + `crimeserveressentials.invsee.curios` | Curios equipment and cosmetics; pages start at 1 |
| Edit invsee contents | Base invsee node + `crimeserveressentials.invsee.edit` | Requires Curios node too when editing Curios |
| Inspect/edit an offline inventory | Relevant invsee nodes + `crimeserveressentials.invsee.offline` | Existing saved player only |
| `/enderchest` | `crimeserveressentials.enderchest` | Open your own normal editable ender chest |
| `/enderchest <player-or-UUID>` | Base enderchest node + `crimeserveressentials.enderchest.others` | Another player's ender chest, read-only without edit node |
| Edit another player's ender chest | Relevant enderchest nodes + `crimeserveressentials.enderchest.others.edit` | Existing online/offline contents |
| Inspect/edit an offline ender chest | Relevant enderchest nodes + `crimeserveressentials.enderchest.others.offline` | Existing saved player only |
| Show the player's LuckPerms prefix above their head | `crimeserveressentials.nametag.prefix` | Grant to the player whose prefix should appear |

Target arguments require **both the base permission and its `.others` permission**, even if the target is yourself. Targets are single online players; permitted selectors are supported by Minecraft's entity argument. The console must provide a target.

- `/fly` toggles the flight allowance granted by this mod. It lets the player start flying with the normal double-jump controls. It preserves creative/spectator flight and a pre-existing flight allowance from another mod.
- Players receiving flight or speed changes must themselves have the matching movement permission. Staff cannot use `.others` to bypass the target's movement eligibility. Turning off this mod's flight does not require the target to retain its permission.
- Movement permissions are checked every 20 ticks, including world/context changes. Revocation removes owned flight or restores the original speed within about one second at normal TPS. Turning flight off while airborne can cause a fall.
- Flight and speed are session-only. Logout, login after a crash/restart, and player recreation on death/End return clean up changes. Normal dimension travel keeps the session active, subject to current permissions.
- `/speed 10` changes your flight speed while actively flying, or your walking speed otherwise. Flight allowance alone does not select flight speed. Selection and its corresponding permission are checked at execution. `/speed fly 10` and `/speed walk 10` let you change either independently, including their existing target-player forms. Console use requires an explicit type and player.
- Speed `1` is vanilla speed, `0` stops movement of that type, and `10` is ten times vanilla speed. Walk speed changes the movement attribute's base value while retaining potion/other attribute modifiers. Cleanup restores the values recorded before the first change.
- Authorized flight speeds set by this mod receive a bounded adjustment to the server's movement distance check, so sprint flight at speed 10 does not exceed its fixed vanilla threshold. Ground, vehicle, elytra, collision and teleport checks remain unchanged; revoking the relevant permission removes the adjustment immediately. Very fast travel can still encounter chunk-loading or other mods' movement limits.
- `/heal` restores maximum health and extinguishes fire. `/feed` restores hunger and saturation and clears exhaustion. These commands do not remove potion effects.
- `/repair` repairs the target's **main-hand item**; undamaged/non-damageable items are rejected.
- Gamemode shortcuts set the named mode directly. `.others` permits staff to set that mode for a target even when the target lacks the corresponding command permission. Vanilla `/gamemode` permissions are managed separately by Minecraft/LuckPerms.
- `/afk` toggles a session-only manual AFK status and announces it with the account username. Moving, looking, chatting or interacting automatically clears it. Commands count as activity for idle kicking but do not automatically clear the manual status, so `/afk` can toggle off correctly. Both toggles and public announcements have separate five-second per-player cooldowns. Rapid automatic returns still clear the label immediately and notify the returning player privately, without another public announcement. Cooldowns survive automatic returns; logout clears the status.
- Manual AFK status works even when idle kicking is disabled. It does not grant `afk.exempt`, pause or reset the idle timeout by itself. Existing genuine-activity hooks still reset the idle tracker. Idle kicking does not automatically set the manual AFK status.
- The tab list replaces an AFK player's selected tag with a bold cyan `[AFK]` badge, keeping their LuckPerms prefix and account name. Their tag selection is retained and returns when AFK clears, subject to its current permissions. Players without a selected tag also show the badge. Updates appear within one second and work on standard clients.
- Modded viewers see `[AFK] [Prefix] Name` above players' heads. The AFK marker follows the manual status and its permission; the prefix requires `nametag.prefix` on the named player and uses current LuckPerms metadata/contexts. Updates occur within one second. Existing name text, scoreboard/team visibility, and team membership are retained; hidden names are not forced visible. No nickname or chat tag is added to this overhead label. Nameplate state is clientbound only, discarded on disconnect, and cleared for departing players.

Examples from the server console:

```text
lp group default permission set crimeserveressentials.feed true
lp group vip permission set crimeserveressentials.fly true
lp group vip permission set crimeserveressentials.speed.fly true
lp group staff permission set crimeserveressentials.heal true
lp group staff permission set crimeserveressentials.heal.others true
lp group default permission set crimeserveressentials.afk true
lp group vip permission set crimeserveressentials.nametag.prefix true
lp group staff permission set crimeserveressentials.gamemode.creative true
lp group staff permission set crimeserveressentials.gamemode.creative.others true
```

Keep LuckPerms' command-list update option enabled so client suggestions reflect permission changes. Commands also recheck permission during execution, including commands parsed before a revocation. Unknown/unloaded users or unavailable LuckPerms contexts are denied.

## Portable menus and inventory administration (0.4.0)

Portable anvil and workbench menus use normal recipes and costs. The anvil keeps normal XP/enchantment/rename behavior without placing, damaging or removing a world anvil. Closing an anvil or workbench returns its input items normally.

The portable furnace uses smelting recipes, fuel burn times, output stack limits, recipe unlocks and smelting XP. It processes at most once per server tick while open. Closing it, including logout, drops remaining input, unconsumed fuel and output at the operator's location exactly once; partial progress and remaining burn time are discarded. Nothing is retained for a later `/furnace`. It never places or updates a furnace block. Revoked menu permissions close access through normal server menu validity checks.

Inventory inspections use a server-owned six-row container. Main inventory slot order is hotbar (1-9), remaining inventory (10-36), boots, leggings, chestplate, helmet, offhand; unused padding cannot hold items. Curios is a separate view, ordered by slot type, with equipped slots followed by that type's cosmetic slots. `/invsee <player> curios 2` opens the second page. Modded clients get slot-label tooltips even on empty slots; clients without the mod receive the ordering in chat. Inspection openings have a one-second per-viewer cooldown.

View and edit permissions are separate. Without the relevant edit node, all menu item actions are rejected on the server, including shift-clicks, number-key swaps and dragging. Online edits apply to the live inventory. An editor closes when permissions are revoked, the target leaves/dies/respawns, or a Curios slot layout changes. Administrative edits can remove bound/cursed equipment and place items directly in equipment slots; these permissions are intended for staff. Online Curios item-handler validation is applied; offline edits cannot run the absent player's equip/unequip callbacks or context-dependent rules. Curios support is optional and the storage/API integration was checked against NeoForge Curios 9.5.1 for 1.21.1. Equipped-item effects are processed by Curios when the live player ticks or subsequently joins.

Offline targets may be identified by UUID or a locally recorded name; no network profile lookup blocks the server. At world startup, older player files are converted using Minecraft's player data fixer, with exact originals retained in `<world>/crimeserveressentials/playerdata-backups`. This allows `/tpoffline`, `/invsee` and `/enderchest` to use supported older saves without the player first joining this server. Set `[essentials] migratePlayerDataOnStartup=false` to disable conversion. Corrupt, future-version, oversized and unsafe conversions are skipped and reported in the server log. Names are indexed from local `usercache.json`/NeoForge `usernamecache.json` and saved `bukkit.lastKnownName`/`LastKnownName` metadata; a UUID-only save with no recorded name must be addressed by UUID. Conversion upgrades vanilla schemas; it does not invent missing mod capabilities or perform mod-specific registry migrations.

One viewer at a time can open a given offline player's inventory or ender chest. Each item transaction saves immediately using a verified temporary file and atomic replacement, preserving other player/mod data and a `.dat_old` backup. The server refuses an overwrite if the file changes externally, an item cannot be decoded, or an atomic replacement is unsupported. A failed save restores the operator's cursor/inventory and staged slots. If the target joins, the offline editor closes and never writes its stale snapshot. This does not provide crash-atomic transfers across two different player files; Minecraft still saves the operator's inventory through its normal player-save lifecycle. Files and Curios layouts are bounded to prevent unbounded reads or slot allocations.

Offline editors block Q/Ctrl-Q drops, dropping the cursor outside the menu, and number-key/offhand swaps because world drops cannot be reversed on a failed file save. Use normal clicks or shift-click to transfer items; close the editor before dropping or swapping items in your own inventory. This protection was added in 0.4.1 after reviewing a drop-and-save-failure duplication risk.

## Broadcasts (Chat module)

`/broadcast <message>` or `/broadcast chat <message>` announces `[Broadcast] Message` in server chat and requires `crimeserveressentials.broadcast`. `/broadcast screen <message>` sends it to chat and as a centered title to every player, and additionally requires `crimeserveressentials.broadcast.screen`. These use vanilla chat/title packets, so viewers do not need the client mod. Colour/format codes still require the actor's existing `chat.color` / `chat.format` permissions; they are not enabled by the broadcast node. Messages are limited to 256 characters, and player senders have a shared five-second cooldown across both modes. Server console/RCON remain trusted administrative senders. Broadcasts belong to Chat; the other commands above belong to Essentials.

Example administrative grants:

```text
lp group staff permission set crimeserveressentials.invsee true
lp group staff permission set crimeserveressentials.invsee.edit true
lp group staff permission set crimeserveressentials.invsee.offline true
lp group staff permission set crimeserveressentials.invsee.curios true
lp group staff permission set crimeserveressentials.enderchest true
lp group staff permission set crimeserveressentials.enderchest.others true
lp group staff permission set crimeserveressentials.enderchest.others.edit true
lp group staff permission set crimeserveressentials.enderchest.others.offline true
lp group staff permission set crimeserveressentials.broadcast true
lp group staff permission set crimeserveressentials.broadcast.screen true
```

## Modules and configuration

The generated file `config/crime/crimeserveressentials-common.toml` contains:

```toml
[modules]
utilities = true
chat = true
alts = true
audit = true
disclaimer = true
```

The five modules are **Essentials** (movement, gamemodes, healing, repairs, AFK, portable workstations and inventory administration), **Chat** (formatting, nicknames, tags, broadcasts and private communication), **Alts** (possible-alt history and staff alerts), **Audit** (persistent activity logging and guarded recovery), and **Disclaimer** (mandatory acknowledgement). The `utilities` key retains its old spelling for config compatibility and controls the entire Essentials module, including AFK.

Restart after changing module switches so the registered command tree matches the enabled modules. Disabling Essentials also rejects previously registered utility commands, cleans up owned movement changes and stops AFK kicks. Use `/csessentials reload` (permission `crimeserveressentials.reload`) to reload all modules' settings, including Essentials AFK settings and Chat's tag catalog. Every module validates before any new state is applied. The administrative command remains available even when modules are disabled. There are no separate module reload commands.

`EssentialsModule` defines the shared command/event registration contract, `ModuleManager` owns module composition, and `PermissionService` centralizes LuckPerms checks. New modules must route every player action through that service. This release does not replace vanilla or other mods' command permissions.

## Chat module

Chat appears as `[Prefix] [Tag] [Name] Message`, using the LuckPerms prefix and the saved nickname/tag. Hovering a nickname shows the original account username. Plain chat remains public; colours and text formatting require separate permissions and are denied by default.

`/tags` opens a custom client screen with permitted tag cards, available/selected states, a live search bar, pagination and a chat preview. Tags stay hidden until the player has the matching `crimeserveressentials.tags.<id>` permission. `/nick <name>` sets a nickname; `/nick off` resets it. Nicknames and tags persist by UUID across normal saves and restarts. Every selection is checked by the server against the current LuckPerms permissions.

Private messaging, `/reply` / `/r`, ignore, mute and social spy are implemented. See [chat/tag setup, GUI controls, all permissions and LuckPerms group examples](docs/CHAT.md) and [communication command syntax and permissions](docs/EXTRA_COMMANDS.md).

## Build and verify

```powershell
.\gradlew.bat build
```

The Gradle wrapper downloads the build tools and dependencies. If your shell supplies an incorrect Java user home, set `GRADLE_USER_HOME` to your normal Gradle cache directory before building.

The test suite runs through NeoForge's JUnit launcher with LuckPerms installed. It checks deny-by-default behavior, contextual cache lookup, separate self/others permissions, permission revocation after command parsing, command visibility, speed bounds, movement cleanup, creative/survival transitions, preservation of pre-existing flight, and respawn attribute restoration. LuckPerms cache decisions and player objects are mocked for these unit tests; an interactive multiplayer test remains necessary before deploying to the live server.

The suite also checks offline inventory persistence and conflict rollback, read-only/edit permission enforcement through menu clicks, armour/offhand and Curios serialization, target login invalidation, furnace processing and item drops, broadcasts, moderation history, feed cooldowns, timed freezes, disclaimer protection and audit recovery. The test counts in version-specific documentation describe those historical releases; see [current verification results and limits](docs/VERIFICATION.md) for the latest run.

Travel commands validate collision, footing, fluids, build height, world border and hazards before teleporting. Both ordinary fire and soul fire are rejected by the shared guard used by `/spawn`, `/top` and `/tpoffline`.

Manual server checks:

1. Join as a non-OP player without nodes; none of the utility commands should be usable. Verify an OP without nodes is also denied.
2. Grant `crimeserveressentials.fly`, run `/fly on`, and double-jump to fly. Revoke it and verify flight is removed within 20 ticks.
3. Grant a world-scoped movement permission, change dimensions and verify the new context applies.
4. Verify base permission alone cannot target another player; grant `.others` and retry.
5. Test `/speed walk 3`, potion movement modifiers, logout and respawn. Confirm original movement values return.
6. Exercise heal/feed/repair on self and an online target; check console forms and rejection of invalid items/dead targets.

Upstream references: [NeoForge 1.21.1 setup](https://docs.neoforged.net/docs/1.21.1/gettingstarted/), [NeoForge Maven metadata](https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml), [LuckPerms API](https://luckperms.net/wiki/Developer-API), [ModDevGradle testing](https://github.com/neoforged/ModDevGradle#unit-testing-with-junit).

## Possible-alt monitoring

Private staff alerts, SQLite login history, address hashing, cooldowns and staff review are documented in [docs/ALTS.md](docs/ALTS.md).




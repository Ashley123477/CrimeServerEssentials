# Essentials and communication commands — 0.6.1

All nodes below start with `crimeserveressentials.`. Players, including OPs, require explicit LuckPerms grants. Command execution rechecks permissions after parsing. Console/RCON are trusted; commands requiring a held item or a GUI require a player. Essentials commands use the existing `modules.utilities` switch; communication commands use `modules.chat`.

## Workstations and items

| Command | Node suffix | Behavior |
| --- | --- | --- |
| `/cartographytable` | `cartographytable` | Portable vanilla cartography menu |
| `/grindstone` | `grindstone` | Portable grindstone; normal XP/enchantment behavior |
| `/loom` | `loom` | Portable banner loom |
| `/smithingtable` | `smithingtable` | Portable smithing menu, including modded recipes |
| `/stonecutter` | `stonecutter` | Portable stonecutter |
| `/workbench` | `workbench` | Existing portable crafting table |
| `/clearinventory [player]` | `clearinventory`; `clearinventory.others` for another player | Requests confirmation; deletes main inventory, armour and offhand only |
| `/clearinventory confirm <token>` | Same nodes, checked again | One-use 30-second confirmation; cancels if inventory changed |
| `/disposal`, `/trash` | `disposal` | Items placed in the menu are permanently deleted on close; cursor is returned normally |
| `/exp` | `exp` | Shows your level and progress |
| `/exp set <level> [player]` | `exp`; `exp.others` for another player | Sets level 0–10000, resets progress, updates total XP |
| `/exp add <levels> [player]` | Same | Adds/removes levels; resulting level must remain 0–10000 |
| `/hat` | `hat` | Swaps a single held item with your helmet, preserving the old helmet in your hand; binding restrictions apply |
| `/itemdb` | `itemdb` | Shows held item registry ID, stack size, durability and a bounded component summary |
| `/itemname <text>`, `/itemname clear` | `itemname` | Changes/removes held item's custom name |
| `/itemlore <line1\|line2>`, `/itemlore clear` | `itemlore` | Changes/removes lore; use a plain vertical bar as a line separator, maximum 10 lines/1024 characters |
| `/firework power <0–3>` | `firework` | Edits flight power of the held rocket, preserving its explosion effects |

Workstations use server-owned vanilla menus and recipe logic without placing blocks. Their input slots are cleaned up through the normal menu close lifecycle; no workstation retains a hidden inventory. The existing portable furnace still drops its remaining contents on close. Trash deliberately deletes its contents; it is not a recoverable storage menu.

Clear confirmation covers all 41 vanilla inventory slots and never clears Curios, an ender chest, or an offline player. It first closes the target's active container and compares the resulting inventory with the confirmed snapshot. Returned cursor/workstation items therefore cancel a stale clear request rather than being unexpectedly destroyed. Successful clears are logged with operator and target names. With snapshot safety backups enabled, a committed `before_clearinventory` recovery point is required before deletion; failures and inventory/permission/session changes cancel the clear. Success reports its backup ID. Restore uses the existing snapshot preview/confirmation workflow. With that option or the snapshot module disabled, no backup is created.

Item text colour/format codes additionally require `chat.color` / `chat.format`. These do not follow automatically from itemname/itemlore permissions.

## Mob spawning

```text
/spawnmob <mob>[:data][,<passenger>[:data]] [amount] [player]
```

Amount defaults to one. Without a player argument, look at a block within 100 blocks: mobs appear in the adjacent space on the face you hit. A named player uses that player's position and dimension. Console/RCON must supply both amount and an online player name or UUID. Hidden players are unavailable to player senders who cannot see them. Player selectors are not supported.

Use vanilla names (`zombie`, `cave_spider`), familiar spellings (`CaveSpider`, `ZombiePigman`, `MushroomCow`), or registered IDs (`minecraft:zombie`, `modid:entity`). Any summonable entity type is accepted, including modded entities; types disabled by the world's feature flags cannot be created. Namespaced mob data uses another colon: `minecraft:zombie:baby`. Tab completes IDs, common data, passenger entries, amounts and visible player names.

Supported data is `baby`/`adult` for ageable mobs and zombies, `charged`/`powered` for creepers, dye colour names or `sheared` for sheep, and size `1`–`16` for slimes/magma cubes. Unsupported data fails before any requested entities are added. This covers common Essentials variants; other Essentials mob data and arbitrary NBT are not accepted.

Comma-separated entries form passenger stacks: each following entity rides the preceding one. `pig,zombie` puts a zombie on a pig. Amount counts stacks; the configured limit counts every requested entity, generated mob and passenger. Natural zombie jockey initialization is disabled so commands cannot take over existing chickens; use an explicit `chicken,zombie:baby` stack instead.

```text
/spawnmob zombie 5
/spawnmob zombie:baby 2
/spawnmob minecraft:creeper:charged 1
/spawnmob sheep:light_blue 3
/spawnmob slime:4 1
/spawnmob pig,zombie:baby 2 Ashley
```

Players need `crimeserveressentials.command.spawnmob`, which supplies the command's native `spawnmob`, `spawnmob.others` and `spawnmob.stack` checks through the existing command authority system. Those native nodes remain available for compatibility; the root grant is still required. OP alone does not grant access. The command follows `modules.utilities`, and rechecks permissions/module state at execution.

```text
lp group admin permission set crimeserveressentials.command.spawnmob true
```

In `config/crime/crimeserveressentials-common.toml`, `[essentials] spawnMobLimit` defaults to `100` and accepts `1`–`1000`. Oversized or non-positive requests fail instead of silently changing the amount. Spawn destinations must be loaded, within the border/build height and have enough collision-free space for all requested entities, including positioned passengers. Native mob initialization and NeoForge entity-join checks apply. Entities created during initialization are staged until validation; generated passengers share the same count and checks. If validation or addition fails, the command removes the full batch and reports failure. Initialization that attempts to spawn into another dimension is rejected.

## Players, travel and moderation

Time shortcuts (0.5.15) use vanilla `/time set` values and apply across all server dimensions. They require the Essentials module (`modules.utilities=true`), work from players/console/RCON, and leave the daylight-cycle gamerule unchanged. Player permission checks use LuckPerms, including for OPs, and are repeated at execution. `/crime help staff` includes each shortcut only when permitted.

| Command | Permission node | Time |
| --- | --- | --- |
| `/day` | `crimeserveressentials.time.day` | 1000 ticks |
| `/night` | `crimeserveressentials.time.night` | 13000 ticks |
| `/midnight` | `crimeserveressentials.time.midnight` | 18000 ticks |
| `/noon` | `crimeserveressentials.time.noon` | 6000 ticks |

Grant all four with `lp group admin permission set crimeserveressentials.time.* true`, or grant each node separately. These shortcuts set the absolute day-time counter like vanilla `/time set`; dimensions with fixed sky lighting may not show a visible change.

| Command | Node suffix | Behavior |
| --- | --- | --- |
| `/god [player]` | `god`; `god.others` | Toggles standard damage protection |
| `/freeze [player]` | `freeze`; `freeze.others` | Toggles movement and normal world/container interaction blocking; chat remains available |
| `/freeze <duration> <player> [reason]` | `freeze`; `freeze.others` | Freezes until the timer expires; another timed freeze replaces the deadline |
| `/unfreeze [player]` | `freeze`; `freeze.others` | Releases an existing freeze without toggling it on |
| `/punishments [player-or-UUID]`, `/warnings <player-or-UUID> gui` | `warnings` and `warnings.gui` | Custom searchable, filtered punishment history screen; client mod required |
| `/kill [player]` | `kill`; `kill.others` | Kills self or one online player; deliberately bypasses god; selectors are unsupported |
| `/sudo <player> <command>` | `sudo` | Runs a command as the target with their own permissions; never grants OP or bypasses LuckPerms |
| `/near [radius]` | `near` | Nearby players in the same dimension, sorted by distance; default 100m, maximum 1000m |
| `/list` | `list` | Online names/count filtered for vanish visibility |
| `/seen <player-or-UUID>` | `seen` | Online status or recorded logout time; hidden players are not reported online |
| `/tpoffline <player-or-UUID>` | `tpoffline` | Reads an existing offline save and teleports you to its last location; never edits the target's data |
| `/top` | `top` | Teleports to the highest unobstructed surface with solid footing |
| `/setspawn` | `setspawn` | Saves your current dimension, position and rotation as the command spawn |
| `/spawn [player]` | `spawn`; `spawn.others` | Teleports to command spawn, falling back to overworld world spawn |
| `/back` | `back` | Returns to your previous teleport or death location if safe; grant `command.back`. See [details](BACK.md) |
| `/discord` | `discord` | Clickable configured invite from `[essentials] discordInvite` in common TOML |
| `/warn <player-or-UUID> <reason>` | `warn` | Records a warning; notifies an online target |
| `/warnings <player-or-UUID> [page]` | `warnings` | Staff-only moderation history, newest first, eight entries per page |
| `/ban <player-or-UUID> [reason]` | `ban` | Permanent UUID ban; replaces the vanilla command root |
| `/banip <online-player-or-IP> [reason]`, `/ban-ip` | `banip` | Permanent connection-address ban |
| `/tempban <player-or-UUID> <duration> [reason]` | `tempban` | Uses Minecraft's persisted UUID ban list with an expiry date |
| `/tempbanip <online-player-or-IP> <duration> [reason]` | `tempbanip` | Bans the connection address and disconnects matching online players |
| `/unban <player-or-UUID>` | `unban` | Removes an existing UUID ban |
| `/unbanip <online-player-or-IP>` | `unbanip` | Removes an existing IP ban |

Durations use one positive integer and `s`, `m`, `h` or `d`, e.g. `30m`, `2h`, `7d`; maximum 365 days. Name resolution uses online players or the local profile cache; UUIDs are accepted without a remote lookup. Temporary bans refuse to replace an existing ban, so they cannot accidentally shorten a permanent ban. Minecraft enforces and expires the saved bans. Exemptions are `tempban.exempt`, `tempbanip.exempt`, `freeze.exempt` and `sudo.exempt`; `tempban.exempt` also protects offline targets (see below).

CSE UUID/IP ban and unban commands save through a temporary file and atomic replacement. A failed save restores the original in-memory ban state and leaves history/IP-subject attribution unchanged, so the operation can be retried. Targets are disconnected only after persistence succeeds. Filesystems without atomic replacement reject the edit.

### Moderation history

`/warnings` shows warnings and previous punishments, including `mute`, `unmute`, `ban`, `tempban`, `unban` and known-player IP ban/unban actions. Each entry includes its timestamp, action, staff name, reason and expiry (or indefinite duration). Expiry and removal never delete the original punishment record. This is a historical record, not an assertion that every listed punishment is still active. The newest 1000 entries per player are retained in world SavedData under their UUID, across normal restarts and name changes. Reads cannot modify the history. Staff player UUIDs are stored alongside names; console actions are identified by their source name.

`warn.exempt`, `ban.exempt`, `tempban.exempt` and `mute.exempt` protect targets whether online or offline; an offline target's LuckPerms data is loaded and checked with static/server contexts, and if LuckPerms cannot answer within 5 seconds the action is refused and nothing is changed. `banip.exempt` and `tempbanip.exempt` protect players currently online at that address. Viewing history requires `warnings` and creating warnings requires `warn`; neither is granted by default. Warning reasons are mandatory; other punishments use a default reason if omitted. No automatic escalation is performed.

History begins with actions issued through these commands in 0.5.1. Previously removed/expired punishments cannot be reconstructed; vanilla or third-party punishment commands are not automatically imported. IP bans are attributed to matching players connected when the ban is applied; unban entries can subsequently be attributed to those UUIDs even while offline. A literal IP with no known connected player cannot be attributed to a player history. IP addresses are not displayed by `/warnings`.

God and freeze are session controls, released when their target logs out or the server stops. They also stop applying when the initiating player leaves or loses the necessary self/others permissions. Console-issued controls last for the target's session. God cancels standard NeoForge incoming damage; arbitrary mods calling kill directly or changing health directly can bypass it. Freeze blocks standard action packets and anchors the target's position/dimension; a mod's custom packet actions may need specific integration.

Travel commands reject invalid dimensions, non-finite positions, destinations outside the border/build height, obstructed destinations, fluids at the destination and missing solid footing. They load the destination chunk normally. `/setspawn` is the Essentials command spawn; it does not change vanilla death respawn/bed mechanics. IP bans use the connection address: behind a proxy they can affect everyone sharing its address, so use UUID bans unless real-address forwarding is correctly configured.

`/kill` and `/list` replace their vanilla command roots when Essentials is enabled. `/msg`, `/tell` and `/w` similarly use the Chat module's permission checks. Grant their nodes to appropriate groups explicitly; OP status alone does not grant these replacements. Other vanilla/mod commands retain their own permission rules.

## Server diagnostics

See [staff tools and donor cooldown configuration](STAFF_TOOLS.md) for LuckPerms `/feed` metadata, timed freezes and the punishment history GUI.

`/lag` and `/gc` use `lag`. They show average and 95th percentile tick duration, a tick-capacity TPS estimate, heap usage, and per-dimension tick durations/chunk/entity counts. They do not force garbage collection.

`/lag profile [seconds]` (also `/gc profile`) requires both `lag` and `lag.profile`. The default is 10 seconds, allowed range 5–60, one sample at a time. Results include actual observed TPS, GC collection count/time, and the eight most expensive sampled entity/block-entity locations, their registry IDs and total/per-call timings. Storage is capped at 4096 locations plus an overflow bucket. Sampling runs on server ticks and is inactive otherwise.

This identifies measured tick hotspots rather than claiming to know every TPS cause. Parent entity timings include passengers; passengers are not separately ranked. Mod scheduled tasks, chunk generation, saves/IO, networking, and JVM stalls can dominate without appearing in these rankings. Use a full JVM profiler if the measured hotspots do not explain the slowdown.

## Vanish and JourneyMap

`/vanish [player]` uses `vanish`, plus `vanish.others` for another player. Vanish is saved by UUID across reconnects/restarts; its owner must retain `vanish` in their current context. `vanish.see` explicitly allows a viewer to see vanished players; do not grant it to ordinary users. View permissions refresh at most once per second.

Hidden players are excluded from vanilla entity tracking/spawn/update streams to unauthorized viewers and removed from their tab lists. Player-list packets are filtered per receiver, including latency/list refreshes and new joins. Server status counts/samples, normal player-name suggestions, `/list`, `/near`, `/seen`, public chat and this mod's nameplate/AFK announcements respect visibility. Join/quit and advancement announcements are suppressed. Vanished players cannot use normal world interaction packets, pick up items/XP, push other living entities, produce normal player step sounds/vibrations, trigger blocks, or become normal mob targets. They can use administrative inventory GUIs. This is an observation mode, not an invisibility potion.

**JourneyMap v2 support is optional and verified against NeoForge 1.21.1 JourneyMap 6.0.9.** The server subscribes to `PLAYER_RADAR_UPDATE_EVENT`, marks hidden UPDATE entries invisible and cancels them even for OP receivers without `vanish.see`. In that version, an invisible entry serializes only its UUID/visibility flag, with no entity ID, coordinates or rotation. An optional JourneyMap mixin also excludes that entry entirely from the outgoing location list, preventing ongoing radar updates from disclosing hidden UUID presence. It sends JourneyMap's `RemovePlayerPacket` when hiding a player, clearing the client's player-radar and player-data caches. Ordinary local radar also loses the entity through vanilla tracking removal. No extra client plugin is required; JourneyMap and its networking library supply the removal handler. If an installed JourneyMap has an incompatible integration API or radar method, startup fails explicitly rather than silently leaving global radar unfiltered.

Manual waypoints or previously recorded coordinates cannot be erased from another person's client. Arbitrary other mods can expose player lists, custom map positions, team data, scoreboard entries or interactions through separate APIs/packets; those need their own integration. Server administrators and mods still have access to the real player objects. This implementation cannot promise universal concealment from every possible mod.

## Communication (Chat module)

| Command | Node suffix | Behavior |
| --- | --- | --- |
| `/msg <player-or-selector> <message>`, `/tell`, `/w` | `msg` | Private messages to online players; command blocks support vanilla target selectors |
| `/reply <message>`, `/r <message>` | `reply` **and** `msg` | Replies to the latest successful private-message conversation in the current session |
| `/ignore <player-or-UUID> [duration]` | `ignore` | Blocks that player's normal public chat and private messages; no duration means indefinite |
| `/unignore <player-or-UUID>` | `ignore` | Removes an ignore; maximum 256 current ignored players |
| `/mute <player-or-UUID> [duration\|permanent] [reason]` | `mute` | Blocks normal public chat and private messaging; supports offline targets and records the reason |
| `/unmute <player-or-UUID>` | `mute` | Removes a mute |
| `/msgtoggle` | `msgtoggle` | Toggles blocking incoming private messages (enabled means blocking) |
| `/socialspy` | `socialspy` | Toggles receiving successful private-message copies; current permission is checked for each copy |

Ignore/mute expiry and message/spying toggles persist by UUID. An expired entry stops filtering immediately. Mutes do not prevent using administrative broadcast commands; those have separate privileged nodes. Online `mute.exempt` prevents applying/removing a mute through these commands. Private messages are limited to 256 characters and one per second per sender; blocked/invalid messages are never delivered to recipients or spies. Both parties' ignore lists are respected. Sender and recipient use literal usernames as command targets; a hidden recipient appears offline to unauthorized senders. Social spy requires both an enabled toggle and current permission, and does not copy blocked attempts. Normal public chat retains vanilla signing/delivery; per-recipient filtering is applied without rebroadcasting it as unsigned system chat. Other mods' chat channels/private messages need their own integration.

Example player grants:

```text
lp group default permission set crimeserveressentials.msg true
lp group default permission set crimeserveressentials.ignore true
lp group default permission set crimeserveressentials.msgtoggle true
lp group default permission set crimeserveressentials.list true
lp group default permission set crimeserveressentials.spawn true
lp group staff permission set crimeserveressentials.vanish true
lp group staff permission set crimeserveressentials.lag true
lp group staff permission set crimeserveressentials.lag.profile true
```

Grant destructive, sudo, moderation, editing, socialspy, and `.others` nodes only to the intended staff groups; none are bundled into player defaults by this mod.

Replies use UUIDs and update both participants' reply targets only after a successful delivery. `/msg`, `/tell`, `/w`, `/reply` and `/r` share the same one-second per-sender cooldown. Replies recheck both permission nodes, mute, ignore, incoming-message toggle, online status and vanish visibility on every execution. Logout clears conversations involving that player; restart clears all reply targets. Social-spy copies do not create reply targets.

Examples:

```text
lp group default permission set crimeserveressentials.reply true
lp group staff permission set crimeserveressentials.warn true
lp group staff permission set crimeserveressentials.warnings true
lp group staff permission set crimeserveressentials.ban true
mute Ashley1 30m Repeated chat spam
mute Ashley1 permanent Harassment
warn Ashley1 Ignoring staff instructions
warnings Ashley1 2
```

## Verification

The 0.5.1 build passed 160 tests with four integration checks skipped. New coverage verifies reply aliases sharing the PM cooldown, reply permission/privacy checks and logout cleanup, warning exemptions, history persistence/retention/pagination, mute reasons, permanent and temporary ban reasons retained after unban, failed-ban persistence handling, and IP unban attribution after the affected player disconnects. An isolated dedicated server with LuckPerms and JourneyMap passed registration of the new commands and exercised offline warning, mute/unmute, permanent/temporary ban/unban and history commands with retained reasons.

The 0.5.0 verification run passed 151 tests with four integration checks skipped (LuckPerms startup and optional audit/economy runtime fixtures). New regression coverage includes stale/one-use clear confirmations, XP bounds, replacement of vanilla command permission roots, private-message blocking/ignore expiry/social-spy permissions, per-recipient tab-list packet filtering, and god/freeze permission revocation. An isolated dedicated server with JourneyMap 6.0.9 passed command registration, radar event cancellation, hidden coordinate/UUID exclusion and live entity/furnace timing checks. Client startup without JourneyMap or LuckPerms also passed. Two-player visual testing of vanish, JourneyMap cached-marker removal, and all workstation/modded inventory interactions remains necessary in the target modpack.

## Dossier and server health

See [current staff tools](STAFF_TOOLS.md) for `/dossier`, `/staffnote` and `/cse doctor`, and [upgrade settings and permission grants](UPGRADING.md).

### Command-block messaging

From 0.6.5, command blocks and command-block minecarts can use `/msg`, `/tell` and `/w` with vanilla selectors. Enable command blocks through the normal `enable-command-block=true` server setting. Examples:

```mcfunction
msg @p Welcome to the city!
msg @p[distance=..12] You have entered the station.
msg @a[tag=arrivals] The next train is arriving.
tell @r You have been selected.
```

Selectors use the command source's position and dimension, including an `execute positioned` context. Names and online player UUIDs still work. Selection resolves to player recipients only; no matches is a command failure, and the success count is the number of recipients actually messaged. `@s` requires a player executor.

From 0.6.7, a single recipient may be the executing player. This supports FTB Quests command rewards such as `msg @p Quest complete!` when the source is positioned at the claiming player. For rewards executed as that player, `msg @s Quest complete!` targets the executor directly. Self messages appear once and do not create or replace `/reply` targets. Player permissions, selector permissions, mute, incoming-message toggles and the shared one-second cooldown still apply.

Command-block messages use the source's display name, honour `/msgtoggle`, retain the 256-character limit and can appear in enabled, permission-controlled social spy. They do not create or replace `/reply` targets and do not use a player's one-second cooldown. Console and RCON messages follow the same non-player delivery rules.

The exception is restricted to these three aliases. Player senders, including `execute as <player>`, still need their LuckPerms `msg` permission and Minecraft/NeoForge selector permission. Player selector batches skip self, players hidden from the sender, ignored players and message-blocking recipients, fail if no eligible recipient remains, and consume one shared private-message cooldown after a successful delivery. Other CSE commands continue denying command-block sources.

CrimeServerEssentials - Minecraft 1.21.1, NeoForge

Unreleased

Permissions
- Turning off a command's extra permissions now works. For example, a rank with /enderchest but `enderchest.others` set to false can no longer open other players' ender chests. The same applies to heal, fly, gamemode, spawnmob and the other commands with `.others` or similar sub-permissions.
- `.exempt` protections now also protect offline players from ban, tempban and warn. If LuckPerms can't confirm the protection within 5 seconds, the command is refused and nothing is changed.
- Players given commands such as /setblock, /fill, /data, /clone or /summon can no longer write command blocks that run commands. Only players in creative mode with server OP can write command block commands, the same as the command block screen.
- /sudo no longer runs commands with the target's OP level. It only uses the target's LuckPerms permissions.
- Fix command permissions being skipped after the server is stopped and started again without closing the game, such as in singleplayer.

Chat and moderation
- Muted players can no longer talk through /me, /say or /teammsg.
- /mute <player> off works on players who have `mute.exempt`.
- Nicknames with colour codes work when written in quotes, e.g. /nick "&bAlias".
- /kill works on players in god mode or vanish. Falling into the void also gets through god mode and vanish.

Other fixes
- Audit: mistyped quarantine pages, IDs or review reasons no longer mark the audit system as broken.
- Audit: deaths cancelled by another mod are no longer logged.
- Quest tag rewards with invalid or overly long tag names no longer cause errors in FTB Quests.
- Fix a startup crash in the disclaimer when its settings had not loaded yet.
- Clients now also check the NeoForge and Minecraft versions.

CrimeServerEssentials 0.7.17

Back
- Add /back to return to where you last teleported from or died, including the dimension and the direction you were facing. Using /back again takes you back to where you were.
- /back checks that the destination is safe, and keeps your saved location if the return fails or is cancelled. Frozen and dead players can't use it.

CrimeServerEssentials 0.7.16

Server list
- Add a configurable two-line server list message (MOTD) with standard and hex colours and formatting, set under `[serverlist]` in the server config and reloaded with /cse reload.
- Turning it off restores the MOTD from server.properties. Player counts, vanished players, the server icon and version info are unchanged.

CrimeServerEssentials 0.7.15

KubeJS asset sync
- The server sends KubeJS assets straight to players' clients while they join, and only sends files that changed.
- Files are checked before they are applied, originals are kept, and unrelated client files are never touched. Resources only reload when something actually changed.
- Servers that use asset sync need players to have this client version.

CrimeServerEssentials 0.7.14

Production licences
- Add plot production licences: an owner or member of the plot's team can supply the LuckPerms permission a machine needs, even while offline.
- AE2 Inscribers check licences for the four circuit presses. Denied recipes pause without using power or items.
- Licence rules are reloadable JSON files, with admin diagnostics and an API for other mods.

CrimeServerEssentials 0.7.13

Command permissions
- LuckPerms and WorldEdit subcommands can be granted individually, including their aliases.
- Granting part of the LuckPerms command only gives the matching LuckPerms permissions, and they are removed again when the grant is taken away.
- CPlots admin commands follow command permissions without changing creative mode or plot protections.
- Tab suggestions from other mods' commands are filtered by permission.

CrimeServerEssentials 0.7.12

Command permissions
- Grant single subcommands with `crimeserveressentials.command.<root>.<subcommand>`, without granting the whole command.
- The most specific grant or denial wins. Tab suggestions, /help and LuckPerms suggestions show only the subcommands a player can use.

CrimeServerEssentials 0.7.11

FTB Quests
- Update to FTB Quests 2101.1.37, fixing an error when claiming command rewards and when logging in.
- Tag rewards now need FTB Quests 2101.1.37 or later.

CrimeServerEssentials 0.7.10

Connection
- Players on slow connections get up to 60 seconds to finish joining instead of timing out. Normal in-game timeouts are unchanged.

CrimeServerEssentials 0.7.9

Commands and FTB Quests
- Scheduled functions remember which player started them, and check that player's permissions when they run, including after a restart.
- Command blocks keep working with /execute as and functions.
- FTB command rewards that fail before running can be claimed again. Rewards that started running can't be claimed twice.

CrimeServerEssentials 0.7.8

FTB Quests
- Admin-configured FTB Quests command rewards work again, without giving players access to those commands.
- Command blocks can use FTB's change_progress command.

New command
- Add /spawnmob with amounts, player targets, modded mobs, common mob options and mobs riding each other. The number spawned at once is limited by `spawnMobLimit` (default 100).

Fixes
- Audit: fix late or out-of-order audit records and large backlogs of saved audit files at startup.
- Nameplates update correctly after vanish, prefix and AFK changes.
- Ban and unban changes are saved safely, and nothing changes if saving fails.
- Frozen players can no longer use the creative inventory or move items.
- Offline inventories with damaged slot data open read-only instead of losing items. /invsee hides vanished players from tab completion.

CrimeServerEssentials 0.7.7

Fixes
- Fix players being disconnected while logging in. Install this version on clients as well as the server.

CrimeServerEssentials 0.7.6

Fixes
- Fix a crash when opening a CEconomy 1.0.23 trading post.

CrimeServerEssentials 0.7.5

Command permissions
- Grant every command from one mod at once with `crimeserveressentials.command.<modid>.*`.
- WorldEdit commands and tools work for players granted them, without permanent WorldEdit permissions.

CrimeServerEssentials 0.7.4

Disclaimer
- The disclaimer scrollbar can be dragged and clicked, and has a bigger grab area.
- Reaching the end of the disclaimer by any method enables the accept button.

CrimeServerEssentials 0.7.3

Command permissions
- Granting a command root also covers its targeting and subcommands. Tags, styles, exemptions and bypasses still need their own permissions.
- Granting a LuckPerms command root gives the matching LuckPerms permissions for as long as the grant lasts.

CrimeServerEssentials 0.7.2

Permissions
- All of the mod's permissions, including exemptions and bypasses, show up in LuckPerms suggestions before they are first used. Nothing is granted by default.

CrimeServerEssentials 0.7.1

Command permissions
- Every player command, including vanilla and other mods' commands, needs a `crimeserveressentials.command.<root>` grant. Server automation is unchanged.
- Tab completion and /help only show commands a player can use, and update when grants change.

Tags
- Tags are hidden until a player has the tag's permission.

CrimeServerEssentials 0.7.0

Tags and milestones
- Add 40 milestone tags for playtime, deaths, bag purchases, player kills, S2 participation and selling drugs and alcohol.
- Track real online playtime.
- Add an FTB Quests tag reward that grants tags through LuckPerms, retrying if LuckPerms is unavailable.

CrimeServerEssentials 0.6.8

Help
- /help opens a clickable list of mods; /help <mod> lists that mod's commands you can use.

CrimeServerEssentials 0.6.7

Fixes
- FTB Quests rewards using /msg @p no longer fail with "Choose another player".

CrimeServerEssentials 0.6.6

Help
- Replace /help and /? with a searchable, paged command guide that only shows commands you can use.

CrimeServerEssentials 0.6.5

Messages
- /msg, /tell and /w accept target selectors such as @a and @p.
- Command blocks, command block minecarts and the console can send private messages.

CrimeServerEssentials 0.6.4

Fixes
- Flight speeds set by command are kept when scrolling the mouse wheel in spectator mode. Install on clients as well as the server.

CrimeServerEssentials 0.6.3

Fixes
- Fix players with oωo or Accessories being disconnected on login with NeoForge 21.1.262. Install on clients as well as the server.

CrimeServerEssentials 0.6.2

Audit
- Failed audit database writes are retried and kept in a journal so nothing is lost after a crash.
- Bad audit records are quarantined without losing valid ones. Staff can list, export and review quarantined records.

Snapshots
- Cancelling or reloading now also stops restores waiting for their safety backup.

CrimeServerEssentials 0.6.1

Staff notes
- Staff notes have IDs, pages and a full edit history. Notes can be corrected or withdrawn with a reason, and the original stays visible. Staff clients need this version.

CrimeServerEssentials 0.6.0

Staff tools
- Add /dossier, an expanded /punishments and /staffnote.
- Add optional inventory snapshots before deaths and before /clearinventory.
- Add /cse doctor for health checks, with private alerts for staff, and the /cse shortcut for the admin command.
- Requires NeoForge 21.1.262 or later.

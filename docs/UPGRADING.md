# Upgrading to 0.7.17

Current JAR: `crimeserveressentials-0.7.17.jar`. The documented ZIP can be generated with `releasePackage`. Minecraft 1.21.1, Java 21, NeoForge 21.1.262 minimum. LuckPerms is required on the server; verification uses LuckPerms NeoForge 5.4.150 and CEconomy 1.0.23.

0.7.17 adds `/back`. Replace the server JAR and restart, then grant `crimeserveressentials.command.back` to the desired LuckPerms groups. Return points begin recording after installation; there is no historical import. Existing saved player/admin data is retained, and no client update is needed. See [return locations, persistence and safety](BACK.md).

0.7.16 adds a configurable Multiplayer server-list MOTD. Replace the server JAR and restart. The default two lines are enabled on upgrade; edit `[serverlist]` in `config/crime/crimeserveressentials-common.toml` and use `/cse reload` to apply further changes. Set `enabled = false` to restore the native MOTD. See [MOTD, icon and player counts](SERVER_LIST.md). No client update is needed for this feature; the 0.7.15 client requirement still applies when using direct KubeJS asset sync.

0.7.13 adds native subcommand adapters for LuckPerms, WorldEdit and CPlots' private command-admin checks. Replace the server JAR and restart; existing clients and data remain compatible. Branch grants such as `command.lp.user.info`, `command.worldedit.version` and `command.cplots.plots.maintenance.status` work without their roots. Native sibling commands remain gated before event dispatch, and explicit native LP denials remain effective. See the [mod audit, versions and examples](MOD_COMMAND_ADAPTERS.md).

0.7.12 adds independent literal subcommand grants. Replace the server JAR and restart, then grant `crimeserveressentials.command.crime.unstuck` for `/crime unstuck` and its cancel child. Remove old root/bundle grants if narrowing access; granting `command.crime` still authorizes its whole tree. Existing root grants, saved data and clients remain compatible. Suggestions/help filter forbidden branches, live branch changes refresh within 20 ticks, and redirect/nested/scheduled commands retain actor checks. See [subcommand grants](COMMAND_PERMISSIONS.md#subcommand-grants).

0.7.11 updates the optional FTB Quests integration to 2101.1.37 or later within 2101.1.x, fixing command-reward claim crashes. Use matching FTB Quests versions on server and clients. CSE's network protocol is unchanged.

0.7.9 fixes five quest/automation permission issues. Replace the server JAR and restart; no new player grants or protocol changes are required. Player-created scheduled functions and tags retain their UUID through save/reload and check live grants when executed. Previously saved timers have no recoverable player identity; review/recreate any pre-upgrade player-created timers. Command-block `execute as` functions retain native authority without raising permission levels. Reward commands no longer inherit their trigger's authority. CSE command rewards need native level 2 or higher; passive protections remain unchanged. Commands rejected before execution stay claimable; once execution begins, errors retain the claim to avoid duplicate delivery and should be checked by an administrator. Already-consumed rewards are not automatically reset. See [reward permission rules](COMMAND_PERMISSIONS.md#ftb-quests-command-rewards).

0.7.8 adds an optional FTB Quests 2101.1.36 command-reward adapter. Replace the server JAR and restart. No player command grants are needed for an administrator-configured reward; FTB's configured native permission level still applies. Level 0 retains the claimant's native level; non-OP rewards using vanilla teleport/effect normally need level 2. FTB `change_progress` additionally accepts real command blocks and command-block minecarts with native level 2 or higher; ordinary player authorization, other editor commands and arbitrary mod/console sources retain their existing checks. The adapter does not raise levels, add OP status, bypass quest completion/claim checks or grant protected CSE features. Reward authority is source-specific and expires when its Minecraft execution queue closes. Existing 0.7.7 clients remain compatible; affected older clients still need the client login fix. See [quest reward authority](COMMAND_PERMISSIONS.md#ftb-quests-command-rewards).

0.7.7 fixes a client login disconnect caused by accessing server state during NeoForge client-command merging. Install the updated JAR on affected clients and restart the game. Updating only the server cannot fix this client hook. Server permission enforcement remains unchanged, including default-deny execution, OP restrictions and live permission revocation. No new permissions, configuration changes or network protocol changes are required.

0.7.6 fixes the trade-audit hook for CEconomy 1.0.23, preventing trading-post interactions from crashing during class loading. Replace the server JAR and restart. No new permissions or configuration changes are required; clients on 0.7.0 through 0.7.5 remain protocol-compatible.

0.7.5 adds mod-wide command bundles. Replace the server JAR and restart; then grant, for example, `crimeserveressentials.command.worldedit.*` to authorize all classified WorldEdit command roots/aliases and its native tools. A separate native `worldedit.*` grant is not required. Use actual mod IDs, such as `minecraft`, `ftbquests`, `luckperms` and `crimeserveressentials`. Loaded bundles are registered for LuckPerms suggestions at startup. Existing root-specific grants remain valid, and resolved root denials override bundles. Unidentified/shared roots still need individual grants. No configuration or data migration is required; clients on 0.7.0 through 0.7.4 remain compatible. See [mod-wide grants and limitations](COMMAND_PERMISSIONS.md#mod-wide-grants).

0.7.4 fixes disclaimer scrollbar dragging and track clicks. Replace the JAR on affected clients and restart the game; changing only the server JAR cannot update the client GUI. Both acknowledgement boxes are still required before accepting. No new permissions, configuration changes or data migration are needed. Servers/clients on 0.7.0 through 0.7.3 remain protocol-compatible; update the server as well when upgrading from before 0.7.3 to receive the command authority changes described below.

0.7.3 changes the command gate from an extra restriction into command authority for vanilla, CSE and standard NeoForge permission checks. For example, `crimeserveressentials.command.heal` now supplies `heal` and `heal.others` automatically; the root authorizes the full command, including its subcommands/targeting. Existing module, eligibility, cooldown, preview and confirmation rules still apply. Individual tag unlocks, styles, exemptions, bypasses and passive visibility/alerts remain separately permissioned. OP status and player identity are preserved.

Grant `crimeserveressentials.command.luckperms` for `/luckperms` or `crimeserveressentials.command.lp` for `/lp`. The bridge supplies a transient contextual `luckperms.*` grant while an LP root is authorized; no persistent native permission is saved. Existing explicit LuckPerms native denials can still override that native wildcard. The owned transient grant is removed when authorization/context is lost, the player logs out or the server stops. Checks run before authorized invocations and at most every 20 ticks. Other mods with private authorization systems outside native command levels/NeoForge permissions need adapters. See [current command authority rules](COMMAND_PERMISSIONS.md).

Replace the server JAR and restart. Clients on 0.7.0 through 0.7.2 remain compatible. Existing permanent native grants are retained; they can be removed through LuckPerms when no longer wanted. Legacy CSE command grants remain accepted, while each invoked root still needs its command allowlist node.

0.7.2 publishes feature permission names to NeoForge's permission catalog, which LuckPerms imports for suggestions. This includes all `.exempt`/bypass nodes, current command roots and loaded tag IDs. Replace the server JAR and restart; clients on 0.7.0/0.7.1 remain compatible. Registration does not grant permissions or alter existing grants. New roots/tag IDs added after startup become part of the published catalog on the next restart; their full nodes can still be typed and granted immediately. See [permission discovery](COMMAND_PERMISSIONS.md#luckperms-suggestions).

0.7.1 introduces a default-deny command allowlist for every player command, including vanilla and other mods' commands. Before restarting with the new server JAR, use the console to grant `crimeserveressentials.command.<root>` to the intended LuckPerms groups, alongside their existing feature nodes. For example, `/spawn` now needs `crimeserveressentials.command.spawn` and `crimeserveressentials.spawn`. Grant `crimeserveressentials.command.disclaimer` to joining groups when vanilla clients must use the mandatory acknowledgement links. Console/RCON remain available for permission administration. No player, including an OP, bypasses the allowlist automatically. See [full rules, aliases and grant examples](COMMAND_PERMISSIONS.md).

Clients on 0.7.0 remain compatible. Tags now stay hidden until the player has their individual tag grant; tag/config data is preserved. Permission changes refresh the selector and command tree automatically. Existing module switches do not disable the global command gate.

0.7.0 adds the milestone tag catalog and quest overlay. Install 0.7.0 on the server and clients when using the new FTB reward and real-time statistic. Apply [the supplied configuration overlay](../milestone-delivery/INSTALL-MILESTONES.md); existing tag files are not automatically replaced. Back up and preserve the existing world/FTB progress. The new statistic imports historical tick time once, then measures real online elapsed time. The earlier compatibility statements below describe those earlier releases.

0.6.8 changes `/help` and `/?` to show mods with available commands first. Select a group or use `/help worldedit [page]`, `/help minecraft [page]` or `/help csessentials [page]`. `/help 2` now pages through the mod index. Search remains available, including `/help worldedit set` within a mod. Install on the server; clients on 0.6.4 through 0.6.7 remain compatible. No new permissions, settings or migrations are required.

0.6.7 allows single-recipient messages to the executing player, fixing `/msg @p` in FTB Quests command rewards when it selects the claiming player. These messages deliver once and preserve `/reply` conversations. Player permissions, selector permissions, mute, incoming-message toggles and the one-second cooldown still apply. Install on the server; clients on 0.6.4 through 0.6.6 remain compatible. No new permissions, settings or migrations are required.

0.6.6 replaces `/help` and `/?` with paginated, searchable command listings. Use `/help csessentials [page]` for this mod's commands, or keep using `/crime help` for categories. Each player's current permissions control listings and completion. Install 0.6.6 on the server; 0.6.4 and 0.6.5 clients remain compatible. No new permission nodes, configuration keys or database migrations are required.

0.6.5 adds command-block target selectors to /msg, /tell and /w, and allows trusted console/RCON messages without a player sender. Install 0.6.5 on the server; 0.6.4 clients remain compatible. There are no new client packets, permissions, module settings or database migrations. Command blocks need Minecraft's normal command permission level and must be enabled in server.properties. The exception applies only to these messaging aliases; executing as a player retains player permissions and privacy checks.

0.6.4 fixes spectator scrolling overriding a flight speed set with /speed or /speed fly. Install 0.6.4 on both the server and clients that need this fix. Commanded speeds from 0 through 10 remain selected; permission revocation or normal session cleanup releases the scroll lock. Uncommanded spectator scrolling and spectator-menu navigation retain vanilla behavior. The new channel is optional, so older or unmodded clients can still connect but do not receive this fix. No new permissions, configuration keys or database migrations are required from 0.6.3.

0.6.3 adds an optional oωo/Accessories compatibility bridge for NeoForge 21.1.262. Install the current release on the server and **every client using this affected oωo version**, including non-staff clients, unless that client already has an equivalent compatible upstream fix. It resolves packet codecs after NeoForge's normal checks. Upgrading from 0.6.2 requires no new CSE module settings, permissions or database migration; apply the loader setting below for this Create pack.

For the current Create/Registrate pack, set the existing root-level `maxThreads` value in **`config/fml.toml` on both the server and every client** before starting:

```toml
maxThreads = 1
```

Merge this one setting into the existing file. It serializes early mod initialization to avoid the intermittent callback failure or missing Create item registrations seen with parallel loading. It does not change server tick or world-generation worker settings. The QA runner applies it only in its isolated game directories and compares every Create item/block key between server and clients.

Upgrading from 0.6.1 automatically adds audit commit-marker and quarantine-review schema fields; no manual SQL is required. `[audit] bufferMiB=64` bounds estimated staged/queued audit event memory and takes effect after restart. Back up the complete `world/crimeserveressentials/` directory, including `audit-retry/`, together with SQLite files and WAL/SHM data. Retained `.pending` files replay automatically; do not delete them to clear a health warning.

New permissions since 0.6.2 are `crimeserveressentials.audit.quarantine.view`, `.export` and `.acknowledge`. Export and acknowledgement also require view. No new permissions are granted automatically. See [quarantine commands, evidence formats and storage limits](AUDIT.md#quarantine-administration). Acknowledgement preserves evidence and records reviewer identity/reason; session failure counters remain until restart. From 0.6.0 or earlier, existing notes also receive stable UUIDs on first access. Update staff clients to 0.6.4.

## Upgrade checklist

1. Stop the server and back up the complete world, including `crimeserveressentials/`, plus `config/crime/`. Keep SQLite databases with the matching world backup. Copying a running database's main file alone can omit WAL data.
2. Replace the previous Crime Server Essentials JAR with `crimeserveressentials-0.7.9.jar`. Clients already on 0.7.0 through 0.7.5 remain compatible. For older installations, update staff clients using the dossier, tags and other custom screens, and all affected oωo/Accessories clients. The dossier payload changed in 0.6.1; older clients cannot use this screen with the updated server. Normal commands remain available to clients without the mod when no affected oωo codec is present.
3. Start a copied-world test server first. Existing TOML files receive new default settings; existing tags, moderation history and inventory snapshot databases remain in use. Configuration belongs under `config/crime/`. Legacy root-level configuration migration still retains its originals.
4. Review the new settings and LuckPerms grants below. Module switches require a server restart. `/cse reload` and `/csessentials reload` reload the supported live settings and cancel recovery previews.
5. Run `/cse doctor`, `/csaudit status` and `/snapshots status`. Verify the dossier, note visibility and recovery actions using staff and ordinary-player accounts. Test death and confirmed inventory clear on disposable test inventories before deploying to the live world.

## New configuration

In `config/crime/crimeserveressentials-common.toml`:

```toml
[snapshots]
beforeDeath = true
beforeClearInventory = true
deathCooldownSeconds = 30

[health]
alerts = true
minimumFreeDiskMiB = 1024
```

Death snapshots are optional, force a separately labelled record and run before ordinary death drops. The cooldown is per player within the server session. A queued death snapshot can still fail or be lost in a crash; death continues normally. Inventory recovery can duplicate items that remain in the world, so use the existing guarded staff restore workflow.

When `modules.snapshots` and `beforeClearInventory` are enabled, `/clearinventory` waits for a committed backup. Storage/capture failure cancels the clear. Permissions, target session, expiry and inventory contents are checked again before deletion. Disabling this option or the entire snapshot module restores clearing without a backup. Trash, XP changes and arbitrary commands from other mods are outside this backup hook.

## New permissions and commands

All nodes start with `crimeserveressentials.` and require explicit LuckPerms grants, including for OP players.

| Command or capability | Node suffixes |
| --- | --- |
| `/dossier [player-or-UUID]`, also `/punishments` | `warnings` and `warnings.gui` |
| Read staff notes in the dossier | Above, plus `dossier.notes` |
| `/staffnote <player-or-UUID> <note>` | `dossier.notes` and `dossier.notes.add` |
| `/staffnote list` and `/staffnote history` | `dossier.notes` |
| `/staffnote correct` | `dossier.notes` and `dossier.notes.correct` |
| `/staffnote withdraw` | `dossier.notes` and `dossier.notes.withdraw` |
| Dossier Audit button | Above dossier permissions, plus `audit.lookup` |
| Dossier Snapshots button | Above dossier permissions, plus `snapshots.view` |
| `/cse doctor`, `/csessentials doctor` | `doctor` |
| Private health alerts | `doctor.alerts` |

For example:

```text
lp group staff permission set crimeserveressentials.warnings true
lp group staff permission set crimeserveressentials.warnings.gui true
lp group staff permission set crimeserveressentials.dossier.notes true
lp group staff permission set crimeserveressentials.dossier.notes.add true
lp group admin permission set crimeserveressentials.doctor true
lp group admin permission set crimeserveressentials.doctor.alerts true
```

Grant audit/snapshot access separately to the staff who need it. Dossier links never grant recovery or copy permissions. Console/RCON can add notes and run doctor; the dossier requires a modded player client. `/warnings <player> [page]` remains the chat-based punishment history command.

## Dossier scope

The Type button switches between all historical punishments, current restrictions, staff notes and individual punishment categories. Search and pagination apply to the selected section. Active restrictions come from the current UUID ban list, this mod's enabled mute state and its live session freeze state. Historical entries are never treated as proof of an active punishment. Offline IP restrictions and third-party restriction systems are outside this view.

Staff notes are stored by player UUID in world SavedData, independently of punishments. Each note records staff name/UUID and time, with a maximum of 256 characters and the latest 1000 notes retained per player. Original note fields are immutable. Corrections and withdrawal append attributed revisions; see [staff-note commands](STAFF_TOOLS.md#staff-note-corrections-and-withdrawal). Removing read permission prevents subsequent note responses; information already viewed cannot be withdrawn from a client.

Audit opens seven days of the selected player's activity across dimensions in chat. Snapshots opens the existing snapshot list in chat. Close the dossier to read the result and use its existing details/view controls.

## Doctor and alerts

Doctor combines audit/snapshot readiness, failure counters, queue usage, snapshot capture timings, database sizes including WAL/SHM, usable disk space on the world volume, LuckPerms availability and optional Curios/CEconomy presence. File metadata is read on a background worker. Doctor does not modify or repair databases and does not claim to verify their full integrity.

Health sampling starts 30 seconds after server startup and repeats every 30 seconds. Enabled alerts notify authorised online staff at the first unhealthy sample, at most once every five minutes while unhealthy, and once on recovery. Queue or snapshot buffer usage at 75% and low disk space trigger attention. Audit/snapshot failure counters retain failures for the server session, so resolving a transient problem does not erase that failure history or make that service healthy until restart. Full doctor details are requested separately; private alerts contain no player identities or staff notes.

## Verification

See [verification results](VERIFICATION.md) for the exact checks performed for this release and their limits. Historical results remain labelled by their original release.



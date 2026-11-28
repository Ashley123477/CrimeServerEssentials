# Staff tools and donor feed cooldowns — 0.6.2

## Presentation and existing offline players

Clients support tab-name fitting. Decorations are abbreviated with an ellipsis to fit the rendered column while preserving the account name and its formatting. The budget reserves heads, ping and scoreboard space, and follows GUI scale, font width and column count. Very narrow columns scale the full account name rather than cutting it off. Install the updated JAR on clients for this protection; older clients retain vanilla rendering. Stored prefixes/tags and chat output are unchanged. SERVER HEALTH now has its own footer heading, with TPS/MSPT below it.

See [personal command help and exact message styling scope](COMMAND_HELP.md) for `/crime help`, permission filtering and detailed unreadable-item diagnostics.

While `/afk` status is active, the tab list shows a bold cyan `[AFK]` badge instead of the selected tag. Prefix and account name remain visible. Returning restores the selected tag if still authorised; selection is never overwritten. The normal one-second refresh and vanish visibility rules apply. This follows manual AFK status, not the separate idle-kick timer.

`/top` includes leaf canopies and water surfaces. It lands above leaves or inside the top water block, with collision, border, build-height and hazard checks. Other teleport commands retain their existing dry, solid-footing requirement.

Offline inventories containing missing mod items or invalid item components open read-only. Barrier markers show the saved item ID; the original unreadable NBT is retained, and editing is disabled across all pages of that inspected section. Restore the owning mod or repair its component compatibility before editing. Opening this view does not modify player data.

Staff confirmations now use a shared emerald heading and coloured status text. `/god` reports `CRIME » God mode ENABLED/DISABLED for <account>.` `/lag` separates health, estimated TPS capacity, average/p95 tick time, memory and dimension activity into labelled lines. Its profiling button uses the existing `lag.profile` permission, in addition to `lag`.

The tab list combines current LuckPerms prefixes and selected authorised tags with account names, plus branding, a viewer-specific online count, ping and server health. The footer's SERVER HEALTH line includes estimated TPS and average MSPT (milliseconds per tick); 50 MSPT is the full 20-TPS tick budget. Ping is on a separate line to keep the footer readable. Configure `[tablist] enabled`, `serverName`, `subtitle` and `footer` in the common TOML; changes refresh within a second after reload. Vanished players are omitted from unauthorised viewers' counts as well as their entries.

Tab ordering uses the highest explicit LuckPerms weight among currently inherited groups, falling back to the highest prefix priority only when no inherited group has an explicit weight. Higher numbers appear first; equal values use vanilla ordering. For example, `lp group admin setweight 80` places admins above a staff group weighted 60. Current-context changes are checked each second. Sorting requires the updated mod on clients; names/header/footer work through standard Minecraft packets. No scoreboard teams are created or reassigned.

Older saved player data is converted on world startup by default, so a player does not need to join this server before supported `/tpoffline`, offline inventory or ender-chest access. Original bytes are backed up under `<world>/crimeserveressentials/playerdata-backups`. Corrupt/newer/oversized saves and conversions that alter protected mod fields remain untouched with a warning. Disable using `[essentials] migratePlayerDataOnStartup=false`. Names can come from `usercache.json`, NeoForge `usernamecache.json`, or saved name metadata; missing or ambiguous identities require UUIDs. This does not create absent mod data or historical logout records.

## Feed through LuckPerms

Set a group's cooldown in seconds using LuckPerms metadata. Inherited metadata and the player's current context are read on each use, so changes apply immediately:

```text
lp group donor permission set crimeserveressentials.feed true
lp group donor meta set feed-cooldown-seconds 600
lp group vip meta set feed-cooldown-seconds 300
lp group staff permission set crimeserveressentials.feed true
lp group staff permission set crimeserveressentials.feed.cooldown.bypass true
lp group staff permission set crimeserveressentials.feed.others true
```

Allowed values are integers from 0 to 604800; zero disables the cooldown. Invalid metadata rejects the command with a configuration error. When no metadata is present, `[essentials] feedCooldownSeconds` supplies the default (300 seconds); `/cse reload` applies changes. The timestamp belongs to the command issuer, including feeding somebody else, and survives normal reconnects/restarts. Staff bypass still requires the base permission; `feed.others` controls feeding another player. Console/RCON have no player cooldown.

Grant `crimeserveressentials.heal` and `crimeserveressentials.near` only to staff/admin groups. Group names are configured in LuckPerms, not hardcoded. `/heal` additionally uses `heal.others` for another player. Neither command has a cooldown. No `/help` command is added.

## Timed freezes

```text
/freeze 5m Ashley1
/freeze 5m Ashley1 Staff investigation
/unfreeze Ashley1
```

Durations use `s`, `m`, `h` or `d`, from one second to 365 days. The target-first form `/freeze Ashley1 5m [reason]` also works. Applying another timer replaces the previous deadline. `/freeze [player]` still toggles an indefinite freeze; `/unfreeze [player]` explicitly releases it.

All forms use `crimeserveressentials.freeze`, plus `crimeserveressentials.freeze.others` for another player; there is no extra timed permission or staff cooldown. `freeze.exempt` protects online targets. Permissions are checked on execution and during enforcement. Freeze ends early when the target logs out, the issuing staff member leaves or loses permission, or the server stops. These are session controls, not persistent login restrictions.

Freeze blocks movement and inventory/action packets, including creative inventory changes and item drops, book/sign edits, trade selection, renaming and item picking. Packet checks run on the server thread; releasing the freeze restores normal packet handling.

Application, manual release and automatic timer expiry are retained in moderation history. Timed mute expiry is also recorded once when detected; an offline player's expired mute is recorded when they next log in. Original punishment reasons remain in history. `[essentials] restrictionExpiryNotices` controls expiry messages to the target and online issuer; default true. Issuer notifications respect vanish visibility and current staff permissions.

## Player dossier

`/dossier [player-or-UUID]` and `/punishments [player-or-UUID]` open the staff dossier. Existing `/warnings <player> gui` remains available. Both `crimeserveressentials.warnings` and `crimeserveressentials.warnings.gui` are required, with the matching 0.6.2 client JAR. `/warnings <player> [page]` remains available as a chat history command.

Use Type to select historical punishments, current restrictions, staff notes or an individual punishment category. Current restrictions use the actual UUID ban list, enabled mute state and live freezes, rather than inferring state from old history. Offline IP bans and third-party restrictions are outside this view. Search, pagination and periodic refresh apply to the selected section.

`/staffnote <player-or-UUID> <note>` adds a separate persistent staff note, requiring `dossier.notes` and `dossier.notes.add` under the normal permission prefix. Reading notes in the dossier additionally requires `dossier.notes`. Notes retain staff identity/time, accept up to 256 characters and keep the newest 1000 entries per player. They are separate from punishment history and do not apply restrictions.

The Audit button requests seven days of the selected UUID's activity across all dimensions; the Snapshots button opens that UUID's snapshot list. Results arrive in chat. These require `audit.lookup` and `snapshots.view` respectively, and retain all existing recovery permissions and confirmations. Close the screen to read and use the results.

Sessions remain viewer-scoped, expire after ten minutes and rate-limit requests. Every request checks current permissions; note visibility is checked separately on each response. Only the server supplies records.

## Staff-note corrections and withdrawal

```text
/staffnote list Ashley1
/staffnote history Ashley1 <note-id> [page]
/staffnote correct Ashley1 <note-id> "Evidence review" Corrected note text
/staffnote withdraw Ashley1 <note-id> Allegation disproven after review
```

Copy the complete UUID from the note list. Each list entry has a clickable History link. In the dossier's Notes section, corrected and withdrawn entries carry explicit status labels; hovering shows the note ID and clicking sends the original and revision history to chat. Close the dossier to read it. Search includes the original text, current text, status and revision text/reasons/staff.

Reading lists/history requires `crimeserveressentials.dossier.notes`. Correcting additionally requires `crimeserveressentials.dossier.notes.correct`; withdrawing additionally requires `crimeserveressentials.dossier.notes.withdraw`. Neither edit permission grants note creation, which still uses `dossier.notes.add`. Every command rechecks permission and module enablement during execution, including commands parsed before revocation. Console/RCON use the same commands.

Corrections require a replacement and reason, each 1–256 characters. Quote a correction reason containing spaces; replacement text consumes the remaining command. Withdrawal requires a 1–256 character reason. Original text, author name/UUID and timestamp are retained. Each revision records the editor's name/UUID, time, action, reason and replacement text for a correction. History is paginated and displays these details without truncating the text. Withdrawn notes remain visible and cannot be corrected or withdrawn again; add a new linked note if further clarification is needed.

Each note permits up to 100 corrections and one terminal withdrawal. Reaching the correction limit never deletes existing history. The existing newest-1000-notes-per-player retention applies to whole notes with their revision history. Existing notes receive stable IDs on first access. `/staffnote <player> <text>` remains supported; explicit `/staffnote add <player> <text>` can be used for player names matching subcommands.

## Combined health checks

`/cse doctor` (also `/csessentials doctor`) requires `crimeserveressentials.doctor`. It reports audit and snapshot storage/failures/queues, snapshot capture timing, database sizes including WAL/SHM, world-volume free space and dependencies. `crimeserveressentials.doctor.alerts` separately receives private alerts. Checks run every 30 seconds; ongoing alerts are throttled to five minutes. See [settings, alert semantics and upgrade checklist](UPGRADING.md).

## Verification

The original 0.5.3 regression suite passed 180 tests with four integration checks skipped. Coverage includes current-context LuckPerms metadata changes, feed persistence and staff bypass, duration-first freeze parsing, replacement timers, permission revocation, one-time mute/freeze expiry history, and history session ownership, search/filter/pagination and permission loss.

The 0.5.4 run on 9 October 2026 passed 207 regression tests with one skipped and 49 real multiplayer/audit stages. The connected history screen received records, searched reasons, filtered warning entries and changed pages successfully. See [current verification results and limits](VERIFICATION.md). The isolated integration set does not cover every production mod's custom interaction.

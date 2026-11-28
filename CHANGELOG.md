# Changelog

## Unreleased

## 0.7.17

- Add `/back` with permission-filtered help, LuckPerms command authority and utility-module gating.
- Persist one return location per UUID, recording successful native teleport origins and completed deaths, including dimension and facing direction. Successful returns swap locations.
- Reuse destination safety checks; keep history on failed/cancelled returns and reject frozen/dead players. Ignore nested duplicate captures, no-op teleports and cancelled deaths.

## 0.7.16

- Add a configurable two-line Multiplayer server-list MOTD with standard and hex colours, formatting, and `/cse reload` support under `[serverlist]` in the common server config.
- Enable the branded default MOTD; disabling it restores the native server.properties MOTD. Invalid reloads retain the last applied text. Preserve native player counts, vanish filtering, icon, version and secure-chat metadata.

## 0.7.15
- Synchronize KubeJS assets directly into client folders during the connection's configuration phase, using paged SHA-256 manifests and bounded changed-file transfers over CSE's network channel.
- Verify and stage files before applying, retain originals, journal interrupted applies, and remove only this server's previously managed unedited files. Preserve unrelated client assets.
- Automatically reload resources only after asset contents/removals change, and complete the join only after reload succeeds. Unchanged joins and unchanged joins after a client restart transfer no file contents and trigger no CSE reload.
- Add path/link checks, bounded sessions/workers, stalled-transfer timeouts and a persistent server identity. Servers using asset sync require the new CSE client; existing gameplay payload versions remain unchanged.

## 0.7.14
- Add plot production licences: a current plot-team owner or member can supply the required LuckPerms permission, including offline users, without machine ownership data.
- Gate AE2 19.2.18's actual Inscriber processing and completion for the four circuit presses; denied recipes preserve contents and pause before energy/input consumption or output creation.
- Add reloadable JSON licence rules, ordinary whole-machine tick and right-click item adapters, administrator diagnostics and a public processing API with complete multiblock footprint checks.
- Keep CPlots independent: only CSE reads its canonical leases/team data. No new dependencies or source changes are added to CPlots.

## 0.7.13 - 24 October 2026

- Audit custom workspace mods and 215 server-reference JARs, including historical versions, for private command authorization and hidden command parsers.
- Expose LuckPerms and WorldEdit's native command metadata while retaining their original executors/tokenizers. Native shorthand aliases share canonical subcommand authority; separate root aliases retain independent grants.
- Derive only the native LuckPerms permissions authorized by a branch grant, scoped to current contexts and removed on revocation. Preserve explicit native denials by excluding owned transient grants when resolving those denials. Release owned grants before LuckPerms shuts down.
- Adapt CPlots' command-only administrator checks without changing creative mode, packet checks or team/gameplay protections.
- Gate native consumers before NeoForge command events, preserve initiating-player provenance through those handlers, and authorize/filter native server-backed suggestions with correct input offsets.

## 0.7.12 - 23 October 2026

- Allow registered literal subcommands independently with `crimeserveressentials.command.<root>.<subcommand>`, including nested branches, without a parent/root grant. Existing root and mod-bundle grants remain valid.
- Resolve the most specific LuckPerms command decision before parent grants and mod bundles. Keep arguments as arguments, and recheck redirect targets, nested commands, cached functions and scheduled-player provenance.
- Filter tab suggestions, executable ancestor markers and help by the permitted branch, including CalemiCrime's shared `/crime` root. Publish subcommand nodes to LuckPerms suggestions and refresh the client tree when branch grants change.

## 0.7.11 - 23 October 2026

- Update the optional FTB Quests integration to 2101.1.37's boolean reward API, fixing NoSuchMethodError during command reward claims and login auto-completion.
- Preserve FTB's pre-claim cancellation hook alongside queued command reservations, deferred bookkeeping, permission checks and duplicate-delivery protection.
- Update tag rewards to acknowledge their persisted grant and require FTB Quests 2101.1.37 or later within 2101.1.x when installed. Run reward integration tests against .37.

## 0.7.10 — 22 October 2026

- Extend only the server configuration-to-play closed-listener handover deadline to 60 seconds. Preserve native gameplay listener timeouts and keepalive behavior. Add transformed Minecraft tests for the exact 60-second boundary, unchanged game listener behavior and active configuration listeners.

## 0.7.9 — 22 October 2026

- Persist initiating player UUIDs on scheduled functions and function tags, including save/reload and nested queues. Recheck current command grants when they execute.
- Scope native command authority to each queued command so FTB rewards cannot inherit unrelated authority from their trigger.
- Preserve native command-block authority through `execute as` and functions without raising the source's permission level or granting selected players commands.
- Reserve FTB command reward claims while queued and defer claim bookkeeping, repeatable-quest resets and success notifications until execution. Commands rejected before execution remain claimable. Retain claims after execution begins, including partial failures, to prevent duplicate delivery; report failures without a success notification.
- Allow CSE command rewards at native permission level 2 or higher to use command permissions through their own source. Keep normal player checks, passive features, tag ownership, exemptions and bypass permissions unchanged.

## 0.7.8

- Allow native level-2 command blocks and command-block minecarts to invoke FTB `change_progress` without enabling other editor commands or weakening player/source-provenance checks. Preserve selectors and native progress handling.
- Restore administrator-configured FTB Quests command rewards through an optional source-specific adapter. Preserve native reward permission levels, player identity, silent output and Minecraft command queues; expire authority after completion/failure. Keep ordinary player commands, OP restrictions, feature protections and revocation checks intact.

- Fix client login command-tree merging by restricting the server permission index to server-player sources before accessing server state. Preserve local command predicates, server default-deny visibility/execution, OP restrictions, nested command checks and live revocation.
- Fix CEconomy 1.0.23 trading-post class loading by allowing the relocated legacy event hooks to be absent and auditing the new ordinary trade service. Preserve pre-commit prices/items and record only successful trades, retaining nested transaction context and legacy compatibility.
- Discard late audit preview responses after cancellation, scoped to the issuing staff member and preview type. Fresh requests remain usable; already-confirmed purges continue normally.
- Persist audit event sequence numbers through failed-write replay so equal-timestamp history and rollback chains keep their original order. Read older journals and databases without discarding evidence.
- Drain startup audit journals serially within the payload budget, supporting all 128 pending files without overflowing the database task queue.
- Track delivered nameplates per viewer and refresh after visibility changes or reconnects, including prefix removal and AFK changes made while hidden.
- Make UUID/IP ban and unban edits atomic on disk and restore their prior in-memory state on persistence failure. Record history, update IP subjects and disconnect targets only after a successful save.
- Block creative inventory changes/drops and the remaining inventory-action packets while frozen, retaining disclaimer protection and normal packet-thread dispatch.
- Rebuild command visibility indexes after branch moves, shared-node changes and other structural edits; resend client trees even when allowed root names are unchanged. Scope recursive command-tree/help traversal to avoid repeated full-tree validation.
- Preserve all conflicting saved slot entries and force offline inventories read-only when duplicate slots are present. Filter `/invsee` completion through the viewer's vanish visibility.
- Stage `/spawnmob` initialization spawns and generated passengers, include them in the entity limit, and remove the full batch on validation or addition failure. Prevent natural zombie initialization from taking over existing chickens; explicit passenger stacks remain available.
- Cache command ownership with live structural validation, including deep branches, redirect dependencies and replaced callbacks. Player permission decisions remain live. Correct the installation JAR version in the README.
- Add Essentials-style `/spawnmob` with amounts, online player targets across dimensions, registry-based vanilla/modded entity IDs, common mob data and passenger stacks. Include Tab completion, permission-filtered help and LuckPerms permission suggestions.
- Limit requested entities per invocation with `[essentials] spawnMobLimit` (default 100, including passengers). Reject invalid data, obstructed/out-of-bounds locations and unavailable types; honour NeoForge mob initialization and entity-join cancellation.

## 0.7.5 — 19 October 2026

- Add `crimeserveressentials.command.<modid>.*` bundles based on loaded command code ownership, covering a mod's separate roots and redirect aliases. Use the same decisions for execution, native authority, help, command-tree visibility and live refresh.
- Keep resolved root denials authoritative; shared/unidentified executable roots require individual grants. Discover ownership from module/package metadata and isolated mod loaders, without caching player permission results.
- Publish loaded command bundles for LuckPerms suggestions. Let the LuckPerms bundle supply its existing transient native bridge, and add an optional WorldEdit actor adapter for authorized commands and bundled tools without permanent native grants.

## 0.7.4 — 19 October 2026

- Make the disclaimer scrollbar respond to dragging and track clicks, with a wider thumb and grab area. Clamp dragging outside the track and release capture on mouse release or screen resize.
- Enable acknowledgement when scrolling reaches the end through the scrollbar, wheel or keyboard; retain both confirmation requirements before accepting.

## 0.7.3 — 19 October 2026

- Make root grants supply native command-source permission levels and CSE command permissions, including targeting/subcommands. Keep module/gameplay checks, individual tag unlocks, styles, exemptions, bypasses and passive visibility/alert permissions separate.
- Evaluate command-tree/help requirements under the same authority as execution, retaining player identity and the nested-command allowlist without changing OP status.
- Bridge LuckPerms command roots to a contextual transient native grant; remove owned grants on revocation, missing context, logout and shutdown without saving user/group grants. Mods with private authorization systems outside standard NeoForge checks still require adapters.

## 0.7.2 — 19 October 2026

- Register all feature permissions, including every exemption and bypass, with NeoForge so LuckPerms can suggest them before they are used.
- Include the actual command roots and loaded tag IDs in the startup permission catalog. Registration defaults to false and never grants a node to any player or group.

## 0.7.1 — 19 October 2026

- Require an additional `crimeserveressentials.command.<root>` LuckPerms grant for every player command, including vanilla and other mods' commands. Preserve existing native/feature checks and non-player server automation.
- Filter the command tree and help listings, refresh root grants live, and recheck nested commands, redirect aliases and cached function execution while retaining the initiating player's authority.

- Hide tags from the selector, search results and totals until the player's matching LuckPerms tag permission is granted. Open screens refresh grants and revocations within two seconds.

## 0.7.0 — 18 October 2026

- Add 40 milestone tags to the original 18: three playtime milestones, deaths, bag purchases, player kills, S2 participation and three selling tiers for each of 11 drugs/alcohol categories.
- Add persistent real online time, imported once from vanilla playtime and measured by a monotonic clock thereafter.
- Add an optional FTB tag reward that saves pending LuckPerms grants and retries failures, without exposing a grant command or giving players permission-management access.
- Include a quest/config overlay preserving quest/task IDs and non-tag rewards, replacing old DeluxeTags grants and explicitly accepting all cannabis strain/grade components in selling tasks.


## 0.6.8 — 18 October 2026

- Make `/help` and `/?` open a clickable mod index. `/help <mod> [page]` lists that mod's permitted commands, with a Mods button to return to the index. `/help 2` pages through mods rather than the global command list.
- Discover command ownership from loaded module/package metadata, including separately registered WorldEdit roots and aliases. Keep Minecraft and unknown-owner commands in their own groups; only groups with available commands appear in listings and completion.
- Preserve live permission checks, scoped and global search, command pagination and `/crime help` categories. Verify the actual WorldEdit 7.3.8 command tree in an isolated server.

## 0.6.7 — 18 October 2026

- Allow single-recipient `/msg`, `/tell` and `/w` messages to the executing player, fixing the "Choose another player" failure when FTB Quests command rewards use `@p` at that player's position. Self messages deliver once and preserve existing `/reply` targets; multi-recipient batches still skip the sender.
- Retain player permissions, selector permissions, mute, incoming-message toggles and the shared private-message cooldown.
- Correct command-help package ownership discovery to use the installed SecureJar module descriptor API.

## 0.6.6 — 18 October 2026

- Replace vanilla `/help` and `/?` with an Essentials-style paginated, searchable command guide. `/help csessentials [page]` lists the mod's permitted commands; `/crime help` retains category browsing.
- Filter listings, searches, counts and completions using live contextual LuckPerms permissions, enabled modules and registered command requirements. Restricted CSE branches require their individual nodes; vanilla and other mods use their command-tree requirements.
- Complete the command catalog with portable workstations, aliases, speed/flight forms, snapshot history, recovery/clear confirmations, cancellation and disclaimer responses. Command execution retains its existing permission and safety checks.

## 0.6.5 — 18 October 2026

- Added vanilla target selectors to /msg, /tell and /w, including filtered and multi-player selectors, while retaining named and UUID recipients.
- Allowed command blocks (including command-block minecarts) to send messages under their source display name. Trusted console/RCON sources can also send messages without a player sender. This exception does not grant other CSE command permissions.
- Retained player permission, mute, vanish, ignore and incoming-message checks; selector batches use one player cooldown. Automated messages honour incoming-message toggles and leave player reply targets unchanged.
- Added command-source, selector, positioning, UUID, cooldown, privacy and cleanup regression coverage. Existing 0.6.4 clients remain compatible.

## 0.6.4 — 18 October 2026

- Preserve explicitly commanded flight speeds during spectator mouse-wheel scrolling, including stopped flight and speeds above vanilla's spectator limit.
- Synchronize flight-speed ownership over an optional client channel, releasing it on permission revocation, module disable and session/respawn cleanup. Both server and affected clients need 0.6.4 for the fix.
- Keep normal spectator speed adjustment and spectator-menu navigation available when applicable; add regression checks for synchronization, cleanup and real client scroll handling.

## 0.6.3 — 17 October 2026

- Fixed oωo/Accessories login disconnections on NeoForge 21.1.262 by resolving sided codecs after normal network-registry validation, without depending on a return ordinal. The optional bridge applies on client and server and leaves other codecs unchanged.
- Added regression coverage for both packet directions, real oωo codec round trips, ordinary codecs and rejected setup/direction cases.
- Corrected full-pack QA to use the installed production server and packaged release JAR. Full-pack UI clients exclude server-only delivery/permissions mods and use normal GameTest/protocol settings; startup asserts Create registration and records mod hashes.
- Added the Create/Registrate startup workaround (`maxThreads = 1` in server/client `config/fml.toml`) and full Create item/block fingerprint comparison to catch inconsistent parallel registrations.

## 0.6.2 — 17 October 2026

- Audit memory/record admission now removes all staged legs of a rejected transaction, with bounded metadata evidence for the failure.
- SQL write failures retry three times on the database worker with stable batch identities. A bounded checksummed journal preserves failed batches for restart replay; commit markers prevent duplicate insertion after an uncertain commit or interrupted cleanup.
- Added separately permissioned quarantine list/all, export and attributed acknowledgement commands. Raw evidence is retained after acknowledgement; exports include metadata, original binary payload when available, and a SHA-256 digest.
- Added current CEconomy 1.0.15 integration coverage, sustained audit-load checks and an isolated abrupt-crash/restart fixture. Versioned the release so the shared JAR, ZIP and checksums identify one build.

- Snapshot cancellation and reload now stop confirmed restores/copies waiting for their safety backup, and discard late preview responses.
- Malformed audit transactions are quarantined without discarding unrelated valid records from the same tick. Raw UTF-16 recovery evidence preserves malformed strings within explicit size limits.
- Added an estimated pending audit memory budget, shared by tick staging and queued writes, with status/doctor pressure reporting.
- Aligned development and integration LuckPerms at 5.4.150, reject missing explicit integration JARs, and added a repeatable two-client dossier/vanish/inventory-recovery verification command.

## 0.6.1 — 15 October 2026

- Added stable staff-note IDs, paginated lists and full original/revision history.
- Added separately permissioned correction and withdrawal commands with mandatory reasons and attributed, append-only revisions. Original note text, author and time remain intact.
- Dossier notes show corrected/withdrawn status and open history in chat when clicked. Updated staff clients are required for the new dossier payload.


## 0.6.0 — 15 October 2026

- Updated the NeoForge development dependency and required server minimum to 21.1.262.
- Added `/dossier` and expanded `/punishments` with authoritative current restrictions, separately permissioned staff notes, and audit/snapshot links. Added `/staffnote`; retained searchable, paginated punishment history.
- Added optional `before_death` and durable `before_clearinventory` inventory snapshots. Death capture has a per-player cooldown; clear safety backups bypass that cooldown. Failed backups and stale confirmations cancel inventory clears.
- Added `/cse doctor` and `/csessentials doctor` with protection storage health, queues, capture timing, disk usage and dependency status. Added private health alerts with five-minute throttling.
- Added the `/cse` alias for the administration root, retaining `/csessentials reload`.
- Added a packaged upgrade guide, configuration and permission reference. Updated the dossier protocol; staff clients must use the matching JAR.

Existing features and older verification results are documented in README.md and docs/. This release adds no player reports, staff chat or chat-control filters.

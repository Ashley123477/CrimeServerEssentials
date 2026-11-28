# Verification — updated 27 October 2026

This page records current checks first. Earlier release sections are historical evidence for the releases named in their headings.

## 0.7.17 — /back — 27 October 2026

`gradlew.bat build` passed: **566 tests passed, 48 skipped**, zero failures/errors, across 90 suites (614 total). All ten new BackService tests passed, along with the new permission-filtered help check and the existing 17 travel safety probes. Checks cover cross-dimension returns with rotation, location swapping, SavedData reload/per-UUID isolation, obstructed/cancelled/missing-dimension/nonfinite returns, history retention, successful/native nested teleport capture, no-ops, death-location recording, native cancelled-death exclusion, dead/frozen players and execution-time permission/module revocation. The native integration checks use transformed Minecraft classes with mocked worlds/connections; this release did not run a connected multiplayer playtest.

The build published `crimeserveressentials-0.7.17.jar` to `../LATEST BUILT JARS`, with an identical review copy in `dist/`. ZIP CRC, release metadata, mixin registration, all 319 compiled main classes and absence of bundled Minecraft/NeoForge/QA classes were verified. Optional native-mod integrations and existing environment-dependent checks account for the skips. Evidence: [release results and skipped checks](../verification/release-0.7.17/results.json) and archived JUnit XML in that directory. The live server was not modified. See [/back usage and limitations](BACK.md).

## 0.7.16 — Multiplayer server-list MOTD — 26 October 2026

`gradlew.bat build` passed: **555 tests passed, 48 skipped**, zero failures/errors, across 89 suites (603 total). The four new MOTD tests all passed. They exercise the transformed native `MinecraftServer.buildServerStatus` method, formatted line separation, preserved player/icon/version/secure-chat metadata, disabled fallback, defaults for existing configs, prepared reloads, status invalidation and invalid-input retention. Optional native-mod integrations and the existing environment-dependent checks were skipped in this standard build; the earlier full integration evidence below remains specific to 0.7.15.

The published JAR and `dist/crimeserveressentials-0.7.16.jar` match. ZIP CRC, version metadata, all 316 compiled main classes and absence of bundled Minecraft/NeoForge/QA classes were verified. Evidence: [release results and skipped checks](../verification/release-0.7.16/results.json) and archived JUnit XML in that directory. This release did not run a rendered Multiplayer-screen check or change the live server. See [configuration and use](SERVER_LIST.md).

## 0.7.15 — Direct KubeJS asset sync — 25 October 2026

The full integration suite passed **597 tests with two skips** (599 total), zero failures/errors, across 88 suites. The existing dedicated-startup AFK check is skipped, and the symlink creation test is skipped when the Windows account cannot create links. A separate Windows junction probe passed with a test junction confined to the verification folder; the redirected asset path was rejected and the junction was removed afterward. New tests cover manifest/codec bounds, path containment, changed-file selection, unchanged adoption, owned removals versus local edits, other server ownership, chunked/empty files, invalid hashes/offsets/replays, cancelled downloads/applies, backups, rollback, interrupted rollback recovery, corrupt state and abandoned staging cleanup. Existing permission, licence, help, quest, audit and utility tests pass.

The real multiplayer fixture used KubeJS 2101.7.2-build.377 and Rhino 2101.2.7-build.85 on the dedicated server and client. It completed five joins: the first transferred 100120 file-content bytes and reloaded once; an unchanged reconnect transferred zero bytes and reloaded zero times; a server update transferred only 38 changed/new bytes, deleted the removed managed file and reloaded once; another unchanged reconnect transferred zero bytes and reloaded zero times. A fresh Minecraft client process then loaded its persistent files during startup and joined with zero transferred file bytes and zero extra reloads.

The client verified disk contents and the actual loaded KubeJS resource contents, a newly introduced namespace, the removed resource's absence, translated text, a decoded PNG, a 100019-byte chunked binary resource and an unrelated local file that survived every sync. Server logs place configuration completion before gameplay login. QA used separate folders under `verification/asset-sync`; production asset folders, worlds and the user's running modpack instance were not changed.

Evidence: [release metadata](../verification/release-0.7.15/results.json), [client joins](../verification/asset-sync/client-results.json), [fresh client launch](../verification/asset-sync/client-resume-results.json), [server outcomes](../verification/asset-sync/server-results.json), archived JUnit XML and repeatable fixture sources/Gradle initializer. The review artifact is `dist/crimeserveressentials-0.7.15.jar`; the verification script checks CRC, version metadata, every compiled main class and absence of bundled native-mod/QA classes. Installation, persistence, limits and recovery are documented in [direct KubeJS asset sync](KUBEJS_ASSET_SYNC.md).

## 0.7.14 — Plot production licences — 25 October 2026

The complete integration suite passed **578 tests with one existing skip** (579 total), zero failures/errors, across 86 suites. New tests cover configurable licence policies, owner/member eligibility, revocation and membership removal, per-plot caching, multiblock footprint boundaries, output rules, strict reload validation, asynchronous offline-user loading, static-context parity, stale-user reload, load bounds/backoff/cleanup, whole-machine filtering and all four right-click interaction routes. Existing command, help, quest, audit and utility regressions pass. The existing skipped AFK check requires dedicated startup.

The isolated native server loaded AE2 19.2.18, CPlots 1.0.30, CEconomy 1.0.23, GuideME 21.1.20 and LuckPerms 5.4.150. It used real CPlots protector/rent-acceptor blocks and canonical leases, plus offline owner/member accounts. Restricted Inscriber completion paused without consuming ingredients, output or stored processing energy, then completed after an offline member's saved permission was reloaded. Revocation paused before output creation, an offline owner supplied eligibility, removing a member removed eligibility, and an ordinary furnace paused/resumed through the generic tick hook. Wilderness, dimension and multiblock-boundary checks passed; machine NBT contained no added CSE ownership/licence data and an unrestricted dust recipe remained allowed.

A second isolated server ran with CPlots, CEconomy and AE2 absent. CSE started successfully and a configured restricted furnace remained paused when plot ownership was unavailable. This verifies that the adapter does not introduce a reverse dependency into CPlots or a mandatory native-mod dependency into CSE. Neither fixture modifies production worlds, quest/shop definitions or CPlots sources.

Evidence: [licence outcomes](../verification/licences/server-results.json), [optional-mod absence outcomes](../verification/licences/absence-results.json), [release metadata and test totals](../verification/release-0.7.14/results.json), and archived JUnit XML alongside the release metadata. Native fixture sources, logs and repeatable Gradle initializers are under `verification/licences`.

The review JAR is `dist/crimeserveressentials-0.7.14.jar`: CRC validation passed and all 288 compiled main classes match the archive. AE2, GuideME, CPlots, CEconomy, LuckPerms, FTB, WorldEdit and QA classes are not bundled. The build does not publish to or clean the shared release directory. Configuration, permission grants and addon/multiblock limitations are documented in [production licences](PRODUCTION_LICENCES.md).

## 0.7.13 — Mod command adapters — 24 October 2026

The full integration suite passed **556 tests with one existing skip** (557 total), with zero failures/errors. It uses FTB Quests/Library 2101.1.37, Teams 2101.1.11, Filter System 21.1.4, Architectury 13.0.11, CEconomy 1.0.23, WorldEdit 7.3.8, CPlots 1.0.30 and oωo 0.12.15.5-beta.1. The native LP fixture uses its real isolated 5.4.150 runtime and cached dependencies. The skipped AFK/LuckPerms check still requires dedicated startup.

New tests inspect real LP/WorldEdit metadata and executors, cover offline UUIDs and selectors, shorthand/quoted/mixed-case deny attempts, optional brush arguments before subcommands, derived native leaf permissions, explicit native denials, native-event source replacement, CPlots' real transformed command predicates, and native suggestions with preserved chat-slash offsets and scope cleanup. Existing root/branch/quest/automation regressions pass.

The isolated dedicated-server fixture passed with a synthetic survival non-OP player and real online LuckPerms contexts. Only `command.lp.user.info`, `command.worldedit.version` and `command.cplots.plots.maintenance.status` were granted. Native user info, WorldEdit version and CPlots status ran; LP permission editing and WorldEdit reload were blocked before native command events. Native LP write permission was absent, live revocation and explicit native denials worked, and CPlots' creative/packet authority remained unchanged. WorldEdit's online-player snapshot is initialized for the synthetic actor; this does not exercise a connected graphical client or production world editing. The fixture shuts down cleanly and does not modify the live server.

The [mod audit](MOD_COMMAND_ADAPTERS.md) covers custom workspace sources, KubeJS reference scripts and 215 reference JARs containing historical versions. Machine-readable [inventory](../verification/mod-adapters/command-audit.json), [native server results](../verification/mod-adapters/server-results.json), [release metadata](../verification/release-0.7.13/results.json) and archived JUnit XML retain the evidence.

The review artifact is `dist/crimeserveressentials-0.7.13.jar`. Its ZIP CRC check passed, metadata declares 0.7.13 and all 266 compiled main classes match. No FTB, LP, WorldEdit, CPlots or QA classes are bundled. This build does not publish to or clean the shared release directory.

## 0.7.12 — Independent subcommand grants — 23 October 2026

The complete integration suite passed **547 tests with one existing skip** (548 total), with zero failures/errors. It ran against FTB Quests 2101.1.37, FTB Library 2101.1.37, FTB Teams 2101.1.11, FTB Filter System 21.1.4, Architectury 13.0.11, CEconomy 1.0.23, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8. The skipped AFK/LuckPerms test requires dedicated-server startup.

New transformed Minecraft regressions verify branch-only execution, blocked ancestor callbacks and siblings even for OPs, nested literal grants, literals after arguments, child denials overriding roots/bundles, current permission checks on cached commands, separate alias/redirect/nested-command authority, client executable markers and live refresh, scoped CSE/NeoForge authority, protected features and help under the shared `/crime` root. Scheduled-function tests now cover both root grants and independent `schedule.function` grants across save/reload, with live initiating-player checks. The CalemiCrime-style fixture includes `/crime unstuck`, `/crime unstuck cancel` and an administrative reload sibling.

Build and verification commands:

```powershell
.\gradlew.bat check jar --offline --console=plain -I verification/release-0.7.12/verification.init.gradle '-PauditIntegrationJar=.tools/ceconomy-1.0.23.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar' '-PworldEditIntegrationJar=.tools/release-0.6.2-pack/worldedit-mod-7.3.8.jar'
python verification/release-0.7.12/verify_artifact.py
```

The review build is `dist/crimeserveressentials-0.7.12.jar`; this verification does not publish to or clean the shared release directory. Its ZIP CRC check passed, all 260 compiled main classes match the JAR, metadata declares 0.7.12, and FTB classes are not bundled. [Archived test reports and release metadata](../verification/release-0.7.12/results.json) include the SHA-256 digest. These are local integration checks; the live server was not modified or exercised.

## 0.7.10 — Configuration handover deadline — 22 October 2026

The complete suite passed **526 tests with one existing skip** (527 total), with zero failures/errors. Three native transformed Minecraft regressions verify that closed configuration listeners remain connected through 59,999 ms and time out at 60,000 ms, game listeners retain their original 15,000 ms boundary, and active configuration listeners stay open.

The mixin modifies only `ServerCommonPacketListenerImpl.checkIfClosed` for `ServerConfigurationPacketListenerImpl` instances. It does not change `keepConnectionAlive`, latency checks, authentication, gameplay timeouts or packet/permission validation. The server-only change is compatible with existing clients. Replace the server JAR and restart. The live AMP server has not been changed or tested by this build.

The published JAR passed ZIP CRC validation, matches its staged JAR and every compiled main class. [Archived reports and release metadata](../verification/release-0.7.10/results.json) include all JUnit XML and the SHA-256 digest.

## 0.7.9 — Quest, command-block and scheduled-function authority — 22 October 2026

The final full `build` passed **523 tests with one existing skipped** (524 total), with zero failures/errors. It ran against CEconomy 1.0.23, FTB Quests 2101.1.36, FTB Library 2101.1.37, FTB Teams 2101.1.11, FTB Filter System 21.1.4, Architectury 13.0.11, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8. The skipped AFK/LuckPerms case requires dedicated-server startup.

All **51 permission/reward regressions** passed. The expanded cases exercise real native scheduling/function/execute queues, function and function-tag timer serialization, live grants after reload, timers joining an existing command-block queue, trigger-authority isolation, native command-block permission levels after entity replacement, and ordinary-player default-deny checks. Real transformed FTB TeamData claim records and repeatable counters are checked with mocked quest/player state. Queued reservations reject duplicate claims; denied commands preserve claims and repeatable state; partial/custom execution retains claims and suppresses misleading success notifications. An executed reward remains recorded even if its command locks or blocks the team before deferred bookkeeping.

An additional run with the optional integrations absent passed **32 common tests**, with the expected **19 FTB-only cases skipped**, and no failures/errors. Optional FTB mixins remain optional.

The build published `crimeserveressentials-0.7.9.jar` to `LATEST BUILT JARS`. Its SHA-256 is `c886dd63b9a979ff8daa3b3fa92cef301f1126fbdc1302df3313c33b3f0dc388`; all **257** compiled CSE main classes match the published JAR byte for byte. [Archived reports and release metadata](../verification/release-0.7.9/results.json) record the exact checks.

These are transformed-code and native-queue integration tests with mocked server/player/quest state, not a connected multiplayer playtest. Replace the server JAR and restart. Old timers have no recoverable initiating UUID and should be reviewed/recreated if player-created. Previously consumed rewards are not reset. Commands rejected before execution can be retried; errors after execution begins retain the claim to avoid duplicate effects and require administrator review. No ordinary-player, protected-feature or persistent permission grants are added.

Reproduce with the same full-suite command shown in the 0.7.8 section below, replacing `test` with `build` to also publish the checked JAR.

## 0.7.8 — FTB Quests command rewards and queued authority — 22 October 2026

The complete regression suite passed **496 tests with one skipped** (497 total), with zero failures/errors, against FTB Quests 2101.1.36, FTB Library 2101.1.37, FTB Teams 2101.1.11, FTB Filter System 21.1.4 and Architectury 13.0.11, plus the existing CEconomy 1.0.23, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8 integrations. The existing skipped AFK/LuckPerms case requires dedicated-server startup.

All 24 new reward/command-block regressions executed. They cover native levels 0/1/2/4 without automatic elevation; namespaced teleport roots; ordinary OP/default-deny execution and live grant/revocation; unchanged player identity/position/rotation; nested queues; source-entity replacement and expired-source provenance; cached function execution; rejected/exceptional dispatch cleanup; thread isolation; native gameplay predicates; protected features and output forwarding. Command-block sources retain native levels, and player-originated source replacement cannot evade the normal gate.

The real transformed `CommandReward.claim` implementation runs with silent both false and true. Each mode is checked directly and from a command-block `/ftbquests change_progress` dispatcher fixture. The latter queues the reward inside Minecraft's actual enclosing command queue and verifies that it executes after the trigger returns, then loses its ticket when the queue closes. Reward-native level 2, player identity and silent feedback behavior are retained, while subsequent ordinary player commands remain denied.

The real transformed `FTBQuestsCommands.register` is also exercised. Its `change_progress` predicate accepts level-2 block/minecart sources and parses the supplied keycard-selector command through its final quest-ID argument. Native levels 0/1, arbitrary mod/console sources, unrelated entities and off-thread automation stay denied. Other editor commands retain their original predicates. Real command registration tests verify that ordinary player execution still needs CSE grants, grant revocation takes effect and source replacement cannot launder a player-initiated command.

FTB quest/team/player state and the command dispatch boundary are mocked in these integration cases; CSE's transformed authorization/queue hooks and Minecraft's command execution queue are real. The command-block fixture models the FTB completion endpoint; it does not exercise FTB's full completion/claim packet validation. Those checks were not modified. A connected live-server quest claim was not performed for this release.

Reproduce the complete suite from the project directory:

```powershell
.\gradlew.bat test --offline --console=plain '-PauditIntegrationJar=.tools/ceconomy-1.0.23.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar' '-PworldEditIntegrationJar=.tools/release-0.6.2-pack/worldedit-mod-7.3.8.jar' '-PftbIntegrationModsDir=.tools/release-0.6.2-pack'
```

Install 0.7.8 on the server and restart. Existing 0.7.7 clients remain compatible. Rewards keep their configured native FTB level; no permanent player command grants, OP changes or protected feature grants are added. See [reward permission rules](COMMAND_PERMISSIONS.md#ftb-quests-command-rewards).

## 0.7.7 — Client login and server permission boundaries — 21 October 2026

The complete regression suite passed **472 tests with one skipped** (473 total), with no failures/errors, against CEconomy 1.0.23, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8. The existing skipped AFK/LuckPerms check requires dedicated-server startup. The focused client-command/server-permission run passed before the full suite.

Seven new regression cases use NeoForge's actual `ClientCommandSourceStack` and transformed `CommandHelper.mergeCommandNode`. Empty client trees merge with the server gate inactive or active, without requesting a server instance. Local command predicates, denied/native-level requirements and redirect mappings remain intact; direct/nested evaluation and failed client predicates do not leak server state.

Server boundary checks merge local commands, then exercise the real transformed server command authorization and execution queue. A locally visible command remains denied on the server without its grant, including for an OP; adding the grant permits execution and revoking it blocks execution again. Permission changes also remain live inside a server tree-evaluation scope. The existing alias, nested/queued command, source replacement, mod-bundle, native permission and WorldEdit checks remain in the full suite.

This covers the exception path in the supplied 0.7.6 disconnect report without a running/rendered multiplayer client. Install 0.7.7 on affected clients and restart the game; changing only the server JAR cannot replace the client's hook. Server permission checks remain enforced, and no permission/configuration migration is required.

## 0.7.6 — CEconomy 1.0.23 compatibility — 21 October 2026

The complete regression suite passed **465 tests with one skipped** (466 total), with no failures/errors, against the pinned local **CEconomy 1.0.23** JAR, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8. The disabled AFK/LuckPerms check still requires dedicated-server startup. The CEconomy JAR SHA-256 is `56556f1fa168a9215877e278bb670d666b88b76eb7f513e172043950bb93823b`.

Before the fix, the existing integration check reproduced the crash report's exact `AuditEconomyTradeMixin` critical injection failure with 1.0.23. All optional audit targets now transform, including the legacy trade helper and the new ordinary trade service. Ten focused checks passed before the full suite: the existing economy target check plus nine compatibility cases covering service transformation, real rejected service calls, detached pre-commit receipts, one success record for each buy/sell direction, item-component and dynamic-price preservation, nested transaction identity, exception/rejection context cleanup, invalid quote handling, inactive audit pass-through, and rejected trades through both legacy entry points.

Successful adapter callbacks use mocked trade operations and post/player state inside transformed CEconomy classes; this run did not execute a live dedicated-server trading-post transaction. Provider/quoted trades are outside the ordinary receipt adapter; currency setter coverage remains in place.

Run the same suite from the project directory:

```powershell
.\gradlew.bat test --offline --console=plain '-PauditIntegrationJar=.tools/ceconomy-1.0.23.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar' '-PworldEditIntegrationJar=.tools/release-0.6.2-pack/worldedit-mod-7.3.8.jar'
```

## Unreleased review fixes — 20 October 2026

The complete regression suite passed **456 tests with one skipped** (457 total), with no failures/errors, using the locally pinned CEconomy 1.0.15, oωo 0.12.15.5-beta.1 and WorldEdit 7.3.8 integration JARs. The remaining disabled AFK permission-provider check requires dedicated server startup.

New checks cover lossless preservation/read-only handling of duplicate offline inventory slots, live vanish filtering in inventory completion, cached command ownership invalidation after deep branch additions/removals and callback replacement, and bounded spawn batches. Spawn tests exercise the transformed `ServerLevel.addEntity` staging hook, generated entities/passengers, collision and join failures, cross-world rejection, existing-entity preservation, caught-limit failures, scope cleanup, failed explicit stacking and zombie initialization without taking over existing chickens.

Twelve additional regressions cover native UUID/IP ban serialization and reload, failed atomic replacement with unchanged original bytes and restored in-memory entries, retry after failure, command history/IP-subject consistency, frozen creative inventory/drop packet handling, server-thread/disclaimer guard behavior, moved/shared command branches, structural client-tree refresh without root-grant changes, and scope cleanup after a recursive tree-copy failure. The native ban-list save hook and entry serializer invoker run in the transformed NeoForge test launcher; injected failures occur in isolated temporary files.

Six further regressions cover equal-timestamp journal replay with reversed UUID ordering and a valid rollback chain, replay after a newer equal-time event has already committed, version 1 journal compatibility, all 128 pending files with queue capacity 100 and a memory budget fitting only one batch, and nameplate delivery for existing/joining viewers. Visibility checks cover prefix updates/removal, AFK changes while hidden, visibility-only refresh, reconnect and suppression of unchanged packets. The focused recovery/reliability/nameplate run also passed before the full suite.

Ten cancellation regressions cover both audit cancel commands while purge previews are pending, a response already queued on the server thread, cancellation of rollback/restore/crash-recovery previews, fresh requests after cancellation with late errors suppressed, isolation between staff members, purge-only cancellation preserving recovery previews, and already-confirmed purges continuing normally. The focused audit command suite passed before the full suite.

Run the same suite from the project directory:

```powershell
.\gradlew.bat test --offline --console=plain '-PauditIntegrationJar=.tools/release-0.6.2-pack/ceconomy-1.0.15.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar' '-PworldEditIntegrationJar=.tools/release-0.6.2-pack/worldedit-mod-7.3.8.jar'
```

This verifies source compilation and the NeoForge regression/integration tests. A connected production client/server session was not run for these changes.

## 0.7.5 mod command bundles

On 19 October 2026, the complete workspace regression suite passed **408 tests with six skipped** (414 total), with no failures/errors, using the optional WorldEdit 7.3.8 integration JAR. New checks cover mod-root ownership, foreign/shared and unclassified branches, real command execution and tree visibility, individual root denials, nested/redirect checks, live revocation, CSE feature separation, mod-bundle suggestions and the LuckPerms transient bridge.

The WorldEdit adapter test exercises its actual transformed NeoForge player class with mocked player/provider/LP cache objects. It verifies bundled tool permissions, root-scoped command authority, revocation and the absence of permanent native WorldEdit grants.

An isolated native NeoForge 21.1.262 server with WorldEdit 7.3.8 and LuckPerms 5.4.150 verified ownership for all **189 WorldEdit roots/aliases**, Minecraft/CSE commands and all six LuckPerms aliases. It confirmed registration of loaded mod-bundle suggestion nodes, actual LP resolution of the literal `command.worldedit.*` bundle node, and that catalog false defaults do not become explicit LP root denials. The server stopped normally after `CSE_MOD_COMMAND_QA_PASSED worldeditRoots=189`. See [the fixture and results](../verification/mod-command-permissions/README.md).

The 0.7.5 JAR and documented ZIP were built. These checks did not connect a production client or perform a full WorldEdit editing session. Other mods' private authorization APIs may still need adapters. Shared or unclassified executable roots require individual grants; CSE tags/styles/exemptions and other protected features remain separate.

## 0.7.4 disclaimer scrollbar

On 19 October 2026, the complete regression suite passed **377 tests with six skipped** (383 total), with no failures/errors. This includes a real permission-service regression showing that `command.afk` alone allows toggling and retaining AFK status, while revocation clears it and idle-kick exemption remains separate.

An isolated rendered Minecraft/NeoForge client also passed the real disclaimer screen's input callbacks at four layout sizes, including a tiny viewport. Checks covered dragging/clamping outside the track, mouse release, track clicks, wrong-button rejection, precise thumb grabbing after wheel scrolling, keyboard scrolling, resize capture cancellation and fitting content. Dragging to the end enabled acknowledgement; acceptance still required both confirmation boxes. Start/end screenshots were visually inspected. See [the repeatable client fixture and results](../verification/disclaimer-scroll/README.md).

The 0.7.4 JAR and documented ZIP were built. The GUI fix requires the client update. This client check did not connect to a server, send acknowledgement packets or rerun the full production modpack; existing server disclaimer regression tests remain part of the complete suite.

## 0.7.3 command authority

On 19 October 2026, the complete regression suite passed **376 tests with six skipped** (382 total), with no failures/errors. New checks cover root-only native command execution with unchanged player identity, separate feature/protection nodes, standard NeoForge boolean permission checks scoped to the acting player, CSE targeting/alias implications, and contextual transient LP authority with revocation/context loss/shutdown cleanup. The tests exercise transformed Minecraft/NeoForge methods and the bridge through mocked LuckPerms API objects.

The 0.7.3 JAR and documented ZIP were built. This run did not exercise a connected production client or real asynchronous LP administration end to end. Mods with private authorization systems outside standard command-source/NeoForge checks still need adapters; explicit native LP denials can override the bridge's derived wildcard. Existing optional fixtures account for the skipped tests.

## 0.7.2 LuckPerms permission discovery

On 19 October 2026, the complete regression suite passed **367 tests with six skipped** (373 total), with no failures/errors. Four new tests verify NeoForge event registration of every exemption/bypass before use, representative style/targeting/administrative nodes, actual command-root and custom-tag names, duplicate-safe registration and false defaults for every published node. Existing command-gate and permission-service tests also passed.

Inspection of the configured LuckPerms NeoForge implementation confirmed that its permission handler imports gathered NeoForge node names into the registry used by permission completion. This run verified the registration bridge and built the 0.7.2 JAR/ZIP; it did not repeat in-game completion on a connected production client. Restart is required to publish the startup catalog.

## 0.7.1 command allowlist and tag visibility

On 19 October 2026, the complete regression suite passed **363 tests with six skipped** (369 total), with no failures/errors. The twelve command-gate tests exercise the transformed Minecraft execution methods, NeoForge command-tree copying, cached function queues, default denial including OP sources, native permission preservation, namespaced/slash roots, redirect aliases, nested commands, source replacement, permission revocation, scope cleanup, console access and live command-tree refresh. Tag tests additionally cover hidden cards, filtered totals/search/pagination and live grants/revocations.

The JAR and documented release ZIP were built as 0.7.1. This run did not repeat connected-client rendering or a live production-modpack trial. Existing optional integration fixtures account for the six skipped tests. The command gate covers Minecraft's server command execution pipeline; client-local commands and mod actions performed outside that pipeline retain their own rules.

## 0.7.0 milestone tags and quest integration

On 18 October 2026, the regression suite passed **349 tests with six skipped** (355 total), with no failures/errors. New tests cover lag-independent online elapsed time, offline exclusion after reconnect, fractional-time retention, bounded stat conversion, saved pending tag grants, invalid permission suffixes and the expanded 58-tag default catalog. Existing optional integration tests account for skips in this run.

`tools/validate_milestones.py` passed: 18 original plus 40 new tags, 33 drug tiers, exact playtime/death/kill/bag thresholds, personal tag rewards, unique reward IDs, preserved quest/task IDs, and component-neutral cannabis sale tasks across three patched chapters. Quest data was derived from the local server reference; the actual running server/world was not modified.

The isolated FTB server check passed on NeoForge 21.1.262, FTB Quests 2101.1.36, CrimeAdditions 1.0.36 and CEconomy 1.0.21 with LuckPerms 5.4.150. It exercised the actual `calemicrime:sell` task factory and confirmed successful trade-event quantities count once, buying does not advance selling, inventory submissions do not advance selling, differing item components match with `match_components:none`, and another registry item is rejected. It used vanilla item stacks carrying varying custom components as matcher fixtures, not a full CalemiCrime grow/harvest/sale sequence.

The native FTB claim path successfully granted `crimeserveressentials.tags.cannabis_tier1` through LuckPerms, including a completed quest whose old reward was already claimed. The old claim record remained intact. The server stopped normally after `MILESTONE_SMOKE_PASSED`. Pending-grant persistence/retry is additionally covered by mocked API tests. This run did not repeat rendered multiplayer clients or a full production-modpack trial. Historical playtime before upgrading is a nominal 20-TPS import, not reconstructed wall time.

Evidence: `verification/milestone-unit-tests.log`, `verification/milestone-server.log`, `verification/milestone-smoke.init.gradle`, and the generated `milestone-delivery/` overlay.

## 0.6.8 — 18 October 2026

The full regression suite passed **353 tests with one skipped** (354 total), with no failures or errors, using the pinned CEconomy and oωo integration binaries. Sixteen help tests and two ownership tests cover the existing permission-filtered guide plus a 300-root WorldEdit-style index, a single clickable mod row, scoped pages, category completion, mod-index pagination, unknown ownership, mixed-owner branches, aliases and live revocation of the only usable branch. Package/module ownership metadata is independent of player permission results.

An isolated native NeoForge server loaded the actual frozen **WorldEdit 7.3.8** JAR alongside CSE and LuckPerms. Its `/help` index showed six groups on one page, including a single WorldEdit row. The fixture opened and checked **all 63 WorldEdit pages / 378 syntax entries**, verified every entry belonged to WorldEdit, and found `//set` through scoped search. This checks the real registration and console-side guide; player permission changes are covered by the regression fixtures. The full rendered modpack was not rerun for this server help change.

Evidence: `verification/release-0.6.8/tests.log`, archived JUnit XML, `results.json`, `worldedit-results.json`, `worldedit-server.log` and package verification results. The reproducible native fixture is `verification/help-mods/run-help-mods.ps1`.

## 0.6.7 — 18 October 2026

The full regression suite passed **353 tests with one skipped** (354 total), with no failures or errors, using the pinned CEconomy and oωo integration binaries. Three new messaging tests exercise vanilla `@p` resolution at the executor's position through `/msg`, `/tell` and `/w`, single self-delivery, preservation of existing reply targets, absence of new self reply targets, cooldown enforcement and permission/mute/incoming-toggle checks. Existing selector batch and command-source tests also pass.

An isolated native NeoForge server and rendered network client also passed a real **FTB Quests 2101.1.36** reward-claim test against the frozen packaged CSE 0.6.7 JAR. A non-OP player with the LuckPerms `msg` grant completed two actual quests and sent FTB's `ClaimRewardMessage` packets for `/msg @p` command rewards at permission level 2, with `silent` both false and true. Each claim delivered exactly one private message to the claimant; neither produced "Choose another player". Re-sending each claim packet did not deliver another message, and the server verified FTB recorded both rewards as claimed. Quest setup/completion and packet sending are automated; this does not claim manual quest-editor or mouse-click testing.

The server change adds no client packets. The build also corrects help ownership lookup to read packages from the installed SecureJar module descriptor API.

Evidence: `verification/release-0.6.7/tests.log`, archived JUnit XML and `results.json`; real reward results, client/server logs, persisted quest SNBT and screenshots are under `verification/ftb-reward/`. The native fixture is `verification/ftb-reward/run-ftb-reward.ps1`, prepared with `gradlew.bat --offline writeFtbRewardLaunch -I verification/ftb-reward/ftb-reward.init.gradle`. Its frozen input JAR comes from `dist/crimeserveressentials-0.6.7.zip` and matches release SHA-256 `3584be86d73986f4b5a21fc4f12c5b293f71dac3fb409b1caf3f8ab0a7224f3d`.

## 0.6.6 — 18 October 2026

The full regression suite passed **344 tests with one skipped** (345 total), with no failures or errors, using the pinned CEconomy and oωo integration binaries. Twelve help tests include six new checks for vanilla-help replacement and the `/?` alias, mod topic aliases, separate live player permissions, search and page handling, revocation after parsing, inaccessible roots/branches/redirects, permission-filtered completion and coverage of the usable command roots registered by the real ModuleManager. The catalog includes portable workstations, messaging/moderation aliases, snapshot history, confirmations/cancellation and recovery scopes. Unavailable roots remain hidden even when permission nodes are granted.

The update changes server command registration and help presentation, with no new client packets or permission grants. Existing execution permission, target and safety checks remain in place. The full rendered modpack fixture was most recently run for 0.6.4; it was not repeated for this server help change.

Evidence: `verification/release-0.6.6/tests.log`, archived JUnit XML, `results.json` and package verification results in that directory.

## 0.6.5 — 18 October 2026

The full regression suite passed **338 tests with one skipped** (339 total), with no failures or errors, using the pinned CEconomy and oωo integration binaries. Eight new messaging tests exercise actual Brigadier/vanilla selector resolution against isolated player/world fixtures: nearest selection and positioned contexts, all/random/distance-filtered selectors, no matches, aliases, names and UUIDs, command-block/minecart/console sources, module/permission revocation after parsing, denial of unrelated commands and arbitrary sources, player selector permissions, message-toggle filtering, one cooldown per player batch, message-length limits and preservation of player reply targets after automated messages.

The command-block permission exception is local to `/msg`, `/tell` and `/w`. Global PermissionService rules remain in force for other commands; executing as a player uses that player's LuckPerms checks. Incoming-message toggles are honoured for automated messages. The change adds no client packets; 0.6.4 clients remain compatible.

Evidence: `verification/release-0.6.5/tests.log`, archived JUnit XML and package verification results in that directory. The rendered full-pack multiplayer checks were most recently completed for 0.6.4; this release's command tests use positioned command sources and vanilla selector resolution in the regression launcher.

## 0.6.4 — 18 October 2026

The full regression suite passed **330 tests with one skipped** (331 total), with no failures or errors, using the same pinned Java 21, NeoForge 21.1.262, LuckPerms, CEconomy and oωo dependencies as 0.6.3. New tests cover flight-speed ownership synchronization (including speed zero), permission revocation, module disable, respawn cleanup, optional-channel fallback, walking-speed independence and the payload codec.

The final full-pack run passed **all 12 stages** with both rendered clients and the production server exiting normally. All three processes matched 699 Create items / 643 blocks and the 0.6.3 fingerprint; the server loaded 192 mods.

The multiplayer fixture now has **12 stages**. Its three new stages drive Minecraft's actual mouse-scroll handler on rendered network clients: uncommanded spectator speed adjustment, preservation of commanded speeds 10/0/3 in both scroll directions, actual spectator-menu navigation, and restoration of ordinary scrolling after the flight-speed permission is revoked. The prior nine disclaimer, vanish, dossier, snapshot and audit-health stages remain included.

During simultaneous cold client startup, both render threads spent the configuration handoff rebuilding block-shape caches (thread dumps include NeonCraft shapes), exceeding the existing 15-second closed-listener timeout. The full-pack runner now waits for the first client to finish login before launching the second, retaining normal network timeouts and unchanged pack binaries. Failed-run logs and diagnostic thread dumps are preserved with the release evidence.

Flight-speed synchronization is an optional server-to-client channel. Both server and affected clients need 0.6.4 for this fix. It cancels spectator speed scrolling only while a CSE command owns the flight speed; spectator menus still handle wheel input. State is bound to the current client connection and cleared on disconnect, while server cleanup releases ownership on permission loss, module disable, logout/login and respawn.

Evidence is archived under `verification/release-0.6.4/`. This fixture uses the frozen full-pack JARs and isolated QA settings; it does not validate the production scripts/datapacks, copied production world, later sibling-mod releases or production TPS. The audit crash/replay test was last run for 0.6.3 and was not repeated for this client-input change.

## 0.6.3 — 17 October 2026

The final full regression run passed **326 tests with one skipped** (327 total), with no failures or errors, using Java 21, NeoForge 21.1.262, LuckPerms 5.4.150 and the exact CEconomy 1.0.15 and oωo 0.12.15.5-beta.1 JARs frozen from the server's mods directory. CEconomy's SHA-256 is `e87edd50f24d9ca5c0f8669c5c2fc07a8b331f3dc87e245b617fd698d07a5295`. A different shared CEconomy build carrying the same version label was also tested earlier; final checks pin the server binary by hash. The existing skipped permission-provider unit check requires dedicated server startup; LuckPerms started in the native tests.

The full-pack login rerun also exposed the oωo return-ordinal incompatibility with NeoForge 21.1.262, independently reported in [NeoForge issue #3652](https://github.com/neoforged/NeoForge/issues/3652). 0.6.3 adds an optional bridge that unwraps only oωo sided codecs at every return of `NetworkRegistry.getCodec`, after the normal direction/registration checks. Four new tests exercise the transformed registry method, both real oωo codec round trips, unchanged ordinary codecs, unknown payload rejection and restricted setup/direction rejection. A separate focused run without oωo passed the two applicable tests and skipped the two oωo-only cases.

Coverage includes memory and record-count admission of whole staged transactions, bounded rejection evidence, transient SQL retry with retained memory reservations, exhausted-write restart replay, replay after an interrupted commit cleanup without duplicates, corrupt journal preservation, chronological history after backfill, purge refusal while replay evidence is pending, 20,000-record sustained queue admission/release, quarantine evidence export/readback, attributed immutable acknowledgement, separate command permissions, revocation after parse/queue, and reload invalidation. All earlier snapshot cancellation and moderation tests also passed.

The native dedicated-server fixture injects a SQLite write failure, verifies a checksummed pending journal and calls `Runtime.halt(0)` in an isolated test game directory. The next process automatically recovers exactly one probe record, drains the journal and runs `PRAGMA integrity_check`. It then stores **20,000 records in 10,000 synthetic transactions**, within the pending-memory budget. The earlier integration-subset run measured **1374 ms** for that load phase. This is synthetic worker throughput, not a production TPS benchmark.

Two separate rendered network clients passed **nine stages against the full-pack production server (192 mods)**, including the exact server CEconomy binary, Curios 9.5.1 and JourneyMap 6.0.9: disclaimer acknowledgement, vanish hiding the tab entry/entity/count, unvanish, dossier note/UUID response, redaction after note permission revocation, guest dossier denial, read-only snapshot viewing, owner restore with a verified safety backup, and clean audit health/login evidence. Final audit status reported zero storage/capture failures, no retry journals, no quarantines and zero buffered bytes. Both clients and the server exited normally. All three processes matched **699 Create items / 643 blocks**, with registry fingerprint `e7d021cbf38ceaef3527ab8a3011bd1e23c42f84f7ec830909ed199bb93adb56`.

**Full-pack startup investigation and correction:** the earlier full-pack check used NeoForge's `forgeserverdev` target. Registrate's development-only unused-callback exception prevented Create's item registry from completing; the unbound `create:potato_cannon` was a subsequent failure. The underlying intermittent registration inconsistency also needed the serialized loading workaround below. A later development launch reached world startup but then scanned unrelated bundled GameTests and failed on the absent optional `alabaster.hearthandharvest.common.block.entity.CaskBlockEntity`; that automatic discovery was a fixture issue. The original failed log remains at `verification/full-modpack-0.6.2/startup.log`.

A subsequent connection run caught an intermittent missing `create:nozzle` item on one client despite matching mod JARs. The pack's shared Registrate registration maps are populated during parallel mod construction; serializing that phase with `maxThreads = 1` in server/client `config/fml.toml` avoids concurrent registration. Full-pack fixtures now assert this effective setting and compare SHA-256 fingerprints of all Create item/block keys across the server and both clients. Deployment needs the same setting; it is a startup configuration change, separate from the oωo codec fix in the JAR.

Full-pack verification now uses the official installed **NeoForge 21.1.262 production server runtime**, staged release JARs and a separately packaged QA mod. An assertion checks Create's pending callback map before registry events, and multiplayer startup verifies that production mode is active and `create:potato_cannon` exists. The frozen pack's **144 other original JAR hashes are retained**; the old CSE 0.5.14 is replaced by the current release and the QA JAR is added. This loads **192 mods including nested dependencies**. The earlier 0.6.2 full-pack crash cycle passed with zero pending Create callbacks, exactly-once replay, journal draining, SQLite integrity and a **786 ms** synthetic load phase. These are isolated copies, with no deployment or live-world changes.

The final **0.6.3 full-pack crash/replay run passed**: exactly one probe recovered, no remaining retry journal, SQLite integrity `ok`, and **20,000 records / 10,000 synthetic transactions** stored in **1134 ms**. Both crash-cycle startups had the same Create registry fingerprint as the multiplayer server and both clients. Evidence is archived under `verification/full-modpack-0.6.3/`, including unit results, multiplayer logs, crash logs and staged JAR hashes.

Full-pack network clients use the same client-capable JARs, excluding server-only LuckPerms and Store Bridge. The userdev UI clients explicitly disable both NeoForge's GameTest option and Minecraft's IDE flag, and assert that automatic GameTest discovery is disabled. They also use production oωo debug/handshake defaults so its network channels match the production server. This prevents unrelated optional GameTest classes from being loaded during UI initialization; the separate 327-test regression suite still runs normally. Mod-loading failures, nonzero process exits and NeoForge mismatch screens now fail the fixture promptly.

The full-pack runner requires a production installation in `.tools/production-runtime`, or an explicit `-ProductionRuntimeDirectory`. Install it once with the official pinned NeoForge installer (Java 21):

```powershell
Invoke-WebRequest 'https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.262/neoforge-21.1.262-installer.jar' -OutFile .tools/neoforge-21.1.262-installer.jar
java -jar .tools/neoforge-21.1.262-installer.jar --installServer .tools/production-runtime
```

```powershell
.\gradlew.bat --offline check --project-cache-dir .gradle-audit -I verification/audit-build.init.gradle -I verification/review-2026-10-17/review.init.gradle '-PauditIntegrationJar=.tools/ceconomy-live-1.0.15.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar'
pwsh -NoProfile -File verification/run-reliability.ps1
pwsh -NoProfile -File verification/run-reliability.ps1 -CrashCycle
pwsh -NoProfile -File verification/run-reliability.ps1 -CrashCycle -ModpackDirectory .tools/release-0.6.2-pack
pwsh -NoProfile -File verification/run-reliability.ps1 -ModpackDirectory .tools/release-0.6.2-pack
.\gradlew.bat --offline releasePackage --project-cache-dir .gradle-audit -I verification/audit-build.init.gradle -I verification/review-2026-10-17/review.init.gradle '-PauditIntegrationJar=.tools/ceconomy-live-1.0.15.jar' '-PnetworkIntegrationJar=.tools/release-0.6.2-pack/owo-lib-neoforge-0.12.15.5-beta.1+1.21.jar'
pwsh -NoProfile -File verification/verify-release.ps1
```

The runtime fixture now defaults to `.tools/ceconomy-live-1.0.15.jar`, alongside `.tools/curios.jar` and `.tools/journeymap.jar`; it needs the populated Gradle/assets cache and the previously accepted local QA EULA. `-CrashCycle -ModpackDirectory .tools/release-0.6.2-pack` reproduces the full-pack checks against the frozen input snapshot. Input JAR names/hashes are recorded in `verification/current-modpack-0.6.2.json`; full-pack runs also record staged server hashes in `server-mods.json`. The same shared output convention publishes the checked 0.6.3 JAR; the release ZIP and SHA-256 file are versioned 0.6.3. The release verifier compares shared and embedded JAR bytes, checks both checksums and verifies packaged metadata/documentation versions.

Evidence: `verification/release-0.6.2/`, `verification/reliability-results/`, `verification/crash-results/`, `verification/full-modpack-0.6.2/startup.log` and `build-audit/test-results/test/`. The five review fixtures now assert the corrected behaviours. Keep `.gradle-audit` separate when running the unit build alongside native fixture preparation.

## Pre-0.6.2 working-tree reliability checks — 17 October 2026

The complete build and regression run passed **306 tests with one skipped** (307 total), no failures or errors, using Java 21, NeoForge 21.1.262, LuckPerms 5.4.150 (Modrinth `dKAPoPGd`) and the archived CEconomy 1.0.6 integration JAR. This includes three review probes converted from defect reproduction to assertions of corrected behaviour. The one skipped check requires a dedicated LuckPerms server rather than the unit launcher; the two-client server run below loaded LuckPerms 5.4.150 successfully. Missing explicitly supplied integration JARs now fail configuration rather than silently skipping optional coverage.

New regression coverage verifies cancel/reload during snapshot backup, discarded late preview responses, durable cancelled action outcomes, invalid audit transaction isolation without record reordering, lossless quarantine restart/readback including malformed UTF-16, independent empty transaction IDs, oversized/full quarantine handling, shared staging/write byte-budget accounting and reservation release on success, serialization/storage failure and executor rejection. These tests use disposable databases and inventories.

```powershell
.\gradlew.bat --offline build -x copyLatestBuild --project-cache-dir .gradle-audit -I verification/audit-build.init.gradle -I verification/review-2026-10-17/review.init.gradle '-PauditIntegrationJar=.tools/ceconomy-1.0.6.jar'
pwsh -NoProfile -File verification/run-reliability.ps1
```

The workspace's shared build hook also published the checked JAR to `../LATEST BUILT JARS/crimeserveressentials-0.6.1.jar`; excluding the compatibility alias `copyLatestBuild` does not exclude that hook's `publishLatestJar` dependency. SHA-256: `69c2c8ba37272c7333f8644941eca9cb9380d941821c1c44d7c61337f5dc00aa`. No live server was started or modified. The release ZIP/checksum files in `dist/` remain the previously packaged release.

The repeatable reliability script passed **nine real two-client stages**: first-join acknowledgement, vanish removing the remote tab entry/entity/count, visibility restoration, dossier note text/UUID round trip, note permission revocation with redaction, guest dossier denial, read-only inventory snapshot viewing, confirmed owner restore with a durable backup of the original emeralds, and healthy audit/login evidence. Both clients and the isolated server exited normally. Runtime integrations included Curios 9.5.1, JourneyMap 6.0.9 and CEconomy 1.0.6. This is an isolated network verification, not a production-modpack load test or an exhaustive JourneyMap cache inspection.

`verification/run-reliability.ps1` requires PowerShell 7.4+, the populated Gradle/assets cache, `.tools/ceconomy-1.0.6.jar`, `.tools/curios.jar`, `.tools/journeymap.jar`, and the existing accepted local QA EULA at `verification/multiplayer/server-game/eula.txt`. It creates separate `reliability-*-game` directories, generates resolved launch manifests sequentially, and then launches only its own three Java processes. It records logs/status, enforces startup/run timeouts and stops its own processes on failure. The CEconomy fixture SHA-256 is `64495f33bc1793fdef1b8c0944642c7ebed7c3a62855ad40477da42d64f5e76f`.

Evidence: `build-audit/test-results/test/`, `verification/reliability-results/results.json`, its server/staff/guest logs, and `verification/review-2026-10-17/fixed-results.json`. Keep the separate Gradle project cache when running tests alongside client preparation; sharing one cache across different build directories can remove another run's compiler outputs.

## 0.6.1 staff-note corrections and withdrawal

The full regression suite with CEconomy 1.0.6 passed **293 tests with 1 skipped** (294 total), with no failures or errors. New tests cover immutable original text/author/time, attributed corrections and terminal withdrawal, save/load persistence, stable ID migration and retention, wrong-player and unknown-ID rejection, invalid input, revision bounds, separate permissions and revocation after parsing, read-only command access, dossier status/search/permission checks and note-ID payload round trips.

The isolated server smoke test on NeoForge 21.1.262 with LuckPerms 5.4.150, Curios 9.5.1, CEconomy 1.0.6 and JourneyMap 6.0.9 passed. It created a note, corrected it, withdrew it, read history and asserted the original text and both revisions remained intact. The server stopped normally. The synthetic-data rendered client preview showed original/corrected/withdrawn notes, including the amber withdrawn label, with no layout overlap. This did not repeat a two-client multiplayer GUI round trip.

Evidence: `verification/release-0.6.1-tests.log`, `verification/release-0.6.1-server-smoke.log`, `verification/staff-notes-0.6.1-preview.log` and `run-client-preview/screenshots/punishments-preview.png`. Release packaging uses `gradlew.bat releasePackage` and the unchanged NeoForge 21.1.262 dependency. Staff clients need the matching 0.6.1 JAR for the updated note-ID payload.

## NeoForge 21.1.262 update

Updated the development dependency and required server minimum from 21.1.257 to 21.1.262. On 15 October 2026, `check jar releaseZip` passed, followed by `releasePackage` with the optional CEconomy 1.0.6 integration JAR: **283 tests passed, one skipped**, no failures or errors (284 total). Inspected the packaged mod metadata and confirmed the NeoForge range is `[21.1.262,)`.

The verified 0.6.0 JAR, release ZIP and SHA-256 checksums were rebuilt, and the shared `LATEST BUILT JARS` copy was refreshed. This loader update did not repeat the live-server or rendered-client checks recorded below.

## 0.6.0 dossier, recovery points and server doctor

The CEconomy-enabled regression suite passed **283 tests with one skipped** (284 total), with no failures or errors. The existing provider check is skipped because NeoForge's unit-test launcher does not start a dedicated server. Added coverage includes separate staff-note read permission and revocation, note persistence, active bans/mutes versus historical records, audit/snapshot link permissions, clear waiting for its committed backup, failed backups, inventory changes and permission revocation during backup, death snapshot labels/cooldown independent of clear safety backups, WAL/SHM disk accounting, alert throttling/recovery and the administration alias's permission boundaries.

The rendered client preview saved `run-client-preview/screenshots/punishments-preview.png`. Visual inspection confirmed the dossier heading, historical entries, search/filter, audit/snapshot buttons, scrolling and pagination fit without overlap. This is a synthetic-data visual check, not a multiplayer payload round trip.

A fresh run of the isolated server smoke fixture used Java 21, NeoForge 21.1.257, LuckPerms 5.4.150, Curios 9.5.1, CEconomy 1.0.6 and JourneyMap 6.0.9. Staff-note creation and doctor command execution passed; doctor reported both protection databases ready, zero storage/capture failures and the installed dependencies correctly. Existing moderation and JourneyMap visibility/coordinate checks also passed. An outdated fixture assertion expecting radar-event cancellation was corrected to match the existing production visibility filter; production JourneyMap behavior was unchanged.

Evidence: `verification/release-0.6.0-tests.log`, `verification/release-0.6.0-server-smoke.log` and `verification/dossier-client-0.6.0.log`. Reproduce the automated release build with:

```powershell
.\gradlew.bat releasePackage "-PauditIntegrationJar=../CEconomy 1.21.1/build/libs/ceconomy-1.0.6.jar"
.\gradlew.bat -I verification/release-0.6.0-smoke.init.gradle runServerSmoke
```

The smoke/preview fixtures use local integration JARs and are excluded from the release JAR. This release did not repeat the historical two-client multiplayer suite. Real client/server dossier interaction, a death/drop sequence on the production modpack, live staff alert delivery and the full modpack's recovery behavior still require copied-world validation. Unit tests and the visual preview do not replace those checks.

## NeoForge 21.1.257 development update (0.5.12)

The project now targets NeoForge 21.1.257. The development JAR declares a server minimum of 21.1.257. The build passed 232 automated tests, with one skipped and no failures/errors (233 total), including the optional CEconomy checks.

A fresh isolated server and two rendered clients all ran 21.1.257 and passed three focused multiplayer stages: login/disclaimer, long tab decorations at large GUI scale, and long tab names with a numeric scoreboard objective. All processes stopped normally. This is a focused compatibility check; the broader historical multiplayer run below was on 21.1.256.

Evidence: `verification/neo257-build.log`, `verification/neo257-server.log`, `verification/neo257-staff.log` and `verification/neo257-guest.log`. Development output: `build/libs/crimeserveressentials-0.5.12.jar`; no release package prepared.

## Teleport regression

The shared travel safety guard now rejects `BaseFireBlock`, covering ordinary fire and soul fire. Eleven regression checks cover both fire types, lava, water, magma floors, missing footing, obstruction, nonfinite coordinates, build height, world border, and a successful safe teleport that resets movement and fall distance. They run in the normal test suite.

## Automated suite

The build and CEconomy-enabled suite passed **207 tests, with no failures and one skipped test** (208 total). The skip is the existing LuckPerms provider test: NeoForge's JUnit launcher does not start a dedicated server. Started-server tests separately exercise the actual provider.

```powershell
.\gradlew.bat build
# Optional CEconomy bytecode and balance/transfer integration checks:
.\gradlew.bat test "-PauditIntegrationJar=C:/path/to/ceconomy-1.0.6.jar"
```

Without the optional CEconomy JAR, its three integration checks are also skipped. Mocked world/player tests verify command and service behavior; they do not replace networked multiplayer tests.

## Isolated multiplayer harness

`verification/multiplayer-server.init.gradle` and `verification/multiplayer-client.init.gradle` define a loopback-only server and two separate rendered Minecraft client processes, `QAStaff` and `QAGuest`. The harness uses Minecraft 1.21.1, NeoForge 21.1.256, LuckPerms 5.4.150 on the server, and CEconomy 1.0.6, Curios 9.5.1 and JourneyMap 6.0.9 on both sides. Fixture code is outside `src/main` and is not included in the distributable mod JAR.

The development server uses offline identities on `127.0.0.1:25590`. This exercises real login/configuration/play connections and payloads, but does not test Microsoft account authentication or production proxies. Do not expose the harness server publicly.

Run the server first, then the two clients in separate terminals:

```powershell
.\gradlew.bat -I verification/multiplayer-server.init.gradle runMultiplayerServer
.\gradlew.bat -I verification/multiplayer-client.init.gradle runMultiplayerStaff
.\gradlew.bat -I verification/multiplayer-client.init.gradle runMultiplayerGuest
```

These scripts use local integration JAR paths in this workspace; adjust them if reproducing on another machine. Runtime fixture data is confined to `verification/multiplayer/*-game`. The harness shuts down its clients and server after success or a detected failure. Check explicit `CSE_MULTIPLAYER_PASS` and final result markers, rather than relying only on Gradle's exit code.

## Audit/protection scope

The protection logging system is the Audit module (`/csaudit`). Inspector mode prevents the inspector's clicks from changing the inspected block; rollback/restore protect against stale state, invalid tokens and protected block entities. Audit is an activity recorder and guarded recovery tool; it does not implement plot ownership or a general anti-grief access policy.

Money and item movement remain audit-only. CEconomy blocks and, by default, stocked block entities are excluded from rollback to avoid restoring value independently of items that have already moved. See [Audit coverage and recovery limits](AUDIT.md).

The multiplayer run tests player-attributed placement/breaking, container and cursor transactions, inspection cancellation, environment/container automation, network lookup, creator-scoped preview tokens, durable rollback intents, applied rollback/restore records, post-preview conflicts and default chest protection.

## 0.5.4 presentation, migration and priority results

**All 49 stages passed** on two separate rendered network clients. This repeats the earlier gameplay/audit flow and adds coloured CRIME confirmations, readable `/lag` and audit health panels, a completed measured `/lag profile`, automatic startup conversion of a 1.18.2 player save, and teleport/main-inventory/ender-chest access to that player without a login. The migrated inventory retained three stone and the ender chest retained two diamonds; custom root data and position survived.

The remote client received the staff prefix and selected VIP tag, removed/reinstated the tag when its LuckPerms permission changed, and hid vanished staff from both the tab list and online count. Real LuckPerms groups weighted 100 and 10 sorted staff above the guest; changing the guest weight to 200 moved the guest first, and restoring 10 returned staff first. Client sorting runs before Minecraft's 80-entry display limit and leaves scoreboard teams untouched. Higher inherited group weight wins, with prefix-priority fallback verified by unit tests. Priority sorting requires the updated client mod; ordinary clients retain vanilla order.

The logo-inspired palette uses emerald `#00b88c`, cyan `#00a4d0`, white text and charcoal panels. Command headings now read `CRIME`; tags, history and disclaimer screens also use emerald accents. Rank prefixes and tag label colours continue to follow their configured metadata.

Final audit status was `Database=ready, written=111, queued=0, failures=0, capture failures=0, CEconomy=true` before the final profiling/shutdown stages. Evidence: `verification/presentation-build.log`, `verification/multiplayer/presentation-server.log`, `presentation-staff.log`, `presentation-guest.log` and the `presentation-*.png` screenshots in each client's `screenshots` directory. These are actual Minecraft renders, inspected during QA.

An orderly restart after the 49-stage run verified audit history, acceptance and the selected tag. Its saved summary contained **115 records**, and SQLite integrity returned `ok`. Startup migration reported **0 upgraded, 3 current, 0 skipped**, confirming that normal restart does not rewrite current saves. Evidence: `verification/multiplayer/presentation-persistence.log` and `presentation-server-game/audit-verification-summary.txt`.

The final profile layout uses short hotspot rows with full locations/call counts on hover. After that visual adjustment, the full 208-test suite was repeated and a focused real-client profile run checked completion and the rendered output; see `presentation-profile-server.log`, `presentation-profile-staff.log` and `presentation-profile.png`.

Use `-PqaPresentation` with the server init script to select the isolated `presentation-server-game` fixture. The harness seeds a legacy save before startup, so repeat full runs in a fresh fixture directory. The initial JourneyMap-enabled vanish check exposed a one-byte empty radar-list packet that disconnected clients; the fix suppresses empty updates while continuing to exclude hidden UUID/location entries. Negative checks and a successful full network run cover that fix. Player fixtures are separated to prevent entity collision from interfering with placement checks.

## Earlier 0.5.3 multiplayer results

**All 33 stages passed.** Both clients completed the real login/configuration handshake with LuckPerms 5.4.150 active. Both were denied commands while the disclaimer was pending, acknowledged it through the actual screen, disconnected and rejoined without being asked again.

Passed network checks include guest command denial, cross-player healing, flight and walking-speed permission revocation, private messaging/reply, read-only inspection, an editable live-inventory transfer without item loss or duplication, tag search/selection, and punishment-history search/filter/pagination. Both clients ran without LuckPerms installed locally.

The protection/audit checks passed for block placement and breaking with the correct player UUID and before/after state; cancelled inspector breaking without a false mutation record; chest, inventory and cursor transfers with linked transaction IDs; environment/container automation; lookup responses; preview ownership; durable rollback intents; rollback and restore; changed-state conflicts; protected chest refusal; actual CEconomy balance setter/transfer logging; and login/logout logging.

Final audit status was `Database=ready, written=105, queued=0, failures=0, capture failures=0, CEconomy=true`. After the clients exited, an orderly server restart verified the prior audit records, disclaimer acceptance and selected tag. The database summary contained **109 records**, including final logout and restart activity, and `PRAGMA integrity_check` returned `ok`.

Evidence is in `verification/fix-regression.log`, `verification/results/`, `verification/multiplayer/server.log`, `staff.log`, `guest.log`, and `persistence.log`. The persisted action counts are in `verification/multiplayer/server-game/audit-verification-summary.txt`. Fresh connected-screen screenshots are in `verification/multiplayer/staff-game/screenshots/`.

To repeat only the restart/persistence checks after a successful multiplayer run:

```powershell
.\gradlew.bat -I verification/multiplayer-server.init.gradle -PqaPersistenceOnly=true runMultiplayerServer
```

## Remaining limits

The isolated integration set is smaller than the full production modpack. It does not certify every other mod's custom action, sustained load, high latency, proxy forwarding, online Curios equip effects, or abrupt-process-crash recovery. Minecraft world saves and SQLite transactions are separate; successful orderly restart checks do not establish crash-atomic recovery.
# Time shortcuts (0.5.15)

`gradlew.bat build` passed 267 tests with four existing integration checks skipped. `/day`, `/night`, `/midnight` and `/noon` use vanilla time values across all server dimensions. New tests cover independent LuckPerms permissions, permission/module revocation after parsing, OP denial without a grant, and execution without a player source. The verified `crimeserveressentials-0.5.15.jar` was copied to the shared `LATEST BUILT JARS` folder, older Crime Server Essentials JARs there were removed, and its SHA-256 matches the packaged JAR.

# Audit compression and manual purge (0.5.14)

The full `gradlew.bat build` passed 261 tests with four existing integration checks skipped. It packaged `build/libs/crimeserveressentials-0.5.14.jar`, copied it into the shared `LATEST BUILT JARS` folder and removed the previous Crime Server Essentials JAR. The destination SHA-256 matches the packaged JAR.

New automated coverage verifies lossless Unicode/SNBT compression, raw handling for tiny values, bounded decompression, immediate BLOB writes, restart/filter compatibility, migration from the legacy schema across multiple batches with unchanged record IDs, indefinite audit retention, exact age/ID purge boundaries, shared-transaction protection, durable purge attribution, calendar month/leap-year cutoffs, creator confirmations, one-use tokens, reload/cancel invalidation, permission revocation before parsing/execution and queued deletion, and recovery exclusion during purge. These are automated checks; no production database was purged and no live-modpack performance measurement is claimed.

# Inventory snapshots (0.5.13)

The snapshot implementation adds storage, inventory and command tests covering lossless GZIP round trips, decoded-size limits, persistence across restart, changed-only saves, last-verified 90-day retention, forced safety backups and durable action intents. Inventory tests cover armour/offhand, named Curios equipment/cosmetic slots and item components, including rejection of missing items, invalid components and changed layouts. Command tests exercise read-only menus across click types, copy versus owner restore, backup contents, one-use confirmations, permission revocation, reload, changed contents before confirmation and during the asynchronous backup, setter compensation and staggered 15-minute scheduling.

The full `gradlew.bat build -x copyLatestBuild` run passed 248 tests with four existing integration checks skipped. The JAR is packaged in `build/libs/crimeserveressentials-0.5.13.jar`. A subsequent `gradlew.bat copyLatestBuild` run copied the verified JAR into the shared `LATEST BUILT JARS` folder and removed older Crime Server Essentials JARs. The destination SHA-256 matches the packaged JAR. These are automated checks, not a live Curios multiplayer or production-modpack performance measurement; use `/snapshots status` to measure capture timings during live testing.


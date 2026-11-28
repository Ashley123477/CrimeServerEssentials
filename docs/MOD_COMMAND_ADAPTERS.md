# Mod command audit and adapters — 0.7.13

The audit inspected custom workspace mod sources and 215 JAR files under the local `Server Files 1.21.1 LIVE/server-files/mods` reference. The rolling reference includes historical versions, not 215 distinct loaded mods. 103 JARs contain command registrations. Command-source helpers, private authorization calls, creative/OP checks and greedy arguments were inventoried, then suspicious cases were checked against source or installed bytecode. LuckPerms' separate runtime was also inspected through its isolated loader.

This is a local reference audit, not a production-server inventory or a guarantee about arbitrary scripts/future versions. No production files or grants were changed.

## Adapters added

| Mod/version checked | Finding and resulting behavior |
| --- | --- |
| LuckPerms NeoForge 5.4.150 | Its greedy argument hides the native hierarchy, and authorization uses LP's own cache asynchronously. The adapter exposes native literals/target positions and retains LP's executor, tokenizer, selectors and shorthand rewriting. A branch grant derives only its corresponding native command nodes. |
| WorldEdit 7.3.8 | Piston parses its own command groups, and its NeoForge handler consumes commands before vanilla execution. The adapter exposes groups, aliases and brush apply/paint arguments before nested commands, checks native paths before the event, and scopes the existing actor adapter to the authorized invocation. |
| CPlots 1.0.30 | Command administrator predicates additionally call its private creative-based predicate. The adapter authorizes only those command call sites for the acting player. Creative mode, shared packet checks, team membership and in-world protections remain unchanged. |

Native subgroup aliases share the canonical permission: WorldEdit `brush s` uses `command.brush.sphere`, and LuckPerms `lp u <user> i` uses `command.lp.user.info`. Separate roots such as `lp`/`luckperms`, `worldedit`/`we` and slash-prefixed WorldEdit aliases still require their own grants or mod bundle. Player names, UUIDs, block patterns, filenames and other argument values never become permission segments.

Known adapters fail closed for player invocation if their required native metadata cannot be inspected. Console retains native access for repair. Optional WorldEdit arguments are represented from its metadata; ambiguous paths are rejected instead of selecting a potentially less-restricted branch.

## Other reviewed cases

| Mod or group | Result |
| --- | --- |
| CalemiCrime 2.0.74, CEconomy 1.0.23, BlockMigrator 1.0.58, Contracts 1.0.0, CrimeAdditions 1.0.42, CK Store bridge 0.1.8 | Their server command roots use registered literals and standard source levels. No further command adapter required. |
| JourneyMap 6.0.9 | `/jm` already accepts source level 2 before considering its private admin fallback. Waypoint/radar/UI administration remains separate. |
| FTB Quests 2101.1.37, FTB Teams 2101.1.11, FTB Library 2101.1.37 and FTB Filter System 21.1.4 | Existing source-level/literal support covers their commands. Native quest/team/editor-mode checks and reward adapters remain in force. CSE requires Quests .37 or later. |
| Voice Chat 2.6.22, Balm 21.0.66 and Mekanism 10.7.19.85 | Relevant permission helpers reach the already supported NeoForge boolean permission API. |
| KubeJS server scripts in the reference | `98_steel_slums_migration.js` registers `/steel_slums` with literal `setup`, `verify` and `reload_quests` children and a standard source-level check. These already support independent branch grants. |
| CustomNPCs 1.21.1.20251230, KubeJS 2101.7.2-build.377, Observable 5.4.4, Create 6.0.10 and the remaining command-registration inventory | No additional private command authorization gap was identified in the inspected registrations/helpers. Greedy message, script, expression, filter and file arguments are payloads rather than hidden command hierarchies. |
| AE2 test-world setup, CEconomy trade visibility, CrimeAdditions cave/Flash NPC editing, JEI cheat UI and team roles | Creative, environment, ownership and UI checks govern gameplay. Command grants do not replace them. |

Mods without server commands need no command adapter. Client-only commands retain their client rules.

## Grant examples

Run from console, replacing the group name; no whole-root grant is needed:

```text
lp group support permission set crimeserveressentials.command.lp.user.info true
lp group support permission set crimeserveressentials.command.worldedit.version true
lp group support permission set crimeserveressentials.command.cplots.plots.maintenance.status true
```

These permit `/lp user <name|UUID|selector> info`, `/worldedit version` and `/cplots plots maintenance status` without permission editing, WorldEdit reload or CPlots pause/resume. Remove inherited root grants, broad wildcards or bundles when narrowing a group.

For grouped WorldEdit commands, `command.brush.sphere` permits `/brush sphere ...`; the separately registered `//brush` root uses `command./brush.sphere`. All nodes use the `crimeserveressentials.` prefix. Native selection validity, tool eligibility and edit constraints remain enforced. Persistent WorldEdit tool authority outside an invocation still needs its mod bundle or native permissions.

LuckPerms branch grants install contextual, owned transient command nodes rather than `luckperms.*`. Explicit native denials and native argument-based policies remain effective. Revocation/context loss releases owned nodes, including periodic synchronization within 20 ticks. The bridge saves no persistent LP user/group grants. Existing full LP root grants retain full-administration behavior.

## Verification scope

An isolated dedicated server with the real mods runs LP user info asynchronously, WorldEdit version through its consuming event and CPlots maintenance status for a synthetic survival non-OP player with real online LP contexts and only three CSE grants. It verifies blocked siblings before native events, absence of native LP write permission, revocation, native denials and unchanged CPlots creative/packet authority. The fixture initializes WorldEdit's online-player snapshot for this synthetic actor. It does not connect a graphical client or edit a production world.

Additional tests cover native metadata, aliases, optional brush arguments, UUIDs/selectors, tree filtering, chat-slash offsets, suggestions and permission cleanup. See [release verification](VERIFICATION.md), [native server results](../verification/mod-adapters/server-results.json) and the [static inventory](../verification/mod-adapters/command-audit.json).

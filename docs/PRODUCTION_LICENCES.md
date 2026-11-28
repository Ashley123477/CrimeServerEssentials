# Plot production licences

Version 0.7.14 adds a server-side licence service in **CrimeServerEssentials**. CPlots remains a separate mod with CEconomy as its required dependency. CPlots and CEconomy gain no dependency on CSE, LuckPerms or AE2. CSE's optional adapter reads CPlots' canonical plot leases and current team members, including plots whose protector/rent-acceptor chunks are unloaded.

## Default behavior

An Inscriber using any of the four circuit presses requires `crimeserveressentials.licence.ae2_processors`. Its plot's team owner **or any current teammate** can supply that permission, including offline players. Invitations, allies, visitors and the person feeding the machine do not supply it. One qualifying member licenses all matching machines in that plot. Products can be shared or traded.

No ownership, licence grant or component is saved on the Inscriber or press. Checks use the machine's current position and dimension. Wilderness, vacant plots and missing ownership/permission data deny restricted processing. The highest-priority non-global plot wins, including when vacant; the adapter does not borrow permission from a lower-priority plot underneath it.

Denied processing pauses before progress, energy/input consumption or output creation, including AE2's final smash phase. Contents and existing in-memory progress are preserved; the machine retries through AE2's scheduler and resumes automatically. AE2's own persistence behavior still governs progress across restart. Completed items are not confiscated. Unrestricted recipes, including dust production and final processor assembly without the four presses, keep working.

Offline users load asynchronously, so an initial lookup can briefly pause a machine. Queries use LuckPerms' **static/server contexts for everyone**, online and offline. Grant licences globally or in the server context; player-location, gamemode and online-only contexts do not authorize production. Normal inherited permissions, denials and temporary permissions use LuckPerms' resolution. OP/creative mode and command grants do not supply a production licence.

Team/plot snapshots and per-plot permission decisions refresh on the next server tick. Machines enforce those decisions at their next processing step. Loads are bounded to 32 concurrent requests and 4096 retained entries, with failure backoff and idle cleanup. Unresolved members deny permission while waiting; the server thread never waits for storage.

## Quest and purchase grants

District quest rewards and a licence-shop purchase should grant the same node. From console:

```text
lp user <player-name-or-UUID> permission set crimeserveressentials.licence.ae2_processors true
```

Use the equivalent server-defined FTB command reward with your quest system's player substitution. Configure the actual district quest and shop separately: this release does not pick a quest, price or purchase/refund policy. The licence gives no player command access.

## Configuration

Startup generates `config/crime/crimeserveressentials-licences.json`:

```json
{
  "schema": 1,
  "enabled": true,
  "licences": {
    "ae2_processors": "crimeserveressentials.licence.ae2_processors"
  },
  "rules": [
    {
      "id": "ae2_processor_presses",
      "adapter": "ae2:inscriber",
      "licence": "ae2_processors",
      "machines": ["ae2:inscriber"],
      "inputs": [
        "ae2:logic_processor_press",
        "ae2:calculation_processor_press",
        "ae2:engineering_processor_press",
        "ae2:silicon_press"
      ]
    }
  ]
}
```

Add licence IDs/permission nodes to `licences`, then add rules referring to them. `machines` accepts block IDs or `#block_tags`; `inputs` and `outputs` accept item IDs or `#item_tags`. Within a field any selector can match; across populated fields every field must match. Omitted fields impose no condition. Every matching rule is enforced, so overlapping rules can require multiple licences, supplied by different teammates.

Empty selector lists, unknown fields, unknown licences and unregistered/unsupported adapters are rejected. IDs/tags must refer to actual installed content; absent IDs and empty tags match nothing. Setting `enabled` to false disables all configured restrictions after reload. Invalid reloads retain the previous policy; invalid startup policy prevents an unprotected startup.

```text
/cslicence status
/cslicence check <x> <y> <z>
/cslicence reload
```

`check` diagnoses a loaded Inscriber using its current inputs/recipe, or an ordinary whole-machine tick rule. It does not load chunks. Addon-specific behavior needs that addon's diagnostics. `/csessentials reload` also reloads licences. JSON reload and datapack tag synchronization invalidate policy caches.

Console can administer these commands. Players need `crimeserveressentials.command.cslicence` or an individual branch such as `crimeserveressentials.command.cslicence.check`. `crimeserveressentials.licence.admin` supplies the native feature permission but the normal command gate still applies. Neither administrative permission grants production rights.

## Included adapters

| Adapter | Action | Selectors |
| --- | --- | --- |
| `ae2:inscriber` | Inscriber processing, including grid-driven automation | Machines, inputs, pending recipe outputs |
| `crimeserveressentials:block_entity_tick` | Entire ordinary block-entity server tick | Machines only |
| `crimeserveressentials:item_use` | Player right-click item/block/entity interactions | Held item as input; optionally targeted block as machine |

For example, after adding a `smelting` licence, this rule pauses ordinary furnaces without it:

```json
{
  "id": "licensed_furnaces",
  "adapter": "crimeserveressentials:block_entity_tick",
  "licence": "smelting",
  "machines": ["minecraft:furnace", "minecraft:blast_furnace"]
}
```

Whole-machine rules freeze the entire tick, including maintenance/cooling. Reactors and similar machines need a processing-specific adapter that preserves safety behavior. External capabilities may still accept/extract items while ticks are paused. Grid-driven and centrally scheduled machines may bypass ordinary block ticks; AE2 needs its dedicated adapter.

Right-click rules restrict those interactions, **not item possession or every possible item effect**. They do not inspect arbitrary custom GUI packets, passive effects, attacks or automated recipes. Use a processing adapter for an item inside a machine. Additional JSON entries alone cannot intercept arbitrary mod internals or discover a multiblock's footprint.

## Java extension API and multiblocks

Compile an addon against the CSE JAR as `compileOnly` and declare the addon dependent on CSE. Never add that dependency to CPlots. Public types live in `uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi`; their signatures contain Minecraft types and no CPlots, CEconomy, AE2 or LuckPerms types.

Register in common setup, before server startup/config validation:

```java
LicenceApi.registerAdapter(ResourceLocation.parse("yourmod:processing"),
    new LicenceApi.Capabilities(true, true, true)); // inputs, outputs, multiblock
```

Check at the actual processing method on the server thread:

```java
var decision = LicenceApi.check(new LicenceApi.Process(
    serverLevel,
    ResourceLocation.parse("yourmod:processing"),
    controllerBlockId,
    controllerPos,
    allStructurePositions,
    recipeInputs,
    recipeOutputs
));
if (!decision.allowed()) {
    return; // skip production; preserve cooling/maintenance separately
}
// Perform the normal production step.
```

Check **before progress/energy/input consumption and before output creation**, including delayed completion. Retry after denial, and do not count paused time as catch-up production. Item stacks are borrowed read-only for this synchronous call. The adapter must supply every occupied block in the current structure, including after rebuilding, moving or resizing. Footprints must contain 1–65536 positions and include the controller. All positions must resolve to the **same occupied plot**, even if neighboring plots both have licences. The service discovers neither the shape nor the production methods of another mod.

Calls deny when the service is unavailable or the adapter is unknown. Known adapters with no matching enabled rule allow processing. Registering capabilities does not install processing interception: the addon must call this API at every production path. The included native adapter is verified against AE2 19.2.18 and the plot reader against CPlots 1.0.30; versions outside declared ranges require review.

## Verification and builds

Policy tests cover owner/member permissions, revocation, membership removal, outsiders, wilderness, multiple licences, shared per-tick checks, output rules, configuration errors and multiblock boundaries. Loader tests cover nonblocking offline loading, static-context parity, denial/revocation, bounded requests, failure retry and cleanup. The dedicated-server fixture in `verification/licences` runs actual AE2, CPlots, CEconomy and LuckPerms. Its outcomes are saved in `verification/licences/server-results.json`. Production data is not edited and QA classes are not bundled.

The build uses AE2 19.2.18 and CPlots 1.0.30 as compile-only adapter inputs, never bundled dependencies. The default AE2 input is the workspace's local server reference; override it with `-PlicenceModsDir=<directory>`. The CPlots input defaults to `../LATEST BUILT JARS/cplots-1.0.30.jar`; override it with `-PcplotsAdapterJar=<jar>`.

The full 0.7.14 suite passed 578 tests with one existing skip. Both native licence and optional-mod-absence server fixtures passed. See [release verification](VERIFICATION.md) for the evidence and exact coverage.

# Modded server audit and recovery

The Audit module adds `/csaudit` to dedicated NeoForge 1.21.1 servers. It records registry names, block properties, complete block-entity NBT and item data components, including modded items. It is independent of the Essentials and Chat module switches. No client installation is required for audit commands.

## Coverage

| Action | Recorded information |
| --- | --- |
| `block` | Before/after state and block-entity data; player break, placement and item interactions, plus unattributed block type changes from explosions, fire, fluids and automation using `Level.setBlock` |
| `block_entity` | Before/after NBT of dirty block entities: containers, machine inventories/settings and signs; sampled every 20 ticks by default |
| `inventory_slot`, `container_slot`, `cursor` | Actual changes from server menu clicks, including shift-click, number-key swaps and dragging handled by the normal menu; item components, menu class and slot index |
| `container_open`, `container_close` | Menu class, player and player location |
| `item_drop`, `item_pickup` | Item components and count; pickup records the difference between original and remaining stacks |
| `death` | Victim UUID/type, damage kind and attributed damaging entity where available |
| `login`, `logout` | Account UUID/name, location and timestamp |
| `wallet`, `bank`, `ender_bank` | Actual integer balances before/after and signed delta through CEconomy currency setters; no-op mutations are omitted |
| `trade_buy`, `trade_sell` | Completed CEconomy trading-post transactions: actual price, item components, count, post coordinates, owner name, admin mode and catalog file key |
| `economy_block` | Before/after CEconomy block data for bank/trading-post packets, including successful price, amount, item and mode edits |
| `rollback`, `restore` | Applied recovery changes, staff identity and recovery batch UUID |
| `rollback_intent`, `restore_intent` | Durable recovery instructions saved before any world changes |

Records from one nested player action share a transaction UUID. Deposit/withdraw packets wrap the work **on the server thread**, including queued payload handling. Currency-helper transfers also link both balance legs, including transfers invoked by other mods. Trade helpers establish their own player context for direct API callers. CEconomy integration is optional. CEconomy 1.0.23 ordinary trades use a dedicated service hook, which snapshots the price, item, quantity and direction before the trade updates stock or dynamic pricing, and records a receipt only after the service reports success. Rejected trades do not create success records. The legacy trade-event hooks remain available for older CEconomy versions without requiring events that 1.0.23 relocated. Matching-provider/quoted trades are outside this ordinary-trade receipt adapter; their currency changes still pass through the audited setters. See [current compatibility verification](VERIFICATION.md).

Actors come from the actual action context. Automation, delayed changes without a retained player context, and multiple differing action contexts merged at one position in a tick use `#environment`; nearby players are never blamed. A detached currency inventory with no known bank/holder is still logged under dimension `#unlocated`, coordinates `0,0,0`, with a location-unavailable detail. Those coordinates are a sentinel, not a real location. Bank getters associate their currency inventory with the physical bank. Ender banks retain their actual account holder.

This is API-based modded coverage, not a guarantee for every mod. A mod that edits chunk storage directly, changes a machine without marking it dirty, overrides menu clicks without invoking the base method, or stores money outside CEconomy's currency setters needs an explicit adapter. Natural property-only updates are omitted to reduce redstone/crop noise. Dirty block entities are sampled, so intermediate machine changes within a sampling interval are combined. Normal menu and money changes are individual records. Placement attempts that are reverted by protection mods before tick end do not become successful block records. Item-drop records describe the server-created drop; another mod can still cancel spawning it later.

## Staff permissions

Players, including OPs, need LuckPerms grants. Server console/RCON are trusted; command blocks are denied. Permission is checked during command execution, when asynchronous results return, and while recovery applies.

| Node | Access |
| --- | --- |
| `crimeserveressentials.audit.lookup` | Lookup, detailed records and storage status |
| `crimeserveressentials.audit.inspect` | Click-to-inspect toggle |
| `crimeserveressentials.audit.rollback` | Rollback previews and applying the actor's own preview |
| `crimeserveressentials.audit.restore` | Restore/recovery previews and applying the actor's own preview |
| `crimeserveressentials.audit.purge` | Preview and confirm permanent deletion of older audit records |

```text
lp group staff permission set crimeserveressentials.audit.lookup true
lp group staff permission set crimeserveressentials.audit.inspect true
lp group admin permission set crimeserveressentials.audit.rollback true
lp group admin permission set crimeserveressentials.audit.restore true
```

## Investigation

```text
/csaudit inspect
/csaudit lookup
/csaudit lookup scope:block time:1440
/csaudit lookup scope:chunk time:120 user:Alice
/csaudit lookup scope:all time:1440 action:wallet user:Alice page:1
/csaudit lookup scope:all action:bank dimension:minecraft:overworld
/csaudit lookup scope:all tx:<transaction-UUID> time:1440
/csaudit show <record-id>
/csaudit status
```

`time` is minutes, default 60; pages contain five records, newest first, with clickable Previous/Next navigation. Valid scopes are `block` (block you look at within eight blocks), `chunk` (the chunk you stand in, default) and `all` (all dimensions unless `dimension:` is supplied). `user:` accepts an exact account name, case-insensitively, or UUID. `action:` accepts the action names above. `tx:` selects a shared transaction or recovery batch. Inspector clicks show up to five records at the selected block, with no time limit, and cancel that click's normal block action. Inspect again to turn it off; logout clears it. Each record shows the actor, readable action, UTC time and location. Click Details for that record; hover Before/After to inspect abbreviated snapshots. Complete values remain in the database. `/csaudit status` presents storage health, session writes, queued work and separate storage/capture error counts.

## Rollback and restore

```text
/csaudit rollback block
/csaudit rollback block 120 Alice
/csaudit rollback chunk 60 Alice
/csaudit rollback at 100 64 -25 120 Alice
/csaudit confirm <preview-token>
/csaudit cancel

/csaudit restore <rollback-batch-UUID>
/csaudit restore block <rollback-batch-UUID>
/csaudit restore chunk <rollback-batch-UUID>
/csaudit restore at <rollback-batch-UUID> 100 64 -25
/csaudit confirm <new-preview-token>
```

Rollback defaults to the last hour and all actors in the selected scope. `at` handles air positions, destroyed blocks and console use in the command source's dimension; relative coordinates work normally. Chunk scope includes the entire height of the **one chunk you stand in**. Restore without a scope restores the applied entries in the original batch; `block`, `chunk` and `at` restrict that batch further. Restore does not replay unrelated world history.

Every recovery requires its own preview token, valid for two minutes and usable only by the creator. The preview reports eligible blocks, conflicts/unloaded locations and protected entries. Moving afterwards does not change the preview's selected locations. Reload clears previews. Logout and server shutdown clear session state. Applying runs at a combined maximum of 32 blocks per tick across all jobs; another operation for the same actor is refused while one is running. `/csaudit cancel` also stops your pending/running recovery and discards late recovery/purge preview responses; already applied changes remain recorded and can be restored.

Recovery rejects oversized requests rather than truncating them. It only processes loaded chunks inside the world border. Discontinuous selected history, missing registry entries/properties, mismatched block-entity data and changed current state are rejected. Current state/NBT and permissions are checked again immediately before each write, so a new edit after preview is not silently overwritten. An API write failure attempts to put the original block back. Any compensation failure is retained in the server error log.

Money, item movements and CEconomy blocks are **audit-only**. Block entities are also excluded from recovery by default because restoring a stocked chest, wallet-containing bank or multiblock machine independently of moved items can duplicate value. `allowBlockEntityRollback=true` permits other block entities, preserves their full NBT, and requires an administrator who understands the specific mod's inventory and multiblock behavior. CEconomy blocks remain excluded even with this setting. Block-state recovery uses client updates without neighbor physics to limit collateral changes; fluids, redstone and connected/multiblock structures may require an administrator to update their surroundings afterwards. There is no automatic reversal of items already dropped by the original break.

## Persistence and operational limits

Data is stored in `<world>/crimeserveressentials/audit.sqlite`. SQLite uses WAL, full synchronous commits, parameterized queries and indexes for time, location, actor, action and transaction. New records immediately encode `details`, `before` and `after` as lossless UTF-8 blobs, using GZIP whenever it saves space; tiny values use a raw UTF-8 marker and empty values occupy an empty blob. Searchable metadata remains plain and indexed. Compression and decompression run on the bounded database worker, including reads for details and recovery. World/item snapshots are captured on the game thread. Queue overflow, serialization failures and database errors are logged and counted in `/csaudit status`. Recovery refuses to start or continue while storage/capture status is unhealthy. Normal gameplay continues on an audit failure; the system does not claim that every action was saved.

Existing text records remain readable while they convert in background batches of 16, yielding between batches to queued writes/queries. IDs, timestamps, transactions and decoded payloads are preserved. Conversion resumes after restart if shutdown or a saturated queue interrupts it. Payloads are bounded at 64 MiB per field; legacy values that cannot be encoded losslessly within that bound remain in their original text format and are reported as skipped. `/csaudit status` reports conversion progress. The `payload_format` column distinguishes legacy text (`0`) from encoded blobs (`1`); direct SQLite readers must decode blobs rather than treating them as text. Compression does not introduce automatic audit retention and does not change inventory snapshot retention.

Normal shutdown drains queued writes for up to 30 seconds. Ordinary event writes may be lost if the process dies before the worker commits. Recovery intents are committed **before** changing any block. Minecraft world saves and SQLite commits are separate; this is not a crash-atomic world database. Following a crash with incomplete applied records, an administrator can explicitly preview `/csaudit recover <rollback-batch-UUID>` using the durable intents; it only proposes inverse changes where current snapshots match the intended rollback state. This recovery mode can include an unperformed intent if the world independently reached exactly that state, so use it only for a known interrupted batch and review the preview.

History is retained indefinitely; monitor database growth. Back up the world and database together while the server is stopped, or use a SQLite-aware backup that includes WAL state. Do not copy only the main SQLite file from a running server.

## Manual history purge (0.5.14)

```text
/csaudit purge 7d
/csaudit purge 1m
/csaudit purge 6m
/csaudit purge 1y
/csaudit purge confirm <preview-token>
/csaudit purge cancel
```

Purge deletes audit records **older than** the selected age across every player and dimension. `7d` is seven days; `1m` and `6m` mean one/six calendar months, and `1y` means one calendar year, calculated in UTC with month-end/leap-year adjustment. Records exactly on the cutoff are retained. The preview prints the precise cutoff and eligible record count; it never deletes anything by itself. Grant `crimeserveressentials.audit.purge` explicitly through LuckPerms; lookup or rollback access alone does not grant deletion. Console/RCON are trusted and can use the same preview/confirmation flow.

Confirmation is creator-only, one-use, valid for two minutes and rechecks permissions/connection immediately before the database worker starts deletion. The cutoff and maximum record ID are frozen at preview time, so newly recorded events are not swept into an old confirmation. Shared transactions and recovery batches are never split: older rows linked to records on/after the cutoff, or beyond the frozen ID boundary, are protected. If the eligible selection changes after preview, deletion is refused and requires a fresh preview. Reload, logout and cancel invalidate outstanding previews, including database responses still pending or waiting on the server thread. `/csaudit purge cancel` affects only your purge previews; other staff members' requests, your recovery previews and fresh requests remain independent. An already-confirmed purge cannot be cancelled.

Purge is refused while recovery operations are pending/running, and recovery cannot start while purge runs. Confirmation clears existing recovery/purge previews and invalidates outstanding asynchronous previews. Eligible rows are deleted in one database transaction alongside a durable `audit_purges` entry recording staff UUID/name (or console identity), cutoff, ID boundary and removed count. A console log reports completed purges. The small purge history table has no automatic retention and is outside the deleted activity history.

Deletion is permanent and can remove old rollback/restore intents and applied batches, making those batches unavailable for later recovery. It does not change blocks, inventories, inventory snapshots, or their separate 90-day retention. Large purges can occupy the database worker and delay queued audit writes; inspect status afterwards.

SQLite reuses freed pages after compression/deletion. New audit databases enable incremental free-page reclamation, and purge requests bounded reclamation after committing. An older database created without auto-vacuum can retain its allocated file size even after records shrink or are deleted; reclaiming all physical disk space requires SQLite `VACUUM` maintenance while the server is stopped. No full online vacuum is automatically launched.

Generated `config/crime/crimeserveressentials-common.toml` settings:

```toml
[modules]
audit = true

[audit]
naturalBlockChanges = true
allowBlockEntityRollback = false
queueCapacity = 20000
bufferMiB = 64
rollbackRecordLimit = 2000
blockEntitySampleTicks = 20
```

Module enablement, queue capacity and bufferMiB require a restart. Other audit settings are read live. `/csessentials reload` clears outstanding previews alongside the other module reloads.

The pending payload budget estimates UTF-16 strings plus record overhead across staged tick events and queued/active database writes. Reservations remain held during retries, and release on completion, exhausted retry or queue rejection. If a later leg of a staged shared transaction cannot fit the memory or per-tick record budget, every accepted leg of that transaction is removed from normal history. Later legs in the same tick are rejected too. Bounded quarantine metadata records its transaction ID, observed record count and reason; the rejected payload is not retained in memory. Empty transaction IDs are independent records. If the 1024-entry rejection metadata limit is reached, the entire remaining staged tick is rejected rather than publishing partial groups. This is transaction admission within a staged tick/batch, not a multi-tick transaction protocol for third-party mods.

The budget bounds retained event payload estimates; it is not a limit on total JVM memory, block-entity baselines, query results or compression workspace. Admission failures increment protection health failures. `/csaudit status` shows budget use, retry activity and unreviewed quarantine count; doctor also warns at 75% of the budget.

Before inserting a batch, malformed or oversized payloads reject their entire shared transaction within that batch. Empty transaction IDs are independent records. Other valid transactions retain their original insertion order and commit. Rejected transactions are recorded in the same database's `audit_quarantine` table, with reason, time, transaction ID, record count and a versioned UTF-16 binary payload preserving even malformed surrogate code units. Quarantine is excluded from normal lookups and recovery; normal audit records are never replaced with truncated payloads. The append still reports a failure so callers requiring a durable recovery intent do not proceed.

Quarantine retains at most 1000 entries and 64 MiB of binary payload, with an 8 MiB limit per transaction. Oversized transactions or a full byte budget retain failure metadata with a NULL payload; a full entry budget logs the rejected transaction ID/count instead. No old quarantine evidence is silently evicted. Quarantine is diagnostic recovery evidence, not an automatic replay queue, and does not guarantee recovery of records rejected under memory pressure.

## Failed-write retries and restart recovery

SQL append failures retry up to three times after the initial attempt, with 100/200/400 ms backoff on the database worker. Later writes stay behind that active retry, preserving batch order during transient recovery. Queries also wait behind the retry. No retry delay or filesystem work runs on the game thread. Malformed payloads and admission failures are quarantined and are not retried as valid records.

After a SQL failure, the worker attempts to save the immutable batch under `world/crimeserveressentials/audit-retry/<batch-UUID>.pending`. Each journal is versioned, checksummed and atomically published after forcing its file contents to storage. SQLite records the batch identity in the same commit as its audit/quarantine records. A leftover journal after an uncertain commit or interrupted cleanup is replayed without duplicating records. Completed markers are removed in later successful batch transactions. Pending files replay automatically after restart, one batch at a time within the configured memory budget, without enqueuing the entire journal. Startup first validates all files before cleaning commit markers; decoded payloads are retained only for the current batch. Corrupt, oversized or over-budget evidence is preserved and reported instead of silently discarded.

The journal is limited to 128 files and 64 MiB total. A batch exceeding that evidence limit cannot be journaled. If the world volume cannot store either SQLite writes or the journal, no durable recovery guarantee is possible; failure counters and server logs report it. After retry exhaustion, the caller receives failure and its memory reservation is released; any saved journal remains for restart. History sorts by event time, then a persisted event sequence, with insertion ID as a final tie-breaker. The sequence survives retries and restart, keeping equal-timestamp rollback chains in order even when a failed older batch replays after newer committed history. Existing database rows retain their insertion order on upgrade. Version 1 journals remain readable and use file modification time as a best-effort replay order; their original equal-timestamp order cannot be reconstructed when that information was never recorded. Purge is refused while retry evidence is pending, preventing later replay from restoring purged history; unhealthy storage also blocks recovery actions. Events still queued only in memory at an abrupt crash can also be lost. These are bounds on recovery, not crash-atomic Minecraft world transactions. Back up pending files together with the world and SQLite/WAL files; do not delete them to silence a warning. Session failure counters remain after a successful retry.

## Quarantine administration

All permissions below have the `crimeserveressentials.` prefix, require explicit grants, and are rechecked at execution. Export/acknowledgement require view as well. Queued mutations recheck current permission, server/session identity and reload generation immediately before applying; reload invalidates pending administration.

| Command | Permission suffix | Behaviour |
| --- | --- | --- |
| `/csaudit quarantine list [page]` | `audit.quarantine.view` | Show unreviewed metadata, eight entries per page |
| `/csaudit quarantine all [page]` | `audit.quarantine.view` | Include acknowledged entries and attributed reviews |
| `/csaudit quarantine export <id>` | `audit.quarantine.view`, `audit.quarantine.export` | Export metadata and the original binary payload when present |
| `/csaudit quarantine acknowledge <id> <reason>` | `audit.quarantine.view`, `audit.quarantine.acknowledge` | Record a one-time review with actor name/UUID, timestamp and a 1–256-character reason |

Export ZIPs live in `world/crimeserveressentials/audit-exports/` under generated filenames. `metadata.json` explains omissions; `payload.cseq`, when present, uses the `AuditQuarantine` UTF-16 v1 codec and preserves even malformed string code units. The command reports a SHA-256 digest. Exporting never restores evidence into normal history. The export directory is bounded to 128 files and 64 MiB (conservative raw-size admission); archive exports elsewhere before requesting more. Staff can issue at most one pending request and one new request per second.

Acknowledgement preserves the original payload and metadata, cannot overwrite an earlier review, and removes that entry from the unreviewed health count. Historical session failure counters still require a restart to clear. Acknowledged evidence still counts toward the quarantine storage limits and is not automatically deleted; export/archive and perform backed-up SQLite maintenance while stopped if those limits are reached. No new permission grants ordinary lookup, purge, rollback, restore or arbitrary filesystem access.

## Verification

```powershell
.\gradlew.bat build --project-cache-dir .gradle-audit --init-script verification/audit-build.init.gradle
.\gradlew.bat test --tests '*module.audit.*' --project-cache-dir .gradle-audit --init-script verification/audit-build.init.gradle '-PauditIntegrationJar=C:/path/to/ceconomy-1.0.6.jar'
```

The verification init script and project cache option isolate outputs in `build-audit` and incremental compiler state in `.gradle-audit` when multiple chats are editing/building this workspace. The integration-JAR property affects tests only; CEconomy is never bundled. Automated coverage includes SQLite restart persistence, negative chunk coordinates, transaction linking, SQL injection inputs, permission revocation, modded NBT comparison, reverted placements, dirty-container capture, actual CEconomy setter injection, history continuity, recovery conflicts and compensating failed writes.

Before live deployment, test the target modpack on a copied world: protected/denied placement, chest shift-click and drag, hopper/machine changes, wallets in hands/inventory/Curios, bank and ender-bank deposits/withdrawals, paid/free/admin/bulk trades and failures, trade settings, chunk boundaries, multiple dimensions, server restart, concurrent staff previews, permission revocation during recovery, and crash recovery. Check `/csaudit status` and transaction IDs against the actual balances and inventories.

Historical 0.5.0 verification: `build-audit/libs/crimeserveressentials-0.5.0.jar` passed **152 tests with one skipped** with CEconomy 1.0.6, including all **19 audit tests**. Without CEconomy, that release passed **149 tests with four skipped**.

The earlier 0.5.3 verification on 9 October 2026 passed **194 regression tests with one skipped**, followed by **33 real multiplayer/audit stages** using two separate clients. Coverage includes player-attributed block changes, actual chest/inventory/cursor packets, inspector cancellation, automation snapshots, network lookup, cross-player token rejection, rollback/restore, post-preview conflicts, protected chest refusal and actual CEconomy balance mutations. Audit reported zero storage/capture failures. An orderly restart verified prior records and SQLite integrity; the database summary contained 109 records including restart activity. See [verification setup, evidence and remaining limits](VERIFICATION.md). The copied-world production-modpack scenarios above still extend beyond this isolated integration set.


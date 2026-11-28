# Inventory snapshots — 0.6.1

The independent `modules.snapshots=true` module captures each online player's inventory every **15 minutes**, saving a new snapshot only when its contents or slot layout differ from their latest saved snapshot. The first check happens after login. Automatic captures are staggered at a maximum of one player per server tick; the next check is 15 minutes after that player's capture. Slow ticks or a busy worker can delay a check. Offline players are not periodically captured.

Every snapshot includes all 36 hotbar/main inventory slots, four armour slots, offhand, and all available Curios equipment and cosmetic slots, including empty slots. Item counts and serializable data components are retained. Curios is optional. Ender chests, open workstation/container contents, the carried cursor stack, XP, health and unrelated player attachments are outside the snapshot. Item components can include nested storage when its mod serializes that storage on the item; external inventories need a separate adapter.

## Additional recovery points

With the snapshot module enabled, `[snapshots] beforeDeath=true` captures an inventory before normal death drops, labelled `before_death`. It forces a separate record even when unchanged. `deathCooldownSeconds=30` limits repeated death captures per UUID within the server session. This does not close containers, include the cursor, cancel death or guarantee a successful commit before a crash. Cancelled death events are not normally captured. Ordinary death/drop behavior continues.

`[snapshots] beforeClearInventory=true` requires a committed `before_clearinventory` backup before confirmed `/clearinventory` deletion. The clear waits asynchronously, then rechecks the issuing staff member's permission/session, the target's session/alive state, confirmation expiry and unchanged inventory. A failed backup or stale state cancels deletion. Success includes the recovery backup ID. These safety backups bypass the death cooldown and retain the normal 90-day retention and guarded restore rules. Only one event safety backup per player may be pending; a concurrent request is refused.

Both options default to true and may be disabled independently. Disabling the snapshot module also disables these hooks. Trash, XP, ender chests and destructive actions from other mods are not added to this coverage. Recovery can duplicate dropped items, so staff should review what remains in the world before restoring. See the [upgrade guide](UPGRADING.md).

## Storage and performance

Snapshots are stored in `<world>/crimeserveressentials/inventory-snapshots.sqlite`, independent of the existing audit database. Complete binary NBT is GZIP-compressed immediately. Compression, decompression and SQLite writes run on one bounded background worker; copying and item serialization use the server thread because live Minecraft/Curios inventories cannot safely be read off-thread. `/snapshots status` shows queue/buffer usage and last/maximum server-thread capture milliseconds. This is not a guarantee about performance with every modded item: measure on the actual modpack.

Identical periodic checks update the latest snapshot's **last checked** timestamp without saving another payload. That timestamp confirms the same contents at that check, not continuous inventory history between checks. Changed snapshots and safety backups are retained for **90 days after their last verification**. A currently unchanged inventory can therefore reuse an older snapshot while maintaining a recent verification timestamp. Checks during a player's absence are not inferred. Expired records are unavailable to commands immediately; deletion runs on startup and hourly. Free SQLite pages are reused, with bounded incremental reclamation; the file does not necessarily shrink immediately after deletion. There is no hard database size cap.

The worker accepts at most 128 waiting requests, with a 64 MiB decoded NBT budget for pending saves and a 16 MiB decoded allocation limit per snapshot. Oversized, unreadable or non-losslessly serializable snapshots are rejected and logged. Failed or rejected periodic saves do not block gameplay; status reports failures and the next scheduled check retries. An ordinary process crash can lose a queued snapshot. Shutdown drains accepted work for up to 30 seconds.

## Permissions

All players, including OPs, need LuckPerms grants. View is required alongside restore/copy. Console/RCON can list snapshots and read status; viewing menus and restoration/copy confirmation require a player.

| Permission | Allows |
| --- | --- |
| `crimeserveressentials.snapshots.view` | List, read-only view, status and navigation |
| `crimeserveressentials.snapshots.restore` | Preview and confirm replacement of the original player's contents |
| `crimeserveressentials.snapshots.copy` | Preview and confirm replacement of your own contents with a duplicate |

```text
lp group staff permission set crimeserveressentials.snapshots.view true
lp group admin permission set crimeserveressentials.snapshots.restore true
lp group admin permission set crimeserveressentials.snapshots.copy true
```

Module enablement requires a server restart. Interval and retention are fixed at 15 minutes/90 days in this implementation. No client mod is needed; updated CSE clients additionally receive descriptive slot labels in the viewer.

## Commands

```text
/snapshots list Calemi
/snapshots list Calemi 27
/snapshots list Calemi 27 2
/snapshots history Calemi 2
/snapshots view 123
/snapshots view 123 2
/snapshots restore 123
/snapshots copy 123
/snapshots confirm <preview-token>
/snapshots cancel
/snapshots status
```

List accepts an account name or UUID. Prefer UUID when names have changed or are shared by historical accounts. Online names resolve to the current player's UUID. `daysAgo` is 0–89 and selects the rolling 24-hour window ending that many days ago; omitting it lists the retained history. `history` selects a page across all retained history. Pages show eight snapshots with exact UTC capture and last-checked times, compressed payload size, reason and clickable View/navigation buttons. An unchanged snapshot whose capture/check timestamps span the window is also listed as a possible recovery point; intervening inventory activity is not reconstructed.

View opens a **read-only** six-row inventory, with additional pages for Curios. Slot order is hotbar, main inventory, boots, leggings, chestplate, helmet, offhand, then Curios types sorted by identifier with equipped slots before cosmetic slots. Clickable chat buttons navigate pages and preview restore/copy. Missing item/component definitions reject decoding; no partial item recovery silently discards components.

Restore targets the snapshot owner's UUID. Copy targets the staff member executing the command. **Both replace the entire included inventory and Curios contents**, rather than adding items to spare slots. Copy intentionally duplicates items, is separately permissioned, and is recorded in the snapshot action history. The original player's contents are unaffected by a copy to someone else.

The recipient must be **online and alive**, with the same named Curios layout and slot counts as the snapshot. Invalid Curios items or missing/changed slot layouts reject the operation before writing anything; they are never dropped into the world as overflow. Offline restore is not supported because live Curios handlers are required to validate and apply equipment safely.

Each operation previews the number of changed slots and requires a creator-only, one-use confirmation valid for two minutes. The recipient's open menu is closed before preview/confirmation, returning its cursor/inputs normally. Reload and logout clear previews. `/snapshots cancel` and reload also invalidate confirmed operations waiting on their durable backup and discard late preview responses. Cancellation is rechecked immediately before inventory writes. A backup/intent already committed remains available, and a cancelled outcome is recorded; cancelling does not undo an operation already applied. Permissions, online session identity, expiry, slot validity and current contents are checked again after the durable backup is committed. Any change since preview cancels the operation. Only one apply may run per recipient.

Before replacing items, a **new compressed safety backup** (`before_restore`/`before_copy`) and an action intent with staff/recipient UUIDs are committed. Success reports the backup ID; it can be viewed and restored using the same commands. Applied, cancelled or failed outcomes are recorded in `snapshot_actions`. Setter failures attempt to put the original contents back; compensation failures are logged with the backup ID. Snapshot storage and Minecraft world/player saves are separate, so this is not a crash-atomic inventory transaction. Back up the world and database together while stopped, or use a SQLite-aware backup including WAL state.

# Direct KubeJS asset synchronization

CrimeServerEssentials 0.7.15 synchronizes the server's actual `kubejs/assets` files into the client's actual `kubejs/assets` folder over the existing Minecraft connection. It does not generate or offer a server resource-pack ZIP, use HTTP hosting, or copy scripts. Install **0.7.15 on both server and clients**, with KubeJS installed on both.

## Joining and updates

The sync runs during NeoForge's configuration phase, before the player enters the world:

1. The server builds a bounded immutable snapshot and SHA-256 manifest off the game thread. It rescans on each connection, so asset edits are picked up on the next join without restarting the server.
2. The client hashes its actual local files off the render/network threads. Only missing or different files are requested. A changed timestamp alone does not cause a transfer; same-size content edits are detected.
3. Requested files arrive in bounded 32 KiB chunks. Each complete file must match its advertised size and SHA-256 before it is eligible to apply.
4. Verified files replace local files atomically, with originals backed up and an undo journal for interrupted applies. Previously managed removals are applied conservatively.
5. If file contents or managed deletions changed, CSE runs one normal Minecraft resource reload automatically and waits for its future to succeed. Only then does it acknowledge the configuration task and allow joining.
6. If no assets changed, there is no file-content transfer and no CSE-triggered resource reload. The small manifest/handshake still occurs. Cached files also load during ordinary Minecraft startup, so a subsequent launch and unchanged join need no extra reload.

Changes do not push to players who are already connected; they are applied on their next join. Texture/model changes still require a resource reload when changed, but players do not press F3+T themselves. This feature does not register new items/blocks or distribute `startup_scripts`, `client_scripts`, `server_scripts`, `data`, configs or mods. Those still need their normal distribution and reload/restart rules.

KubeJS's file resources are used directly. Namespaces, textures, translations and other resource consumers participate in Minecraft's normal reload. A mod which reads an asset only at startup or keeps its own independent cache may still require a restart or a dedicated adapter. Malformed resources retain the consuming mod's native error behavior; CSE does not repair their contents.

## Ownership and local files

The server's manifest determines the canonical bytes for each advertised path. Existing different client files at those paths are backed up before replacement. Identical existing files can be adopted without a download or reload.

When a path disappears from this server's manifest, CSE deletes it only when its ownership record belongs to this server and its current bytes still match the last synced hash. Unrelated local files, locally edited removed files, and paths currently owned by another server are preserved. Ownership for a preserved removed file is released. This is a managed-file sync, not an indiscriminate deletion of every extra client file.

Client metadata, verified staging and backups live under:

```text
config/crime/asset-sync/
  managed.json
  journal.json             # only while applying/recovering a batch
  staging/<local UUID>/
  history/<revision UUID>/before/<original asset path>
```

Backups remain available for manual recovery; this release does not automatically purge that history. Abandoned generated staging files are cleaned on subsequent sync recovery. Local directories with unrelated names are left alone. Failed downloads do not touch live assets. Apply failures attempt rollback; a recovery conflict retains the journal/backups and refuses the join instead of overwriting an unexpected local edit. If a completed write was not yet loaded when a connection failed, the client tracks that pending reload within the running game and retries it on a subsequent sync.

Synced files persist after disconnecting and are available to later launches and worlds. They are not isolated by the server while playing elsewhere. Metadata distinguishes ownership for deletion, but shared asset paths can be replaced by another server's advertised bytes. Use separate launcher instances when servers need incompatible KubeJS assets.

## Server settings

The dedicated server creates:

```text
config/crime/crimeserveressentials-asset-sync.json
```

```json
{
  "enabled": true,
  "serverId": "<generated persistent UUID>"
}
```

Keep `serverId` stable; it identifies the server's managed files across restarts. These settings take effect on server restart. With KubeJS present and sync enabled, clients lacking the asset-sync protocol are disconnected with an update message. With KubeJS absent or sync disabled, no asset configuration task is registered. Existing CSE gameplay payloads retain their previous protocol versions, but servers using this new feature require the new client.

No new dependency is added to KubeJS, CPlots or CEconomy. CSE uses KubeJS's folder and reload behavior without linking its classes into the shared network protocol. Integrated/single-player servers do not start the dedicated sync service and keep their local assets.

## Bounds and path handling

The current protocol limits are 4096 files, 16 MiB per file and 64 MiB total per snapshot. Manifests are paged, and only one requested chunk is outstanding per connection. The server permits eight concurrent configuration sessions, uses a bounded snapshot worker, and disconnects stalled transfers after five minutes without activity. The client has the same transfer timeout and its own independent size/path limits.

Paths must use Minecraft-compatible lowercase ASCII names. Absolute paths, traversal, backslashes, Windows device names, file/directory aliases, symbolic links and redirected/junction paths are rejected. Hidden/system metadata is excluded from server snapshots. Existing ZIP files inside the assets folder can be copied as individual files; their whole contents transfer when their file hash changes. CSE itself does not create a resource pack.

Invalid/oversized server assets refuse that connection's sync with a server-side diagnostic. Deploy related server asset changes together; a snapshot pins the bytes it read but cannot make an external administrator's multi-file deployment atomic. File writes and hashes never run on the main render thread or server tick thread.

## Verification

The focused tests cover delta selection, unchanged adoption, removals, local edits, separate server ownership, multi-chunk/empty files, integrity/order/replay failures, cancellation, rollback, interrupted rollback recovery, backups, corrupt state, path/link checks and bounded packet codecs.

The real multiplayer fixture under `verification/asset-sync` uses KubeJS 2101.7.2-build.377 and Rhino 2101.2.7-build.85. It checks initial download, unchanged reconnect, changed/new/deleted files, new namespaces, loaded resource bytes, valid PNG decoding, translations, chunked binary assets, untouched unrelated local files and a fresh client process using its persistent cache. Results and logs are retained alongside its fixture sources. Production client/server folders are not used for QA.

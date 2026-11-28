# Possible-alt monitoring

The server-only `alts` module records logins and checks exact connection addresses against retained login history. A match means **possible alt**, not proof that two accounts belong to the same person. Shared households, VPNs and ISP address sharing cause legitimate matches; changing addresses can hide real alts. There are no automatic punishments and no transitive links between accounts.

## Setup

`modules.alts=true` enables the module after a restart. Settings in `[alts]` are `retentionDays=90` and `alertCooldownMinutes=60`. Apply changes to these two settings with `/csessentials reload`. Cleanup runs on startup, hourly, before lookups/reviews and on login.

Behind a proxy, verify that your existing trusted forwarding integration exposes the real player's address to Minecraft's connection API. This module does not parse forwarding headers or trust arbitrary client-supplied addresses. Disable `modules.alts` until forwarding is verified, otherwise the proxy address may match every account.

Grant LuckPerms nodes explicitly (no OP fallback):

```
lp group admin permission set crimeserveressentials.alts.notify true
lp group admin permission set crimeserveressentials.alts.view true
lp group admin permission set crimeserveressentials.alts.review true
```

`notify` grants private alerts; `view` grants history; reviewing requires both `view` and `review`. The server console can use the commands.

## Commands

- `/alts <name|UUID> [page]`: matching accounts, UUIDs, latest shared-address detection in UTC, review status/note/reviewer and current online status. Ten results per page; click **Next page** for more. Names refer to the latest recorded name; ambiguous names require UUIDs.
- `/alts review <name|UUID> <other-name|UUID> <possible|confirmed|household> <note>`: review a recorded pairing with a required note of up to 256 characters. Reviews apply in both directions. `household` suppresses alerts for that pair. `possible` and `confirmed` allow alerts; changing a review resets its cooldown. The reviewing player's UUID (or `console`) is saved.

New pairings alert immediately. Repeated detections respect a persistent per-pair cooldown. Alerts go to the console and currently permitted online staff, with a clickable **View history** link. Shared-household pairs still retain evidence and remain searchable. Staff-only alerts are combined into one message per login; they never appear in public chat.

## Storage and operation

Data lives in `<world>/crimeserveressentials/alts/history.sqlite`; `address.key` is a randomly generated 32-byte HMAC key. The database stores UUIDs, latest names, login timestamps, HMAC-SHA256 address tokens, pair detections, cooldowns and a review audit trail. Raw IP addresses are never stored by this module or included in alerts/errors. This does not change Minecraft or other mods' logging. Protect and back up the key with the database; losing the key prevents monitoring from starting until the history/key are restored together or deliberately reset together.

Retention removes old login evidence and review audit entries. Pairings whose latest detection is older than the cutoff, their reviews, and unused stale account records are removed too. Active pairings keep their current review. Retention applies to live records; separately managed backups and SQLite free pages can retain deleted data.

Database initialization, writes, lookups and cleanup run on one background worker with a bounded 1,024-request queue. A full queue drops a request and emits a rate-limited console warning; commands report that the monitor is busy. Database failures are logged without exposing address tokens or review notes. Player login is never blocked or denied because monitoring fails. Shutdown drains accepted work for up to ten seconds; a forced process exit can lose pending requests.

SQLite JDBC is bundled in the mod's Jar-in-Jar dependencies; no separate database service or client installation is needed.

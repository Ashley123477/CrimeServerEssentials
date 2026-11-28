# Permission-based AFK kicking (0.3.0)

Manual `/afk` status is now also available under `crimeserveressentials.afk`, independently of the kick configuration. It announces status changes with a five-second per-player spam limit, automatically returns on movement/chat/interactions, and adds `[AFK]` to overhead labels for modded clients. Grant `crimeserveressentials.nametag.prefix` to show the named player's LuckPerms prefix there too. Manual AFK does not grant a kick exemption. See the current [command and nameplate guide](README.md); the saved `dist/afk` JAR described below predates these additions, so use the current `build/libs` JAR for them.

Server-only, Minecraft 1.21.1 / NeoForge 21.1.262, Java 21. AFK belongs to the Essentials module alongside fly, speed, heal, feed and repair. Chat remains a separate module. Uses the existing required LuckPerms integration (development dependency: NeoForge LuckPerms 5.4.140). No client mod, CalemiCrime integration or other Crime mod dependency is needed. No previous AFK implementation was present in this project.

## Install and configure

Install `dist/afk/crimeserveressentials-0.3.0.jar` (a saved copy of the successful `build/libs` output) with the NeoForge 1.21.1 build of LuckPerms. Replace the previous CrimeServerEssentials JAR rather than installing both versions. Existing installed servers and their properties are untouched.

In the server's `server.properties`, manually set:

```properties
player-idle-timeout=0
```

Restart the server after changing server.properties. Do not enable vanilla kicking with `/setidletimeout`: vanilla can independently kick exempt players. CrimeServerEssentials warns at startup, on Essentials reload and whenever the runtime vanilla timeout changes to a positive value. It never sets the vanilla timeout or writes server.properties. With zero, vanilla's idle-disconnect branch is disabled; other kicks such as connection timeouts and chat spam rules still apply.

The generated `config/crimeserveressentials-common.toml` includes these exact defaults:

```toml
[afk]
enabled = false
idleTimeoutMinutes = 15
warningBeforeSeconds = 60
warningMessage = "You are idle. Move or interact within {remaining_seconds} seconds to avoid being kicked."
kickMessage = "Kicked for being idle for {idle_minutes} minutes."
```

To enable a 10-minute limit with a 30-second warning:

```toml
[afk]
enabled = true
idleTimeoutMinutes = 10
warningBeforeSeconds = 30
warningMessage = "{player}, you have been idle for {idle_minutes} minutes. Act within {remaining_seconds} seconds."
kickMessage = "Disconnected after {idle_minutes} minutes of inactivity."
```

Use one `[afk]` table, replacing existing values. Timeout accepts integer minutes 1–10080. Warning accepts integer seconds 0–604800; 0 disables it, otherwise it is capped at timeout minus one second. Messages are plain text; supported placeholders are `{player}`, `{idle_minutes}` (whole elapsed minutes) and `{remaining_seconds}` (rounded up).

After edits run `/csessentials reload` in game or `csessentials reload` from the console, or restart the server. This shared command reloads every module, including disabled modules: Essentials AFK settings and Chat's tag catalog. All modules validate their new settings before any prepared settings are applied, so an invalid tag catalog also prevents an AFK timer reset. All five AFK fields must be present and valid. Module switches still require a restart. There are no separate AFK or Chat reload commands. AFK settings are snapshotted at startup and explicitly applied by the shared command, even if NeoForge's file watcher updates its own config view earlier. The existing `modules.utilities` config key controls the entire Essentials module (including AFK); its old name is retained for installed-config compatibility.

Every successful reload resets online players' idle timers and warnings, including enabling AFK or reducing the timeout. Login, reconnect and server startup also start fresh sessions. No idle state is saved between sessions. Disconnect removes tracking. Death and dimension changes preserve the UUID session; player-requested respawn counts as activity, server-driven recreation does not.

## LuckPerms permissions

Exemption: `crimeserveressentials.afk.exempt`. Administrative reload: `crimeserveressentials.reload`. OP status, creative/spectator mode and rank names grant nothing automatically. Only LuckPerms' resolved contextual decision determines exemption, including its inheritance, wildcards and explicit denials. Queries use the current online cache, including a second check immediately before disconnect. Missing LuckPerms users/contexts suspend kicking and refresh the grace period until reliable permission data returns.

Examples from the server console (prefix each with `/` in game):

```text
lp creategroup afkexempt
lp group afkexempt permission set crimeserveressentials.afk.exempt true
lp user Ashley parent add afkexempt
lp user Ashley permission set crimeserveressentials.afk.exempt false
lp user Ashley permission check crimeserveressentials.afk.exempt
lp user Ashley permission unset crimeserveressentials.afk.exempt
lp group staff permission set crimeserveressentials.reload true
```

The personal `false` is an explicit denial overriding the inherited exemption according to the provider's calculation; `unset` removes that personal override. Review contextual grants/denials with LuckPerms if using world/server contexts or customized inheritance rules. See [LuckPerms inheritance and negation rules](https://luckperms.net/wiki/Advanced-Setup) and [permission commands](https://luckperms.net/wiki/Permission-Commands).

Console and RCON can reload. Players require the reload node, checked for both command visibility and execution. Command blocks and arbitrary non-player command sources are denied by the existing permission service. Removing administrative permission after command parsing still prevents execution.

## Activity and warnings

Tracking uses `System.nanoTime()` differences, independent of system time changes. The server evaluates on its main thread each tick. Kicks occur at or after the deadline, depending on server tick timing. Warnings occur once per idle episode; genuine activity rearms them. Exempt players are never warned or kicked by this feature. If an exemption is revoked after the deadline, or a long server pause crosses the warning threshold, enabled warnings provide a fresh warning interval before kicking. The real idle duration remains intact for logging. With warnings disabled, an already-idle player whose exemption is revoked can be kicked at the next evaluation.

Activity sources were checked against the NeoForge-patched 1.21.1 `ServerGamePacketListenerImpl` and `ServerPlayer` sources:

* Changed player position or camera rotation in player movement packets counts. Constant position/rotation packets do not. Vertical falling alone does not count; a jump from the ground does.
* Active rider forward/sideways/jump input counts. Vehicle position packets alone never count, so passive minecart/boat travel does not extend the timer. Vehicle-driven camera yaw is compensated using the vehicle's turn; player camera changes while riding still count.
* Client-origin block actions, item use, item-slot selection, swing/attack, entity interaction, sneak/sprint actions, chat/commands, respawn requests, container clicks/buttons, recipe placement and sign edits count at vanilla's activity-reset call sites.
* Teleport acknowledgements, keepalives, damage, knockback, server broadcasts, server commands, passive inventory updates and direct server/mod calls to `resetLastActionTime()` do not count. Movement is ignored during pending teleports/dimension changes, while riding, while hurt, or while server horizontal velocity is present. Camera input and interactions remain usable during these conditions.

Server-authoritative position changes are not sampled as activity. The vanilla timer alone was insufficient because its interaction resets omit movement/look input; globally hooking its reset method would also count server/mod-generated resets. This feature hooks incoming vanilla handlers instead.

Limitations: 1.21.1 movement packets report resulting positions rather than keyboard input. The velocity/hurt/passenger filters deliberately err toward ignoring forced motion; voluntary movement during external motion can also be ignored until it subsides. Camera input/interactions still reset activity. A mod that simulates inbound player packets or applies unusual motion without server velocity metadata cannot be reliably distinguished from player input. Anti-AFK macros can imitate real input; this is not an anti-bot system. Custom mod networking interactions that bypass vanilla handlers need specific integration if they should count. Vanilla GUI close/book editing without another tracked interaction is not currently counted.

Each kick logs the player's real profile name and elapsed idle seconds/minutes. The disconnect screen uses the configured kick text.

## Verification and runtime checklist

Automated tests run inside NeoForge's dedicated-side JUnit runtime with LuckPerms present. They cover timing, single warnings, disabled warnings, late warning grace, monotonic counter wrap, exemption/revocation decisions, final permission recheck, activity rearming, reconnect/startup fallback, reload grace, read-only TOML parsing, message substitution, mocked disconnect calls, movement/looking filters and administrative permission revocation after parsing. The actual Minecraft packet-handler class is loaded and its required activity mixins are verified as transformed.

These tests use fake monotonic time and mocked players/server connections and permission results. They do **not** prove actual multiplayer disconnects or the live LuckPerms inheritance engine. A provider inheritance test is retained but disabled because NeoForge JUnit does not fire server startup and LuckPermsProvider is consequently unregistered. No installed server was launched or modified. The vanilla zero-timeout behavior is source-verified, not demonstrated with a connected client.

Before deployment, use a separate test server, the config above with `idleTimeoutMinutes = 1` and `warningBeforeSeconds = 10`, and two ordinary clients:

1. With `player-idle-timeout=0`, leave a non-exempt player still. Expect one warning near 50 seconds, disconnect near 60 seconds, configured text and a kick log.
2. Grant the exemption and remain still for at least two minutes; verify connection remains and no AFK warning is sent.
3. Grant a group exemption, then set the user's explicit exemption to `false`; confirm LuckPerms `permission check` resolves false and AFK applies. Remove the personal override and confirm inherited exemption returns.
4. Separately walk, jump, turn the camera, chat, run a command, break/use a block, use an item, attack/interact with an entity and click a container shortly before the deadline. Each should start a fresh idle interval.
5. Leave the player idle while another player/server teleports or damages them, updates their inventory or moves their vehicle without controls. Verify this does not keep them connected. Also check falling, water currents and knockback on the actual modpack.
6. Grant/revoke exemption while connected, including after the deadline. Confirm granted users remain connected and revocation follows the warning/grace rule without reconnecting. Exercise world-scoped permissions across dimensions if used.
7. Reconnect, restart the test server, reload unchanged settings, shorten the timeout and disable/re-enable using reload. Confirm a full fresh timeout each time. Invalid reloads must retain prior settings; unauthorized players/command blocks must be denied.
8. In the test server only, enable vanilla idle timeout and confirm the clear warning (startup/reload or runtime timeout change), then restore zero. With zero, the exemption test must remain connected beyond the old vanilla timeout. This feature never automatically disables vanilla.

Record actual client/modpack outcomes separately; none of these multiplayer checks were claimed as completed during development.

Build verification on 7 October 2026: `gradlew.bat build` succeeded with 81 passed tests and one explicitly skipped live-provider inheritance test. AFK warning and kick log lines were exercised in the mocked-server tests. These counts describe the shared project's suite at build time, including existing utility/chat tests. The JAR also includes concurrent chat work already present in the shared workspace; its optional client tags UI is unrelated to AFK, which requires no client installation. Two Minecraft formatted-text rendering type errors in that UI were fixed to allow the shared build to complete.

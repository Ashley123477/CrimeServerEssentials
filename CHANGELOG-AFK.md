# 0.3.0 AFK changes

* Add optional server-side AFK kicking within the Essentials module, with configurable idle minutes, warning interval and messages. Module composition is Essentials and Chat; AFK is an Essentials service.
* Reuse the required LuckPerms API for contextual `crimeserveressentials.afk.exempt` decisions, including explicit denials and online permission changes.
* Track monotonic per-login activity through vanilla action packets plus movement/look and rider input; exclude passive vehicle position and server-generated timer resets.
* Add `/csessentials reload`, restricted by `crimeserveressentials.reload`, to reload every module (Essentials AFK settings and Chat tags). Validate all modules before applying settings; successful reloads give online players fresh AFK timers. Remove separate module reload commands.
* Log kicks and warn about competing vanilla idle kicking. Document manual `player-idle-timeout=0`; never rewrite installed server properties.
* Add AFK regression coverage and NeoForge activity-mixin loading checks. See `AFK.md` for runtime test boundaries and the deployment checklist.

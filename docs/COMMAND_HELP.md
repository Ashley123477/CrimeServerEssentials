# Personal command guide and message styling

Current reference for 0.6.8. See [release changes](../CHANGELOG.md) and the [upgrade guide](UPGRADING.md).

## `/help` and `/help <mod> [page]`

`/help` and `/?` open an alphabetically sorted, clickable index of mods with commands you can use. Each row gives the mod name, its `/help <mod>` command and the number of available command entries. The index shows six groups per page; `/help 2` opens the second page of groups. Mods with no permitted commands are omitted. Tab completion suggests the available groups.

Click WorldEdit or run `/help worldedit` to open that mod's commands. `/help worldedit 2` continues its command list. `/help minecraft` shows vanilla commands. `/help csessentials` lists this mod's commands, including aliases and permitted subcommands; `/help csessentials 2` continues that list. Topic names `cse` and `crimeserveressentials` also work, without case sensitivity. Command pages contain six entries, descriptions, clickable syntax, Previous/Next links and a Mods button returning to the index.

Ownership comes from the loaded mods' Java module/package metadata, including commands registered as separate roots such as WorldEdit's `//set`. Aliases follow the target command's requirements and ownership; separately owned branches under shared roots can appear in their respective mod groups. Commands whose owner cannot be identified appear under Other commands (`/help other`). They retain their registered requirements.

Search with `/help fly`, `/help broadcast screen` or another command/description phrase. `/help worldedit set` searches within WorldEdit. Add a final page number to page through matches. A leading slash in the search is accepted. A final integer is interpreted as the page number; invalid pages and searches with no available matches give a concise error.

The command pages retain [EssentialsX's search/page convention](https://essentialsx.net/commands). Vanilla and other mods appear when their registered command requirements allow access. `/help <server-command>` searches permitted syntax, pruning inaccessible branches; a matching mod name opens that mod first. CSE entries use the complete permission catalog as well as registered requirements, so a shared root such as `/csaudit` or `/csessentials` cannot reveal its restricted branches. Help does not grant access to any command: execution still applies its own permissions, player/target requirements, cooldowns and safety checks.

Help listings, search results, counts and completions are calculated for the current source on every request. No results are shared between players or cached across permission/context changes. Disabled modules and unavailable command roots are excluded. The guide itself has no extra permission requirement. Console receives forms that support a non-player source; command-block messaging retains its separate execution rules.

## `/crime help`

`/crime` and `/crime help` open a clickable category index. `/crime help <category> [page]` shows six entries per page; `/crime help <page>` pages through all available entries. Clicking a command suggests its syntax in chat rather than executing it. Replace placeholders before sending.

Every request and category completion checks the requesting player's current contextual LuckPerms permissions, registered command requirements and enabled modules. No player's results are cached or shared with another player. Explicit denials, inherited grants, context changes and `.others` requirements therefore affect the next request immediately. For example, `heal` shows `/heal`, while `heal` plus `heal.others` also shows `/heal <player>`. `/tags search` requires both `tags` and `tags.search`; `/broadcast screen` requires both broadcast nodes; `/reply` requires both `reply` and `msg`.

Starting with 0.7.1, the server-wide allowlist also applies: `/help` requires `crimeserveressentials.command.help`, and `/?` needs its alias grant (and the target grant when redirecting). From 0.7.12, `/crime help` can use `crimeserveressentials.command.crime.help` without granting all of `/crime`. Listings omit forbidden branches, including sibling commands under shared mod roots such as `/crime`. See [command allowlist setup](COMMAND_PERMISSIONS.md). Players with no available commands receive an empty-guide notice. Console gets permitted forms that can run without a player entity. Permission to see a command does not bypass target eligibility, cooldowns, safety checks or resource-specific permissions such as `tags.<id>`.

Implementation: `presentation/CrimeHelp.java`; registered by `module/ModuleManager.java`. Categories: player, chat, inventory, staff, moderation, audit and admin. Only nonempty permitted categories appear.

## Unreadable offline items

Inventory, ender-chest and Curios inspection now retains an issue for each unreadable mapped slot. Barrier tooltips identify the logical/saved slot, item ID, namespace, saved component keys, bounded decoder error and guidance. The inventory-open message shows an issue count and up to five hoverable detail rows; barriers provide details on subsequent pages. A namespace is an identifier hint, not a guaranteed installed mod name.

An unregistered item is labelled as missing from the server registry. Registered items with invalid components retain the strict codec error, rather than accepting a partial decoded stack. Original NBT is preserved; the entire inspected section remains read-only. Diagnostics do not repair, remove or replace player items.

Implementation: `module/utility/SavedItemDiagnostics.java`, `InspectedInventory.java` and `InventoryCommands.java`.

## Exact styling changes

All of these use the shared emerald CRIME badge, cyan accents, white text, muted details and amber/red warning colours in `presentation/ServerMessages.java`:

- `module/afk/ManualAfkService.java`: public AFK/return announcements, private AFK/return notices, toggle cooldown and permission-denial messages.
- `module/afk/AfkService.java`: configured idle warning and idle-kick messages. Template text/substitutions remain, with the CRIME badge added.
- `module/chat/CommunicationCommands.java`: PM sender/recipient line, social-spy copy, incoming-message and social-spy toggles, muted/vanished chat denial, and mute-expiry notices to target/issuer. Nickname and message-colour permissions remain respected. Other command confirmations continue using the existing shared CRIME reply helper.
- `module/utility/ModerationCommands.java`: delivered warning, moderation-history heading/rows (staff/time/expiry on hover), permitted page navigation, and player/IP-ban disconnect messages. Existing issuer confirmations already use CRIME styling.
- `module/utility/PlayerState.java`: timed-freeze application, manual release and expiry notices to target/issuer. Existing god/freeze/vanish confirmations already use the shared state panel.
- `module/utility/InventoryCommands.java`: editable/read-only inventory opening, unreadable-item diagnostics, fallback slot-order guidance, offline-save failures and inspection errors.

These changes preserve moderation persistence, AFK cooldowns, PM privacy/ignore checks, vanish filtering and offline-edit protection. They do not change player-written public chat, disclaimer wording or third-party mod messages.

# Chat, nicknames and tags

Clients running CrimeServerEssentials hide Minecraft's "Message modified by the server" indicator when a message uses this mod's chat type and its body exactly matches our permission-dependent colour/formatting conversion. Signatures, trust evaluation and reporting logs remain unchanged. Other text modifications, unsigned-message warnings and unexpected font changes retain their indicators. Clients without the mod retain vanilla's tooltip. The formatting-recognition logic is unit-tested; the client mixin and visual result still need an in-game client check.

Chat is a dedicated-server module for Minecraft 1.21.1, with a custom client tag screen. Install the same Crime Server Essentials JAR on the server and client for the GUI. LuckPerms is required only on the server. The client entry point does not load LuckPerms or server modules.

## Format

```text
[Prefix] [Tag] [Name] Message
[Admin] [VIP] [Alias] Hello everyone
```

The prefix comes from LuckPerms' effective prefix for the player's current contexts. Configure its brackets and colours in LuckPerms, for example `&c[Admin]`. A tag's display label includes its own brackets, for example `&6[VIP]`. The mod brackets the name. Missing prefixes/tags are omitted without empty brackets.

Names use a saved nickname when the player has `crimeserveressentials.nick`; otherwise they use the account username. Hovering the name shows **Original name: AccountUsername**, including on each coloured nickname segment. Names remain unchanged in account identity, command selectors and the tab list.

Presentation changes keep Minecraft's original signed player message, filtering and normal delivery pipeline. The mod changes the chat type binding and the displayed message component. Styled/modified messages may show Minecraft's normal modified-message indicator. Chat cancelled by another mod is not rebroadcast. The chat module controls body formatting; existing rich body components from other chat-formatting mods are converted to plain text before applying this module's style permissions.

## Commands and permission nodes

From 0.7.3, `crimeserveressentials.command.<root>` grants supply the command permissions in this table automatically, including targeting and tag search. Individual tag unlocks, chat/nickname colour and formatting permissions remain separate. See [command authority and supported systems](COMMAND_PERMISSIONS.md).

| Action | Command | Permission |
| --- | --- | --- |
| Open tag selector | `/tags` | `crimeserveressentials.tags` |
| Use the live search bar or filtered selector | `/tags search <query>` | Base tags node **and** `crimeserveressentials.tags.search` |
| Unlock a particular tag | GUI selection or `/tags select <id>` | Base tags node **and** `crimeserveressentials.tags.<id>` |
| Remove selected tag | GUI clear button or `/tags clear` | `crimeserveressentials.tags` |
| Set/reset own nickname | `/nick <nickname>` / `/nick off` | `crimeserveressentials.nick` |
| Set/reset another online player's nickname | `/nick <nickname> <player>` / `/nick off <player>` | Base nick node **and** `crimeserveressentials.nick.others` |
| Chat colours | Type `&cHello`, `&#ff8800Hello` or legacy hex codes | `crimeserveressentials.chat.color` |
| Chat bold/italic/underline/strikethrough/obfuscated styles | Type e.g. `&lHello` | `crimeserveressentials.chat.format` |
| Nickname colours | `/nick "&bAlias"` (quote nicknames containing `&` codes) | Base nick node **and** `crimeserveressentials.nick.color` |
| Nickname text formatting | `/nick "&lAlias"` | Base nick node **and** `crimeserveressentials.nick.format` |
| Reload all modules, including the tag catalog | `/csessentials reload` | `crimeserveressentials.reload` |

All feature permissions are denied unless LuckPerms grants them. OP is not an automatic bypass. Normal plain-text chat remains public; **chat colours are not enabled by default**. Prefixes and tag labels are configured by administrators and can contain colours independently of the player's chat/nickname colour permissions.

Colour and formatting permissions are independent. Unpermitted chat codes are stripped, leaving readable plain text. Nickname commands reject unpermitted styling instead of saving it. Nicknames must have 1-32 visible letters/numbers/underscores (up to 128 raw characters including style codes); `off` is reserved for reset.

When setting someone else's nickname, the actor needs the command/style permissions. The target still needs their own nick/style permissions to display that nickname with those styles. Revoking nick permission hides the saved nickname; revoking style permissions displays it without those styles. The saved value is retained so restoring permission restores its appearance.

## LuckPerms groups

Assign nodes to **groups** with LuckPerms. Group inheritance and current contexts are applied on every action and message; the mod does not maintain a second rank system.

Example server-console commands:

```text
lp group default permission set crimeserveressentials.tags true
lp group default permission set crimeserveressentials.tags.search true
lp group vip permission set crimeserveressentials.tags.vip true
lp group vip permission set crimeserveressentials.nick true
lp group vip permission set crimeserveressentials.nick.color true
lp group vip permission set crimeserveressentials.chat.color true
lp group vip meta setprefix 100 "&6[VIP]"
lp group staff permission set crimeserveressentials.nick true
lp group staff permission set crimeserveressentials.nick.others true
lp group staff permission set crimeserveressentials.reload true
lp group staff meta setprefix 200 "&c[Staff]"
```

If your groups inherit from `default`, they inherit its GUI/search access. Setting prefixes does not grant colour-chat permission; each feature has a separate node. Avoid granting `crimeserveressentials.*` to ordinary players, because it includes administrative features too.

## Tag GUI and search

`/tags` opens a purpose-built identity panel with a charcoal background, emerald highlights and cyan accents and nine tag cards per page. Tags stay hidden until the player has the matching `crimeserveressentials.tags.<id>` permission, alongside the base tags node. Hidden tags are excluded from search results, totals and pagination, and their cards are never sent to the client. Each visible card shows its coloured label, icon, description and Available/Selected status. Hover for the full description. Click an available card to select it; the chat preview updates after the server confirms the change. Use the arrows or mouse wheel to change pages, Remove tag to clear the selection, and Escape or the top-right close button to exit.

The search bar filters after a short typing delay. Search is case-insensitive and matches tag IDs, visible labels and descriptions. Queries are limited to 50 characters. Clear the field with its x button, or use `/tags search <query>` to open filtered results directly. Groups without the search node see a disabled search field.

The screen has no inventory slots, fake inventory items, XP cost or anvil interaction. The server sends a bounded page of authoritative tag/permission data. Client requests carry a server-issued session token; the server checks current permissions before acting, clamps pages and rejects stale, expired or excessive requests. Opening the screen is limited to once per second per player, independently of closing or replacing a session; GUI actions have a separate 100 ms minimum interval. Open screens refresh permissions every two seconds, revealing newly granted tags and hiding revoked ones. Revoking search permission resets the results to all permitted tags; revoking tags access closes the screen.

Clients without this mod receive an installation message from `/tags`; they can still use `/tags select <id>` and `/tags clear`. Utility commands and formatted chat remain server-controlled.

Selections are stored by UUID in `<world>/data/crimeserveressentials_chat.dat`, alongside nicknames. They survive normal server saves, restarts, logout, death and dimension changes. A selected tag is displayed only while the player still has the base tags permission and that tag's unlock node. Removing a tag from the catalog hides it immediately after reload.

## Configure tags

On startup the mod creates `config/crime/crimeserveressentials-tags.json` with 18 tags: VIP, Criminal, Law, Hustler, Dealer, Smuggler, Grower, Botanist, Chemist, Kingpin, High Roller, Banker, Fixer, Counterfeiter, Jailbird, Insider, Baker and Prospector. None are automatically unlocked.

The additional tags use themed icons from CEconomy, CalemiCrime and CrimeAdditions when those items are registered. Fresh installs without those mods receive vanilla fallback icons. Existing catalogs are preserved; to adopt the expanded set, copy the supplied `config/crime/crimeserveressentials-tags.json` into your server's matching config folder and run `/csessentials reload`. The supplied file uses the modded icons and requires those three mods.

```json
{
  "tags": [
    {
      "id": "vip",
      "display": "&6[VIP]",
      "description": "A little extra status.",
      "icon": "minecraft:gold_ingot",
      "order": 10
    }
  ]
}
```

IDs must be unique lowercase letters/numbers/underscores/hyphens, start with a letter or number, and be at most 48 characters. `search` is reserved to avoid a permission-node collision. Display labels must be nonempty and at most 128 raw characters; descriptions are at most 256. Icons must be registered non-air item IDs. The catalog accepts up to 1000 tags and sorts by `order`, then ID.

Edit the JSON and run `/csessentials reload`. Invalid JSON, duplicate/reserved IDs or invalid icons reject the whole reload and retain the previous catalog. Tag switches use:

```toml
[modules]
chat = true
```

in `config/crime/crimeserveressentials-common.toml`. Restart after changing module switches. Disabling chat returns to vanilla chat presentation and disables nick/tag actions.

## Verification

Automated tests cover style permissions, readable denied styles, nickname validation/hover, ordered chat decoration and mixin application, UUID persistence, search/catalog validation, permission revocation, pagination, session validation/rate limits and bounded network payloads. Player objects and LuckPerms decisions are mocked in these tests.

Before live deployment, check with an actual client/server connection: screen appearance and interaction at different GUI scales, live search and selection acknowledgements, signed-chat delivery to two players, hover text, colour permissions, a world-scoped group prefix, restart persistence, and permission revocation while the screen is open. Keep the existing utility checks too.

## Milestone tags and FTB rewards (0.7.0)

Fresh-install defaults now include 58 tags. Existing catalogs are not silently overwritten; use the supplied milestone overlay to add the 40 new tags to the supplied base catalog. See [milestone requirements, exact IDs, historical-time import and quest migration](../milestone-delivery/INSTALL-MILESTONES.md). The optional `crimeserveressentials:tag` FTB reward accepts a `tag` ID and grants only that exact `crimeserveressentials.tags.<id>` LuckPerms node. It does not grant the base tags permission or other administrative permissions. Native FTB completion/claim checks remain authoritative.

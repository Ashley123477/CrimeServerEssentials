# Server-wide command authority

Every ordinary player command requires a LuckPerms root grant, a subcommand grant (from 0.7.12), or its owning mod's command bundle (from 0.7.5). Root-specific nodes use:

```text
crimeserveressentials.command.<root>
```

The root is the first command word after the initial `/`. The gate applies to vanilla commands, CrimeServerEssentials commands and other mods' commands. It is always active on the dedicated server, independently of module switches. Without an applicable command or mod-bundle grant, execution is blocked, including for OPs. The most specific resolved command decision takes precedence over parent grants and bundles. LuckPerms inheritance, contexts and wildcard resolution apply normally. Missing LuckPerms user/context data fails closed.

From 0.7.7, NeoForge's local client-command tree merge uses the client command predicates without accessing a server instance. This fixes login failures on affected clients. Client-side suggestions never grant server command authority: the server continues filtering the commands it sends and enforcing current permissions on execution, including commands manually sent by a modified client. No command grants, OP privileges or permission bypasses are added by this compatibility fix.

From 0.7.3, the root grant is sufficient command authority for vanilla commands, CSE commands and mods using standard NeoForge boolean permission checks. Mod bundles supply the same authority from 0.7.5. Authorized execution uses a privileged command source while preserving the player entity, UUID, location and account identity. The player is never added to the OP list. LuckPerms and WorldEdit have dedicated adapters described below. Other mods that enforce private authorization systems or query LuckPerms directly outside the standard NeoForge API need their own adapters; this is not a universal override of arbitrary mod code.

## Subcommand grants

From 0.7.12, grant a registered literal branch without granting its root. For example, run from the server console:

```text
lp group default permission unset crimeserveressentials.command.crime
lp group default permission set crimeserveressentials.command.crime.unstuck true
```

This permits `/crime unstuck` and its `/crime unstuck cancel` child. `/crime reload`, other sibling branches and the bare `/crime` callback remain blocked. `/crime` is visible only as a route to the allowed branch. `crimeserveressentials.command.unstuck` applies only to a separately registered `/unstuck` root; it does not grant `/crime unstuck`.

Existing root grants still permit the whole root. Remove inherited root grants, broad wildcards or owning mod bundles if they supply access you intend to narrow. `permission unset` removes the named group's direct node; it does not remove permissions inherited from other groups.

Use more literal segments for deeper branches, such as `crimeserveressentials.command.crime.unstuck.cancel`. That grant alone permits cancel, with its ancestors available for navigation but not execution. The most specific LuckPerms decision wins, then undefined paths fall back through their literal parents to the root and its mod bundle. A specific false node blocks that branch even when its root or bundle is granted; a specific true node can allow a branch under a denied parent. For example:

```text
lp group default permission set crimeserveressentials.command.crime.unstuck.cancel false
```

Permission paths use registered literal nodes, including literals after arguments. Argument names and values are excluded: `/inspect <player> view` uses `command.inspect.view`, not the player name. From 0.7.13, native metadata adapters expose LuckPerms and WorldEdit's hidden hierarchy while retaining their parsers/executors. CPlots' private command-admin predicates are also supported. Other private command parsers still need a known adapter. See the [mod audit, supported versions and examples](MOD_COMMAND_ADAPTERS.md).

Separately registered aliases and redirect targets retain independent checks. For example, granting only `/cse reload` requires `command.cse.reload` and `command.csessentials.reload`. Nested `execute ... run` commands and player-originated cached/scheduled functions also check the complete invoked branch. Native command requirements, module/gameplay checks and protected features remain in force. Root grants continue to cover argument/target variations within their branch.

## Mod-wide grants

Use `crimeserveressentials.command.<modid>.*` to authorize commands owned by a mod, including their separately registered roots and aliases. Run these from the server console, substituting the group/player:

```text
lp group builder permission set crimeserveressentials.command.worldedit.* true
lp group staff permission set crimeserveressentials.command.crimeserveressentials.* true
lp group admin permission set crimeserveressentials.command.minecraft.* true
lp group admin permission set crimeserveressentials.command.luckperms.* true
lp group questadmin permission set crimeserveressentials.command.ftbquests.* true
```

Use the installed mod's actual ID, not its display name. Bundles are suggested in LuckPerms for loaded mods with identifiable commands. They do not unlock unrelated mods. Minecraft commands replaced by another mod belong to the replacement mod; the CSE bundle uses `crimeserveressentials`, while its help topic remains `csessentials`.

WorldEdit's bundle covers roots such as `/wand`, `/set`, `/copy`, `/paste`, `undo` and its aliases. The WorldEdit adapter also supplies its native actor/tool permissions while the bundle is granted, so a separate permanent `worldedit.*` grant is unnecessary. An individual WorldEdit root grant supplies native authority only during that authorized command. Existing native permissions still apply when CSE does not supply authority. WorldEdit's valid selections and other non-permission requirements still apply.

Root-specific denials override the owning bundle. For example:

```text
lp group builder permission set crimeserveressentials.command./set false
```

This blocks `//set` even with the WorldEdit bundle. Separately registered aliases have separate root names; deny those too if excluding the same operation through every alias. A resolved denial from a broader wildcard also blocks the root, so leave ungranted commands undefined rather than setting `crimeserveressentials.command.*` to false when using selective bundles.

Ownership uses loaded module/package metadata and executable callbacks, including isolated mod loaders. Command trees are inspected without storing player decisions. Roots containing executable branches from multiple mods, or executable branches whose owner cannot be identified, require individual root or subcommand grants. The system does not invent ownership from an arbitrary command spelling. Nested commands and redirect targets are still checked independently, including commands belonging to a different mod.

Mod bundles do not grant individual tags, CSE chat/nickname styles, exemptions, bypasses or passive CSE visibility/alerts. Other private permission systems still need adapters. `crimeserveressentials.command.*` continues to authorize all command roots across mods.

## Grant commands

Run these from the server console, substituting your group/player names:

```text
lp group default permission set crimeserveressentials.command.help true
lp group default permission set crimeserveressentials.command.spawn true
lp group default permission set crimeserveressentials.command.tags true
lp group vip permission set crimeserveressentials.tags.vip true
lp group default permission set crimeserveressentials.command.disclaimer true
```

These examples allow `/help`, `/spawn`, `/tags` and the disclaimer command. The VIP tag stays hidden until its own tag node is granted. If using mandatory acknowledgement with vanilla clients, grant `command.disclaimer` to the joining group so its acknowledgement links work. The custom client's acknowledgement packets continue to use the existing server-owned disclaimer session checks.

Command grants supply CSE command permissions within the authorized invocation, including targeting. For example, `/heal AnotherPlayer` needs only `command.heal`, while `/nick "&bAlias"` needs `command.nick` plus the separate visual feature `nick.color`. All these nodes use the `crimeserveressentials.` prefix. Legacy CSE command permissions remain accepted, but the invoked path must still be authorized by a command grant or owning mod bundle.

Individual `tags.<id>` unlocks, chat/nickname colours and formatting, `.exempt` and `.bypass` nodes, `vanish.see`, `nametag.prefix`, `alts.notify` and `doctor.alerts` remain separate. A tag-command grant enables the selector/search without revealing unearned tags. Module switches, target eligibility, cooldowns, gameplay predicates and recovery confirmations are still enforced. Granting a root authorizes the whole command, including administrative subcommands such as audit purge or inventory editing.

For a trusted administrator group, the allowlist can be granted with:

```text
lp group admin permission set crimeserveressentials.command.* true
```

That wildcard authorizes all command roots. `command.give` alone now supplies the native command-source permission level needed by `/give`; it does not change the player's permanent OP status. Root grants do not waive the separate features, target protections and gameplay checks listed above.

## LuckPerms commands

For full LuckPerms command access through its long name, grant:

```text
lp user YourName permission set crimeserveressentials.command.luckperms true
```

For `/lp`, grant `crimeserveressentials.command.lp` instead or as well. From 0.7.5, `crimeserveressentials.command.luckperms.*` authorizes the owning mod's roots together. The bridge recognizes LuckPerms' six registered aliases: `luckperms`, `lp`, `perm`, `perms`, `permission` and `permissions`. An active grant for any one supplies `luckperms.*` through LP's transient user data, scoped to the current contexts and a dedicated context marker. Users/groups are not saved and existing permanent grants are not edited. The command gate still separately controls which alias can be invoked, including individual denials.

Owned transient grants are removed on grant/context loss, logout or server shutdown. Synchronization runs before authorized invocations and every 20 ticks for online players. Native explicit LuckPerms denials can still override the derived native wildcard. A full root/bundle bridge authorizes full LP administration, including changes to permissions/groups.

From 0.7.13, `crimeserveressentials.command.lp.user.info` permits `/lp user <name|UUID|selector> info` independently. Only the corresponding native command node(s) are derived; branch-only grants never install `luckperms.*`. Native denials are evaluated without the owned marker so derived nodes cannot hide them. Native shorthand aliases share canonical branch authority, while separate root aliases remain independently gated. Native argument-based policies remain effective. See [adapter details](MOD_COMMAND_ADAPTERS.md).

## Roots, aliases and subcommands

| Typed command | Additional allowlist node |
| --- | --- |
| `/spawn` | `crimeserveressentials.command.spawn` |
| `/tags search vip` | `crimeserveressentials.command.tags.search` (or its root/bundle) |
| `/crime unstuck` | `crimeserveressentials.command.crime.unstuck` |
| `/crime unstuck cancel` | `crimeserveressentials.command.crime.unstuck.cancel` (or `command.crime.unstuck`) |
| `/ftbquests ...` | `crimeserveressentials.command.ftbquests` |
| `/minecraft:seed` if registered | `crimeserveressentials.command.minecraft:seed` |
| `//wand` if registered by WorldEdit | `crimeserveressentials.command./wand` |

A root grant covers that root's subcommands unless a more specific resolved node denies a branch. From 0.7.12, individual literal subcommand grants also work without the root grant. Roots retain their exact spelling; namespaces and separately registered aliases need their own command grants or an owning mod bundle. An alias that redirects to another root also needs authorization for that target path. For example, `/cse reload` needs `command.cse.reload` and `command.csessentials.reload`, their root grants, or the CSE mod bundle. LuckPerms registers its aliases independently, so its aliases do not need both individual root grants.

`/execute ... run <command>` requires grants for both `execute` and the nested command. Redirects, queued functions and source-entity replacement retain the initiating player's allowlist checks. Commands run as another player also check that player's permissions. A function executed on behalf of a player needs grants for the command roots in its body, not just `function`.

## Visibility and live changes

Blocked branches are excluded from the normal client command tree and this mod's help listings. Ancestors remain visible for navigation when a descendant is permitted, but their executable markers are withheld without their own applicable grant. Root or subcommand grant changes refresh the client command tree within 20 server ticks. Execution uses current permissions even if a client retains an old command list or a command was already parsed/cached. From 0.7.13, native consumers are also gated before NeoForge's command event, and native server-backed suggestions use the same authority and branch filtering.

Console/RCON and non-player server automation, including command blocks, retain their native command rules. Individual commands may impose additional source/feature restrictions. They can manage grants even when every player's command nodes are denied. Player-attributed command execution is gated, including calls originating from other commands, except for the explicit FTB reward adapter described below. Local client-only commands and actions performed directly by another mod without using Minecraft's command execution pipeline are outside this server command gate.

Restart the server after replacing the JAR. Grant the intended `command.<root>` nodes before players use the commands. From 0.7.3 these grants supply command authority for the supported systems; the separately permissioned features listed above remain unchanged.

## LuckPerms suggestions

From 0.7.2, the mod registers its complete feature permission catalog with NeoForge, including all exemptions and bypasses. The active LuckPerms NeoForge handler imports these names for permission suggestions. The startup catalog also includes the server's registered command roots and loaded tag IDs; 0.7.5 additionally publishes identified command-mod bundles and 0.7.12 adds registered literal subcommand paths. All entries default to false; publishing a name does not add grants to users/groups.

The exemption nodes are `afk.exempt`, `freeze.exempt`, `sudo.exempt`, `mute.exempt`, `warn.exempt`, `ban.exempt`, `banip.exempt`, `tempban.exempt` and `tempbanip.exempt`, all under `crimeserveressentials.`. The separate bypass nodes are `feed.cooldown.bypass` and `disclaimer.bypass`.

Autocomplete is a discovery aid, not a list of the only valid nodes. You can always type the full permission manually, for example:

```text
lp group staff permission set crimeserveressentials.afk.exempt true
```

Restart after upgrading to populate suggestions. If command roots or custom tag IDs are added after startup, they enter the published catalog on the next restart; their permission checks and manually typed grants work immediately.

## FTB Quests command rewards

From 0.7.11, the optional integration requires FTB Quests 2101.1.37 or later within 2101.1.x and uses its boolean reward API and cancellable pre-claim event. The adapter introduced in 0.7.8 exempts the exact source created for a server-defined command reward from CSE's player command allowlist. It accepts no client-supplied command text and preserves native quest eligibility and duplicate-claim restrictions. From 0.7.9, command claims are reserved while queued; native claim records, repeatable resets and notifications are deferred until execution begins. Parse failures and pre-execution permission denials leave the reward claimable. Once an executable is entered, its claim is retained even on error because arbitrary commands can make partial changes. Errors suppress success notifications and advise the player to ask an administrator; existing consumed rewards are not automatically restored.

The player entity, position, rotation, selector behavior, callback, silent setting and native command permission level are preserved. `permission_level: 0` retains the claimant's native level. Set FTB's reward level to 2 for vanilla teleport/effect rewards intended to run for non-OP players. The adapter does not raise a reward to level 4. Native command requirements and other mods' private authorization checks still apply. CSE features, bypasses, exemptions, tag ownership and persistent LuckPerms grants remain unchanged.

The reward marker follows source copies made by `execute` and cached function execution, and expires when the native execution queue closes, including failure and command-chain limits. A reward queued from inside another command keeps its authority until that queue finishes, including a command block invoking `/ftbquests ...` and triggering a command reward. For the original FTB command, only `change_progress` gains explicit command-block support as described below. Ordinary player sources on the same thread/queue receive no reward authority. Reusing an expired reward source checks player grants again; source-entity replacement retains the original player's provenance.

Players still need their normal command grants to type `/tp`, `/minecraft:tp`, `/effect`, `/execute` or any other command themselves, including when OP. Rewards do not add commands to their suggestions or install permissions. Command blocks remain non-player automation with native permission levels; a player cannot evade their own allowlist by replacing a command source with a command-block source. Because command blocks are trusted, their command text may only be written by someone vanilla lets use the command block screen (creative mode and native OP level 2 or higher). When any other player's command loads command-block data (`/setblock`, `/fill`, `/data`, `/clone`, `/summon` of a command-block minecart, including through `/execute`, functions or FTB rewards), the stored command is cleared and a warning is logged. Command blocks written before this rule existed are not changed; review them if non-staff ever held those commands.

From 0.7.9, reward authority is isolated from the triggering command. CSE command rewards use their own native level (2 or higher) for command permissions; individual tag ownership, styles, exemptions, bypasses and passive features still use the player's grants. Normal player commands remain gated.

Player-originated scheduled functions and tags persist the initiating UUID in timer NBT and recheck live grants after reload, including when joining an existing execution queue. Native command blocks retain their level through selected-player functions. Timers saved by older versions lack an initiating UUID; review/recreate old player-created timers after upgrading.

Install 0.7.11 on the server and restart. FTB Quests remains optional; when installed, use matching 2101.1.37 builds on the server and clients. The CSE network protocol is unchanged.

FTB Quests 2101.1.36 applied its player-only editor predicate to `change_progress`, rejecting even level-2 command blocks. The optional registration adapter changes only that subcommand: a real `BaseCommandBlock` source with native level 2 or higher may run it on the server thread, with no entity or a command-block minecart entity. Selectors, argument parsing, quest lookup and progress handling remain FTB's own code. This supports commands such as:

```text
ftbquests change_progress @p[nbt={SelectedItem:{id:"crimeadditions:green_keycard"}}] complete 69C7DDD2036E043A
```

FTB Quests 2101.1.37 itself accepts native level-2 sources without requiring a player entity for editor commands. CSE preserves these upstream predicates for change_progress, editing mode, locked state, reload and the other editor subcommands. Its adapter does not add any further editor permission. Ordinary player input still needs its CSE root grant. Source replacement from an ordinary player command or function still checks the initiating player's grants; command-block support cannot launder those permissions.

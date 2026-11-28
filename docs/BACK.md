# /back

CrimeServerEssentials 0.7.17 adds `/back` for players. It returns you to your last recorded teleport origin or death location, including its dimension and facing direction. A successful `/back` saves the place you left, so a second `/back` returns there.

Grant the command through LuckPerms, for example:

```text
lp group default permission set crimeserveressentials.command.back true
```

The existing command authority supplies the native `crimeserveressentials.back` check. OP alone does not grant access. `/back` follows `modules.utilities`, rechecks permission at execution and appears in permission-filtered help. It is player-only and has no target-player argument.

Return points are recorded for successful location changes through the native `ServerPlayer.teleportTo` overloads and `teleportRelative`. This includes CSE `/spawn`, `/top`, `/tpoffline`, vanilla `/tp` and mods using those methods. Nested teleport calls save the outermost origin once; failed calls, cancelled moves, rotation-only changes and ordinary movement do not replace it. Completed player deaths replace the return point; a NeoForge-cancelled death does not. Direct connection position corrections and portal transitions that bypass those teleport methods are not recorded.

One return point is stored per player UUID in the world's existing `data/crimeserveressentials_admin.dat` SavedData, surviving reconnects and normal server restarts/autosaves. Locations from before installing this release cannot be recovered. No client update is required.

The destination must still exist, lie within the world border/build height, have solid footing and enough space, and pass the existing CSE fluid/hazard checks. `/back` loads the destination chunk to check it. A death in lava, mid-air or the void may therefore have no safe return. Frozen or dead players cannot use `/back`. Missing/invalid dimensions, blocked or hazardous destinations and cancelled moves leave the saved return point intact. Being already at the return point also leaves it intact.

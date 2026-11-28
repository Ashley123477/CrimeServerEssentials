# Multiplayer server entry

CrimeServerEssentials 0.7.16 adds the server-list MOTD to the server's `config/crime/crimeserveressentials-common.toml`:

```toml
[serverlist]
enabled = true
line1 = "&#00b88c&lCalemi & Kray's Organized Crime"
line2 = "&7Your city. Your story."
```

Edit either line, run `/cse reload` from the console or an authorised administrator, and refresh Minecraft's Multiplayer list. Each line supports standard `&` colours, `&l` bold, `&o` italic, `&r` reset and `&#RRGGBB` hex colours. Formatting starts fresh on the second line. Each setting accepts up to 256 characters without line breaks; long text may wrap or clip at the client's screen width. Empty lines are allowed.

The new default text is enabled on upgrade. Set `enabled = false` and reload to restore the MOTD from `server.properties`. An invalid reload keeps the previously applied MOTD. The feature works independently of the utility/chat module switches and uses native status packets; clients need no update for it.

The server icon continues to use Minecraft's `server-icon.png` in the server root: a 64×64 PNG. Replace that image and restart the server to change it. The player count and player-name hover sample retain their existing behavior, including hidden vanished players. Server capacity still comes from `max-players` in `server.properties`.

The name above the MOTD is a local label saved by each player in **Edit Server → Server Name**. A server-side mod cannot change that saved label. Ping and compatibility indicators are reported by Minecraft/NeoForge.

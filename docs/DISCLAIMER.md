# First-join disclaimer

Since development build 0.5.10, Windows CRLF and standalone carriage returns render as ordinary line breaks in both the custom screen and chat fallback. Blank paragraphs are preserved. This display-only fix leaves configured wording and its acknowledgement fingerprint untouched; installing the fix does not itself require players to acknowledge again. Server-side payload normalisation also fixes the screen on older compatible clients.

The Disclaimer module displays the full server disclaimer before a player enters normal gameplay. The client uses a custom scrollable panel, two confirmation controls, and Accept & join / Decline & leave buttons. The standard client must scroll to the end before enabling its acknowledgement control. Escape also declines and disconnects. The original Notion page remains available as an optional link, but reading occurs inside the game.

Both confirmations are required:

- I have read and acknowledge the disclaimer.
- I am 18 or older, or have consent from a parent or guardian.

Declining disconnects without saving acceptance. Closing Minecraft or disconnecting without acknowledgement causes the notice to appear again on the next join. Successful acknowledgement is stored by player UUID, document fingerprint, timestamp and age/consent confirmation. No date of birth or parent's personal details are collected. Normal restarts and username changes preserve it. A changed title, text, URL or revision requires acknowledgement again.

The pending state starts at login, before the screen opens. Server movement, normal world/container interaction, item pickup, public chat and commands other than `/disclaimer` are blocked until acceptance. Pending players are anchored at their login position and protected from ordinary incoming damage; damage they initiate is also cancelled. A modified client closing the screen cannot release this state. UUID-scoped, expiring server-issued tokens protect acknowledgement from cross-player requests, replay and stale screens. Age and actual reading are self-declarations, not identity verification or proof of reading. Other mods' custom actions may need integration; test the target modpack before rollout.

Clients without this mod receive the full text in chat and separate acceptance/decline links. The acceptance command explicitly includes both confirmations: `/disclaimer accept <token> age-confirmed acknowledged`. Invalid/expired tokens never save acceptance; use `/disclaimer` to reopen. Opening is limited to once per second, and a notice token expires after ten minutes.

## Configuration and permissions

Common TOML:

```toml
[modules]
disclaimer = true

[disclaimer]
revision = 1
title = "Welcome to Organized Crime"
# text contains the complete bundled wording below; maximum 8192 characters.
url = "https://organizedcrime.notion.site/Disclaimer-f1a87bfc38354ea98a4fc3e4fa27f890?pvs=4"
```

Set `url = ""` to remove the external link. Text, title, URL and revision edits apply through `/csessentials reload`; all online players needing the new version are put into the acknowledgement state. Module switches require restarting. Enabled modules reject an empty disclaimer instead of showing placeholder text.

- `crimeserveressentials.disclaimer`: reopen the disclaimer after acceptance.
- `crimeserveressentials.disclaimer.reset`: `/disclaimerreset <player-or-UUID>` clears a player's acceptance and requires it again; includes offline players.
- `crimeserveressentials.disclaimer.bypass`: skips mandatory onboarding. No automatic OP bypass; grant only to deliberate exceptions.

Everyone otherwise receives the mandatory notice without requiring a player-group grant. A player currently required to acknowledge may use their own `/disclaimer` flow without a separate grant; this grants no staff powers or access to other players' records.

## Bundled wording

Calemi & Kray's Organized Crime — Player Disclaimer

Welcome. We aim to provide an enjoyable community where players treat one another with respect. Read this disclaimer and the server rules before joining.

**Fictional themes**

This server contains fictional crime, drug-related game mechanics, violence, strong language, and non-graphic sexual references or depictions. These themes are part of the game and do not endorse or encourage real-world criminal activity, drug use, or harmful behaviour.

**Real-world conduct**

Do not promote real-world drug use, advertise or arrange drug sales, or provide instructions for obtaining or using illegal substances. Fictional in-game mechanics do not make these activities acceptable in our community.

**Sexual content and respect**

Non-graphic references and depictions may appear in the game. Pornography, depictions of explicit sexual activity, sexual harassment, unsolicited sexual messages, and any sexualisation of minors are prohibited. Treat others respectfully. Discrimination, threats, bullying, and harassment are not acceptable.

**Age and parental consent**

To continue, you must confirm that you are 18 or older, or that a parent or guardian has reviewed this disclaimer and given you permission to play. Parental consent does not remove the server rules or permit prohibited content. If you cannot make this confirmation, leave the server.

**Raising concerns**

Contact the staff team through the server's established channels if you encounter prohibited content or behaviour. Include relevant details where possible. Staff will review concerns and take appropriate action.

**AI-generated content**

We use AI-generated images and other AI-assisted content in this project. This is a deliberate creative choice. Unsolicited opinions, complaints, or debates about our use of AI are not welcome. Keep feedback focused on specific content or gameplay issues; you may still report content that breaks the server rules through the usual staff channels.

**Contributions and refunds**

Financial contributions are voluntary and help fund hosting, maintenance, and development. Contributing does not give you immunity from moderation, ownership of the server, or a guarantee of permanent access or continued operation.

Contributions are normally non-refundable, including following a moderation action, except where a refund is required by applicable law or payment-provider requirements. Subject to applicable law, refund requests trigger automatic punishment, and initiating a chargeback results in a server ban. Nothing in this policy excludes statutory rights that cannot legally be excluded or authorises punishment for exercising protected rights.

**Moderation**

Breaching the rules may result in warnings, mutes, removal of content, kicks, or temporary or permanent bans, depending on the circumstances. Contributors and other players are subject to the same rules. Contact staff if you believe a moderation decision was made in error.

**Your acknowledgement**

By continuing, you confirm that you have read and acknowledge this disclaimer, agree to follow the server rules, and meet the age or parental-consent requirement above. If you decline, you will be disconnected. Changes to this disclaimer may require a new acknowledgement.

## Scope of the wording

This records the server owner's proposed rules, not a legal conclusion that every clause is enforceable. Financial policies must preserve any mandatory consumer rights and payment-provider requirements. [GOV.UK consumer rights](https://www.gov.uk/consumer-protection-rights). The Minecraft server monetisation guidelines also impose their own content rules; an age checkbox or disclaimer does not override them. [Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines).

Refund/chargeback moderation is described by the notice; this module has no payment-provider integration and does not detect transactions or automatically issue payment-related bans.

## Verification

The historical 0.5.2 regression suite passed 170 tests, with four integration checks skipped. Disclaimer coverage includes mandatory onboarding without a group grant, both required confirmations, declining without acceptance, expiring/one-use/UUID-scoped tokens, persistence across serialization, changed-content re-acknowledgement, explicit bypass permission, reset/logout cleanup, command blocking and transformed movement/interaction handling.

On 9 October 2026, two real clients joined an isolated dedicated server with LuckPerms 5.4.150. Pending command attempts were blocked; both clients scrolled, confirmed both statements, and acknowledged through the connected screen. Normal gameplay then resumed, and acceptance survived reconnects and an orderly server restart. See [current verification results and limits](VERIFICATION.md). Other production mods' custom interactions and quest progression still require their own checks.

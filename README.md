# UCUCraft Tickets

Support tickets for the Sundered Sea. Players open them in game or by talking to a Telegram bot, choose what kind of ticket it is, and staff answer from Minecraft or from their Telegram chats. Requires Paper 26.4 and Java 25. UcucraftAuth is optional: with it, the bot knows which Minecraft account a Telegram user is. Countries is optional too: with it, `/ticket` opens a menu and leaders arrange battles.

## Ticket menu

With Countries installed, `/ticket` opens a floating menu on Countries' menu host, the same as the Charter Hall and the class menu, and the Charter Hall gets a **Tickets** tile.

- **New ticket**: one button per type. Its hint is the tooltip, and the text is written in a dialog box.
- **Your tickets**: your tickets with their status and reply count. Staff also get an **All open** tab.
- **A ticket's page**: who opened it, the message, and the conversation (staff replies marked, newest at the bottom). It refreshes every second, so replies from Telegram show up while it is open. Buttons: **Reply** (dialog box), **Chat** (closes the menu and starts ticket chat), **Take** (staff: assign it to yourself), **Close** with a confirmation, or **Reopen** (staff).

Clicking a ticket in chat notifications or `/ticket list` (`/ticket view <id>`) opens its page. When the menu can't open (no Countries, riding, just hurt), the commands answer in chat as before.

## Ticket chat

`/ticket chat <id>`, or **Chat** on a ticket's page, sends what you type in normal chat to that ticket instead of to everyone. The action bar shows where your chat goes. Owners, members and staff can be in the same ticket's chat at once and see each other's lines live. Staff who are not in it get the usual notice, and Telegram gets every line like any other comment. `/ticket chat` (or the same id again) leaves. The chat ends for everyone when the ticket closes.

## More than one owner

A ticket has an owner and may have members (`members` in `tickets.json`, `TicketManager.addMember`). Members see, answer and close it like the owner, find it under their tickets, and hear every reply in game. This is for tickets that belong to two players at once, such as a battle between two countries.

## Battles

While battles are on in Countries (`battle.enabled`, the default), the leader of a country at war arranges one with a ticket:

```
/ticket battle <country> <dd.mm> <hh:mm> [homeland|outpost1]
```

- Countries checks the rules: the two are at war, the time is far enough ahead and inside the battle hours, nobody is in grace, on cooldown or in debt.
- The ticket belongs to both leaders. What either of them or staff writes reaches the others, in game and in their private chat with the bot.
- The defenders' leader may answer once with another time: `/ticket battle counter <id> <dd.mm> <hh:mm>`, or `/battle counter <id> <dd.mm> <hh:mm>` in Telegram.
- Staff move or cancel a battle with `/ticket battle move <id> <dd.mm> <hh:mm>` and `/ticket battle cancel <id>`, or the same after `/battle` in a staff chat.
- The battle's events (another time, the camp, the first reminder, start, result, prize) are added to the ticket. It closes itself when the battle and its prize are settled. Leaders can't close it. Closing it as staff doesn't cancel the battle.
- Battles that staff arrange with `/country admin battle` have no ticket.

**Telegram verification** (`battle.require-telegram`, on by default). A leader who arranges a battle, or declares war while battles are on, must have linked their Telegram through UcucraftAuth and pressed Start in this bot. The command says which step is missing. It isn't asked while the bot is off or Auth is missing. The defenders' leader doesn't need it; without it they get the ticket in game only and are reminded on every join.

## Ticket types

| Id | Name | What the player is asked to include |
|---|---|---|
| `bug` | Bug | what happened, what they expected, where (coordinates), how to repeat it; a screenshot |
| `country` | Country progression | the country and what is stuck: an era requirement, a claim, the vault, a path or diplomacy |
| `rules` | Rules question | their question |
| `report` | Player report | who did what, where and when; coordinates and screenshots |
| `appeal` | Appeal | which punishment, when, and why it should be lifted |
| `other` | Other | what they need |
| `battle` | Battle | opened by `/ticket battle` only, so players don't see it when they pick a type |

Types live under `types:` in `config.yml`, in the order players see them. Their names and hints are `type-<id>` and `type-<id>-hint` in the language files. `other` always exists and is what a ticket without a type becomes, including every ticket saved before types existed.

Each type can send its staff notifications to its own Telegram chat (`chat-id`) and into a forum topic of that chat (`topic-id`). That way bugs can go to the developers, appeals to the moderators, and country progression to whoever runs eras. Types without their own chat use `telegram.chat-id`.

## Players in Telegram

Players open a private chat with the bot:

1. **New ticket** → pick a type → the bot shows the type's hint → send one message. A photo with a caption works too, for bug screenshots.
2. Staff replies arrive in the same chat. **Reply** (or a Telegram reply to any message about the ticket) adds to it, and replying to a closed ticket reopens it. **Close ticket** closes it, if `tickets.allow-user-close` is on.
3. **My tickets** lists their tickets, open ones first.

`/new`, `/tickets`, `/cancel` and `/start` work as typed commands too.

With UcucraftAuth installed, a Telegram user who linked their Minecraft account through it opens tickets as that account, so the ticket shows up under `/ticket list` in game. Someone with several linked accounts picks one. Telegram users with no linked account open tickets under their Telegram name (`telegram.players.allow-guests`, on by default, so banned players can still appeal). With `allow-guests: false` they are told to link first.

Tickets opened in game by a player with a linked Telegram also get staff replies in Telegram (`telegram.players.notify-linked`).

## Staff in Telegram

Every chat in `telegram.chat-id` and the types' `chat-id`s counts as staff. Anyone in those chats can manage tickets, so keep them private.

- New tickets arrive with their type, owner and where they were opened, plus a **Close** button. Photos follow as separate messages.
- **Reply to any message about a ticket** to answer the player: the reply goes to their Telegram and to them in game. Photos work too. In a group with the bot's privacy mode on, the bot still sees replies to its own messages.
- Commands: `/list [type]`, `/types`, `/view <id>`, `/close <id>`, `/reopen <id>`, `/reply <id> <text>`, `/battle move <id> <dd.mm> <hh:mm>`, `/battle cancel <id>`.

Telegram lets only one program read a bot's messages, so there are two ways to run the bot:

- **A bot of its own** (`telegram.updates.mode: poll`, the default). If it stops while a batch of messages is unread, it confirms that batch on shutdown so nothing opens twice after a restart.
- **Sharing UcucraftAuth's login bot** (`telegram.updates.mode: relay`). Auth keeps reading the bot and passes on everything that isn't a login (link codes, `/accounts`, the approval buttons) by HTTP POST with a shared secret. This plugin listens on `telegram.updates.relay.bind`/`port` (127.0.0.1:8190) and still sends its answers straight to Telegram with the same token. Players only ever talk to one bot, and everyone who linked their account has already started it. Put the same `bot-token` here as in Auth, the same secret on both sides (`telegram.updates.relay.secret` here, `telegram.forward.secret` in Auth), and point Auth's `telegram.forward.url` at this listener, or at a relay on a port both machines can reach. On the live server that relay is the Harbourmaster dashboard (`https://<game server>:8443/relay/telegram`, configured in its `relay.json`), with Auth pinning its self-signed certificate (`telegram.forward.certificate-sha256`). While the game server is down, Auth answers `/start` with its own help and anything else with a note to try again shortly.

A group that writes to the bot but isn't a staff chat is logged once with its id, which is the easy way to find the id for `telegram.chat-id`.

## Commands

All under `/ticket` (alias `/tickets`).

| Command | Permission | What it does |
|---|---|---|
| `/ticket` | `use` | the ticket menu (with Countries), otherwise the help |
| `/ticket menu` | `use` | the ticket menu |
| `/ticket help` | `use` | the commands you can use |
| `/ticket create [type] <message>` | `use` | open a ticket; a first word that names a type picks it, otherwise `other` |
| `/ticket types` | `use` | the types and what to write; click one to start the command |
| `/ticket list` | `use` | your tickets |
| `/ticket view <id>` | `use`, owner | the ticket's page in the menu, or in chat its type, comments and photo count |
| `/ticket comment <id> <message>` | `use`, owner | add a comment |
| `/ticket chat [id]` | `use`, owner or `admin` | send your chat to a ticket; without an id, leave |
| `/ticket close <id>` | owner (if allowed) or `admin` | close a ticket |
| `/ticket battle <country> <dd.mm> <hh:mm> [land]` | `use`, country leader | arrange a battle |
| `/ticket battle counter <id> <dd.mm> <hh:mm>` | `use`, the defenders' leader | answer once with another time |
| `/ticket battle move <id> <dd.mm> <hh:mm>`, `cancel <id>` | `admin` | move or cancel a battle |
| `/ticket open [type]` | `admin` | open tickets, optionally of one type |
| `/ticket reopen <id>` | `admin` | reopen a ticket |
| `/ticket assign <id> [player]` | `admin` | assign it (`none` clears) |
| `/ticket reload` | `admin` | reload config and language and restart the bot |

## Permissions

| Permission | Default | What it allows |
|---|---|---|
| `ucucraft.tickets.use` | everyone | create and manage your own tickets |
| `ucucraft.tickets.admin` | op | manage every ticket |
| `ucucraft.tickets.notify` | op | in-game notices of new tickets and player replies |

The node names can be changed under `permissions:` in `config.yml`.

## Messages

- Prefix `[Tickets]` in dark aqua (`[Тікети]` in Ukrainian). Chat for command replies, notices and ticket chat lines. The action bar is used only while in ticket chat, to show where your chat goes, and it marks the bar under the shared action bar rule. No boss bars or titles. Menu text has no prefix, and menu results show as toasts.
- Language files from before MiniMessage (`&` codes, `{placeholder}`) are fixed on load: those values are replaced by the bundled text, and the old file is kept next to it as `<name>.old-format-<time>`.
- Every message is in `lang/en.yml` and `lang/uk.yml`. The `tg-*` keys and the type names are plain text sent to Telegram, with `telegram.prefix` in front. Text players type is inserted literally, so it can't carry formatting.
- Follows the [plugin conventions](https://github.com/ucucraft/ucucraft-map/blob/main/CONVENTIONS.md) with no exceptions.

## Files

`tickets.json` in the data folder: every ticket with its type, source, owner's Telegram id, photo file ids and comments, and which Telegram users the bot can write to.

## Building

`sh gradlew build` (Java 25). With `../ucucraft-auth` checked out beside this repo, the build compiles against its API. Otherwise put `ucucraft-auth-0.9.0.jar` in `libs/`. Battles need a Countries build with `BattleService`.

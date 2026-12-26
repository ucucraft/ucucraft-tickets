# Testing and known bugs

This file feeds the repo's GitHub issues. Each `###` entry under **Known bugs** becomes a Bug issue, and each one under **To test** a Testing issue. After adding entries, run `python3 scripts/sync_issues.py <path to this checkout>` from [ucucraft/.github](https://github.com/ucucraft/.github). It opens the missing issues and writes their numbers after the headings. When an issue is closed, remove its entry.

## Known bugs

No known bugs. The 38-check headless run on 2026-12-18 passed after the restart duplicate was fixed.

## To test

### Sharing the login bot with real Telegram · #9

**Kind:** Needs testing · **Environment:** the live lobby and game server, `telegram.updates.mode: relay`

Checked on a Mac with a fake Telegram API: updates passed through the dashboard relay with the pinned certificate reach the menu, the New ticket button and staff commands; a wrong pin or a down receiver goes to Auth's fallback.

- [ ] `/start` in the bot's private chat shows the tickets menu; a link code and `/accounts` still go to Auth
- [ ] Opening a ticket from Telegram, with a photo, and a staff reply coming back in the same chat
- [ ] The staff group: its id is logged once, then commands, Close and replies work after it goes into `telegram.chat-id`
- [ ] With the game server stopped, `/start` answers with Auth's help and other messages with the try-again note
- [ ] A leader's Telegram check for `/ticket battle` passes for someone who linked through Auth

### Ticket menu in a real client with the menu pack · #7

**Kind:** Needs testing · **Environment:** a server with Countries and its menu pack, a real 26.4 client

The screens were drawn and clicked through in tests (`TicketScreensTest`), and ticket chat was tested with two bots on a scratch server. The bots can't load the menu pack, so the menu itself hasn't been opened in game.

- [ ] `/ticket` and the Charter Hall's **Tickets** tile open the menu; the tile shows how many of your tickets are open
- [ ] A type button opens the dialog box; the ticket is created and its page opens
- [ ] **Reply** adds a comment; a Telegram reply shows up on the open page within a second or two
- [ ] **Chat** closes the menu and starts ticket chat; the action bar says where your chat goes and gives way to the Weather season line after you leave
- [ ] Staff see **All open**, **Take** and **Reopen**; players see only their own tickets
- [ ] Clicking a ticket notice in chat opens that ticket's page

### Battles arranged with /ticket battle · #8

**Kind:** Needs testing · **Environment:** Countries, UcucraftAuth, a real tickets bot, two leaders with real Telegram accounts

Checked with bots and a fake Bot API on 2026-12-25: every refusal, both leaders' messages in game and in Telegram, the counter-offer from both, staff move and cancel, all endings with the prize, the ticket closing itself, and the verification steps. Linked accounts were faked, so the real UcucraftAuth link wasn't used.

- [ ] A leader without a linked Telegram is led through `/auth link` and Start, then arranges a battle
- [ ] Both leaders and the staff chat get each other's messages in real Telegram, and replies go to the right ticket
- [ ] The staff chat's `/battle move` and `/battle cancel`; the `battle` type's own `chat-id` and `topic-id`
- [ ] A leader who blocks the bot is asked to press Start again before the next battle
- [ ] The leader of a country changes between arranging and the battle: who sees the ticket

### Staff chats in real Telegram: groups, privacy mode and forum topics · #2

**Kind:** Needs testing · **Environment:** a test bot, a private supergroup with topics, the scratch server

Only a fake Bot API has been used so far.

- [ ] With privacy mode on, the bot sees replies to its messages and `/list`, `/view`, `/close`, `/reopen`, `/reply` in a group
- [ ] A type with `chat-id` and `topic-id` posts into that topic, and replies inside the topic reach the player
- [ ] Photos sent by players arrive in the staff chat; a staff photo reply reaches the player
- [ ] **Close** and **Reopen** buttons work for every member of the chat
- [ ] Messages near Telegram's limits (4000 characters of text, 1000 of caption) are cut, not rejected

### Players with several linked accounts · #3

**Kind:** Needs testing · **Environment:** UcucraftAuth with two Minecraft accounts linked to one Telegram user

Not covered by the automated run.

- [ ] **New ticket** asks which account, and the ticket shows under that account's `/ticket list` in game
- [ ] **My tickets** lists the tickets of both accounts
- [ ] `/ticket` replies from staff reach the shared Telegram chat

### Player drafts: cancel, expiry and stray messages · #4

**Kind:** Needs testing

- [ ] `/cancel` in the middle of a new ticket or a reply stops it
- [ ] A draft left alone for 30 minutes expires; the next message is not turned into a ticket
- [ ] A message sent without starting a ticket shows the menu instead of opening one
- [ ] With `telegram.players.allow-guests: false`, an unlinked user is told to link through Auth first

### No duplicate tickets after a restart with real Telegram · #5

**Kind:** Needs testing

The bot confirms its last batch of updates when it stops. This was checked against the fake API.

- [ ] Send a ticket, restart the server within a few seconds, and confirm only one ticket exists
- [ ] Stop the server while Telegram is unreachable; on the next start, at most the last batch comes again

### In game: types, tab completion and Ukrainian text · #6

**Kind:** Needs testing · **Environment:** real 26.4 client

- [ ] `/ticket types` entries are clickable and fill in `/ticket create <type> `
- [ ] Tab completion offers types after `create`, `new` and `open`
- [ ] `/ticket open bug` lists only bugs for staff
- [ ] With `language: uk`, every message and type name reads well in game and in Telegram

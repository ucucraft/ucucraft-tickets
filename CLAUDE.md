# UCUCraft Tickets agent guide

Paper plugin (Paper 26.4, Java 25): support tickets of configurable types, opened in game or in a private chat with a Telegram bot, answered by staff from Minecraft or Telegram staff chats.

- `TicketManager` owns tickets and is thread-safe; listeners (`InGameNotifier`, `TelegramNotifier`) may be called from the Telegram thread. `InGameNotifier` hops to the main thread itself.
- Types are `TicketType` records read live from `config.yml` `types:`; names and hints are `type-<id>` and `type-<id>-hint` in the language files (`TypesTest` checks both languages). A ticket's type and source default to `other` and `game`, so old `tickets.json` files keep loading.
- `telegram/TelegramBot` serves staff chats (commands, Close/Reopen buttons, replies to a bot message about `#<id>` become staff comments) and players in private chats (a small per-user draft: type → account → text, or reply). Every message that refers to a ticket must contain `#<id>`: replies are matched by it. It long-polls Telegram, or in relay mode (`telegram.updates.mode: relay`) takes the updates UcucraftAuth passes on from the shared login bot through a JDK `HttpServer`; either way they are handled on one thread, and it must never call getUpdates in relay mode.
- `menu/` puts the ticket screens on Countries' `MenuHost` (com.ucucraft.ui, like the Skills class menu). The screens only see `TicketsModel`, so `TicketScreensTest` draws them without a server into `build/ui-previews`. Load `TicketMenu` only when Countries is present. Menu texts are under `menu.` in the language files.
- `chat/TicketChat` holds who is in which ticket's chat. It cancels their chat at LOWEST and adds it as a comment. `InGameNotifier` shows comments as chat lines to those players and sends notices to the rest.
- A ticket has an owner plus optional `members`. Check access with `Ticket.involves`, and use `participants()` for anything sent to the owners.
- Build against a clean Countries jar: `libs/ucucraft-countries-0.9.0.jar` (gitignored) wins over the `../ucucraft-countries` composite, so an unfinished Countries working tree doesn't break this build.
- `battle/` arranges Countries battles. `BattleDesk` names no Countries class, so the rest of the plugin works without Countries; only `BattleTickets` touches its API. The rules and the texts of refusals and events come from Countries (`BattleService`, `BattleEvent`). A battle ticket keeps the battle's number and both leaders as owners, and doesn't count towards `max-open`.
- `identity/` hides UcucraftAuth: `AuthIdentity` names Auth's API and is only loaded when Auth is enabled; without it everything works with Telegram users as guests. Keep any other Auth reference out of the rest of the code.
- The bot token must differ from Auth's. `telegram.api-url` points at a fake Bot API for tests.
- Build from this checkout with Java 25 and `sh gradlew build`. The sibling `../ucucraft-auth` is a composite build.

[Plugin configuration](src/main/resources/config.yml) · [Plugin conventions](https://github.com/ucucraft/ucucraft-map/blob/main/CONVENTIONS.md) · [Workspace map](https://github.com/ucucraft/ucucraft-map/blob/main/WORKSPACE_MAP.md)

- Known bugs and what is still to test live in [TESTING.md](TESTING.md), one GitHub issue per entry. Add an entry when you find a bug or leave something untested, then run `scripts/sync_issues.py` from ucucraft/.github to open its issue.

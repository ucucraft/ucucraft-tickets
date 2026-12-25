package com.ucucraft.tickets.command;

import com.ucucraft.tickets.TicketsPlugin;
import com.ucucraft.tickets.config.Messages;
import com.ucucraft.tickets.config.PluginConfig;
import com.ucucraft.tickets.manager.TicketManager;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Comment;
import com.ucucraft.tickets.model.Ticket;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Single entry point for all ticket subcommands, user and admin. */
public class TicketCommand implements CommandExecutor, TabCompleter {

    private static final int LIST_PREVIEW = 40;

    private final TicketsPlugin plugin;

    public TicketCommand(TicketsPlugin plugin) {
        this.plugin = plugin;
    }

    private PluginConfig config() {
        return plugin.pluginConfig();
    }

    private Messages messages() {
        return plugin.messages();
    }

    private TicketManager tickets() {
        return plugin.ticketManager();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            // The menu when it can open, otherwise the help in chat.
            if (!(sender instanceof Player player && sender.hasPermission(config().permUse()) && openMenu(player))) {
                sendHelp(sender);
            }
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "help" -> sendHelp(sender);
            case "menu" -> menu(sender);
            case "chat" -> chat(sender, args);
            case "create", "new" -> create(sender, args);
            case "types" -> types(sender);
            case "list" -> list(sender);
            case "view", "show" -> view(sender, args);
            case "comment" -> comment(sender, args);
            case "close" -> close(sender, args);
            case "open" -> openList(sender, args);
            case "reopen" -> reopen(sender, args);
            case "assign" -> assign(sender, args);
            case "battle" -> battle(sender, args);
            case "reload" -> reload(sender);
            default -> sender.sendMessage(messages().get("unknown-command"));
        }
        return true;
    }

    // ---- User actions --------------------------------------------------

    private boolean openMenu(Player player) {
        var menu = plugin.menu();
        return menu != null && menu.open(player);
    }

    private void menu(CommandSender sender) {
        if (!requireUse(sender) || !requirePlayer(sender)) {
            return;
        }
        if (!openMenu((Player) sender)) {
            sender.sendMessage(messages().get(plugin.menu() == null ? "menu-unavailable" : "menu-not-now"));
        }
    }

    /** "/ticket chat <id>" puts your chat into the ticket; "/ticket chat" alone takes it out. */
    private void chat(CommandSender sender, String[] args) {
        if (!requireUse(sender) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        if (args.length < 2) {
            if (!plugin.ticketChat().leave(player)) {
                sender.sendMessage(messages().get("usage-chat"));
            }
            return;
        }
        Ticket ticket = ticketById(sender, args[1]);
        if (ticket == null) {
            return;
        }
        if (!canAccess(sender, ticket)) {
            sender.sendMessage(messages().get("not-your-ticket"));
            return;
        }
        Integer current = plugin.ticketChat().ticketOf(player.getUniqueId());
        if (current != null && current == ticket.getId()) {
            plugin.ticketChat().leave(player);
            return;
        }
        if (!ticket.isOpen()) {
            sender.sendMessage(messages().get("chat-closed", "id", String.valueOf(ticket.getId())));
            return;
        }
        plugin.ticketChat().enter(player, ticket);
    }

    /** Arranging a battle and changing its time; Countries has the rules. */
    private void battle(CommandSender sender, String[] args) {
        if (!requireUse(sender)) {
            return;
        }
        if (plugin.battles() == null) {
            sender.sendMessage(messages().get("battle-off"));
            return;
        }
        plugin.battles().command(sender, args);
    }

    private void create(CommandSender sender, String[] args) {
        if (!requireUse(sender) || !requirePlayer(sender)) {
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(messages().get("usage-create"));
            return;
        }
        Player player = (Player) sender;
        int max = config().maxOpenPerUser();
        if (max > 0 && tickets().countOpenByOwner(player.getUniqueId().toString()) >= max) {
            sender.sendMessage(messages().get("max-open-reached", "max", String.valueOf(max)));
            return;
        }
        // "/ticket create bug the door is stuck": a first word that names a type picks it.
        var type = config().playerTypes().stream().filter(t -> t.id().equalsIgnoreCase(args[1])).findFirst().orElse(null);
        int from = type != null ? 2 : 1;
        if (type != null && args.length < 3) {
            sender.sendMessage(messages().get("usage-create"));
            return;
        }
        String message = join(args, from);
        if (message.length() > config().maxMessageLength()) {
            sender.sendMessage(messages().get("message-too-long", "max", String.valueOf(config().maxMessageLength())));
            return;
        }
        Long telegram = config().telegramNotifyLinked() ? plugin.identity().telegramOf(player.getUniqueId()) : null;
        Ticket ticket = tickets().createTicket(player.getUniqueId().toString(), player.getName(), message,
                type != null ? type.id() : com.ucucraft.tickets.model.Ticket.DEFAULT_TYPE, "game", telegram, List.of());
        sender.sendMessage(messages().get("ticket-created", "id", String.valueOf(ticket.getId()),
                "type", typeName(ticket.getType())));
        sender.sendMessage(messages().line("ticket-created-chat", "id", String.valueOf(ticket.getId()))
                .clickEvent(ClickEvent.runCommand("/ticket chat " + ticket.getId())));
    }

    private void list(CommandSender sender) {
        if (!requireUse(sender) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        List<Ticket> owned = tickets().getByOwner(player.getUniqueId().toString());
        sender.sendMessage(messages().line("list-header"));
        if (owned.isEmpty()) {
            sender.sendMessage(messages().line("list-empty"));
            return;
        }
        owned.forEach(t -> sender.sendMessage(listEntry(t)));
    }

    private void view(CommandSender sender, String[] args) {
        if (!requireUse(sender)) {
            return;
        }
        Ticket ticket = resolve(sender, args, "usage-view");
        if (ticket == null) {
            return;
        }
        if (!canAccess(sender, ticket)) {
            sender.sendMessage(messages().get("not-your-ticket"));
            return;
        }
        var menu = sender instanceof Player ? plugin.menu() : null;
        if (menu != null && menu.open((Player) sender, ticket.getId())) {
            return;
        }
        sendDetail(sender, ticket);
    }

    private void comment(CommandSender sender, String[] args) {
        if (!requireUse(sender)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(messages().get("usage-comment"));
            return;
        }
        Ticket ticket = ticketById(sender, args[1]);
        if (ticket == null) {
            return;
        }
        if (!canAccess(sender, ticket)) {
            sender.sendMessage(messages().get("not-your-ticket"));
            return;
        }
        boolean owner = isOwner(sender, ticket);
        AuthorType type = owner ? AuthorType.PLAYER : AuthorType.ADMIN;
        Comment added = tickets().addComment(ticket.getId(), senderName(sender),
                owner ? ((Player) sender).getUniqueId().toString() : null, type, join(args, 2), null);
        if (added != null) {
            sender.sendMessage(messages().get("comment-added", "id", String.valueOf(ticket.getId())));
        }
    }

    private void close(CommandSender sender, String[] args) {
        if (!requireUse(sender)) {
            return;
        }
        Ticket ticket = resolve(sender, args, "usage-close");
        if (ticket == null) {
            return;
        }
        boolean admin = isAdmin(sender);
        boolean owner = isOwner(sender, ticket);
        if (!admin && !(owner && config().allowUserClose())) {
            sender.sendMessage(messages().get(owner ? "close-not-allowed" : "not-your-ticket"));
            return;
        }
        if (!admin && ticket.getBattle() != null) {
            sender.sendMessage(messages().get("battle-ticket-stays"));
            return;
        }
        if (tickets().closeTicket(ticket.getId(), senderName(sender))) {
            sender.sendMessage(messages().get("ticket-closed", "id", String.valueOf(ticket.getId())));
        } else {
            sender.sendMessage(messages().get("ticket-not-found", "id", String.valueOf(ticket.getId())));
        }
    }

    // ---- Admin actions -------------------------------------------------

    private void types(CommandSender sender) {
        if (!requireUse(sender)) {
            return;
        }
        sender.sendMessage(messages().line("types-header"));
        for (var t : config().playerTypes()) {
            sender.sendMessage(messages().line("types-entry", "id", t.id(), "type", typeName(t.id()), "hint", typeHint(t.id()))
                    .clickEvent(ClickEvent.suggestCommand("/ticket create " + t.id() + " ")));
        }
    }

    private void openList(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        var filter = args.length > 1 ? config().type(args[1]) : null;
        List<Ticket> open = tickets().getOpen().stream()
                .filter(t -> filter == null || t.getType().equals(filter.id())).toList();
        sender.sendMessage(messages().line("list-header-admin"));
        if (open.isEmpty()) {
            sender.sendMessage(messages().line("list-empty"));
            return;
        }
        open.forEach(t -> sender.sendMessage(listEntry(t)));
    }

    private void reopen(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        Ticket ticket = resolve(sender, args, "usage-reopen");
        if (ticket == null) {
            return;
        }
        if (tickets().reopenTicket(ticket.getId())) {
            sender.sendMessage(messages().get("ticket-reopened", "id", String.valueOf(ticket.getId())));
        } else {
            sender.sendMessage(messages().get("ticket-not-found", "id", String.valueOf(ticket.getId())));
        }
    }

    private void assign(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(messages().get("usage-assign"));
            return;
        }
        Ticket ticket = ticketById(sender, args[1]);
        if (ticket == null) {
            return;
        }
        String target = args.length >= 3 ? args[2] : senderName(sender);
        boolean unassign = target.equalsIgnoreCase("none") || target.equals("-");
        tickets().assignTicket(ticket.getId(), unassign ? null : target);
        if (unassign) {
            sender.sendMessage(messages().get("ticket-unassigned", "id", String.valueOf(ticket.getId())));
        } else {
            sender.sendMessage(messages().get("ticket-assigned",
                    "id", String.valueOf(ticket.getId()), "assignee", target));
        }
    }

    private void reload(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        plugin.reload();
        sender.sendMessage(messages().get("reload-success"));
    }

    // ---- Rendering -----------------------------------------------------

    private Component listEntry(Ticket ticket) {
        String statusRaw = ticket.isOpen()
                ? messages().raw("status-open") : messages().raw("status-closed");
        String preview = ticket.getMessage().length() > LIST_PREVIEW
                ? ticket.getMessage().substring(0, LIST_PREVIEW) + "…" : ticket.getMessage();
        return messages().line("list-entry",
                        "id", String.valueOf(ticket.getId()),
                        "type", typeName(ticket.getType()),
                        "status", statusRaw,
                        "message", preview)
                .hoverEvent(HoverEvent.showText(
                        messages().line("list-entry-hover", "id", String.valueOf(ticket.getId()))))
                .clickEvent(ClickEvent.runCommand("/ticket view " + ticket.getId()));
    }

    private void sendDetail(CommandSender sender, Ticket ticket) {
        String statusRaw = ticket.isOpen()
                ? messages().raw("status-open") : messages().raw("status-closed");
        String assignee = ticket.getAssignee() != null ? ticket.getAssignee() : messages().raw("none");
        sender.sendMessage(messages().line("view-header", "id", String.valueOf(ticket.getId())));
        sender.sendMessage(messages().line("view-status", "status", statusRaw));
        sender.sendMessage(messages().line("view-type", "type", typeName(ticket.getType()),
                "source", messages().raw("source-" + ticket.getSource())));
        sender.sendMessage(messages().line("view-owner", "owner", ticket.getOwnerName()));
        sender.sendMessage(messages().line("view-assignee", "assignee", assignee));
        sender.sendMessage(messages().line("view-created",
                "date", com.ucucraft.tickets.util.TimeFormat.format(ticket.getCreatedAt())));
        sender.sendMessage(messages().line("view-message", "message", ticket.getMessage()));
        if (!ticket.getAttachments().isEmpty()) {
            sender.sendMessage(messages().line("view-photos", "count", String.valueOf(ticket.getAttachments().size())));
        }
        sender.sendMessage(messages().line("view-comments-header"));
        if (ticket.getComments().isEmpty()) {
            sender.sendMessage(messages().line("view-no-comments"));
        } else {
            for (Comment c : ticket.getComments()) {
                sender.sendMessage(messages().line("view-comment-entry",
                        "author", c.getAuthor(),
                        "date", com.ucucraft.tickets.util.TimeFormat.format(c.getTimestamp()),
                        "message", c.getAttachment() == null ? c.getText() : c.getText() + " " + messages().raw("photo-note")));
            }
        }
    }

    private void sendHelp(CommandSender sender) {
        Messages m = messages();
        sender.sendMessage(m.line("help-header"));
        sender.sendMessage(m.line("help-menu"));
        sender.sendMessage(m.line("help-create"));
        sender.sendMessage(m.line("help-types"));
        sender.sendMessage(m.line("help-list"));
        sender.sendMessage(m.line("help-view"));
        sender.sendMessage(m.line("help-comment"));
        sender.sendMessage(m.line("help-close"));
        sender.sendMessage(m.line("help-chat"));
        if (plugin.battles() != null) {
            sender.sendMessage(m.line("help-battle"));
            sender.sendMessage(m.line("help-battle-counter"));
        }
        if (isAdmin(sender)) {
            sender.sendMessage(m.line("help-admin-header"));
            sender.sendMessage(m.line("help-open"));
            sender.sendMessage(m.line("help-reopen"));
            sender.sendMessage(m.line("help-assign"));
            if (plugin.battles() != null) {
                sender.sendMessage(m.line("help-battle-staff"));
            }
            sender.sendMessage(m.line("help-reload"));
        }
    }

    // ---- Helpers -------------------------------------------------------

    /** Resolves args[1] as a ticket id, sending the given usage/error message on failure. */
    private Ticket resolve(CommandSender sender, String[] args, String usageKey) {
        if (args.length < 2) {
            sender.sendMessage(messages().get(usageKey));
            return null;
        }
        return ticketById(sender, args[1]);
    }

    private Ticket ticketById(CommandSender sender, String idArg) {
        int id;
        try {
            id = Integer.parseInt(idArg);
        } catch (NumberFormatException e) {
            sender.sendMessage(messages().get("invalid-id", "id", idArg));
            return null;
        }
        Ticket ticket = tickets().get(id);
        if (ticket == null) {
            sender.sendMessage(messages().get("ticket-not-found", "id", String.valueOf(id)));
        }
        return ticket;
    }

    private boolean canAccess(CommandSender sender, Ticket ticket) {
        return isAdmin(sender) || isOwner(sender, ticket);
    }

    private boolean isOwner(CommandSender sender, Ticket ticket) {
        return sender instanceof Player player
                && ticket.involves(player.getUniqueId().toString());
    }

    private boolean isAdmin(CommandSender sender) {
        return sender.hasPermission(config().permAdmin());
    }

    private boolean requireUse(CommandSender sender) {
        if (sender.hasPermission(config().permUse()) || isAdmin(sender)) {
            return true;
        }
        sender.sendMessage(messages().get("no-permission"));
        return false;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (isAdmin(sender)) {
            return true;
        }
        sender.sendMessage(messages().get("no-permission"));
        return false;
    }

    private boolean requirePlayer(CommandSender sender) {
        if (sender instanceof Player) {
            return true;
        }
        sender.sendMessage(messages().get("player-only"));
        return false;
    }

    private String senderName(CommandSender sender) {
        return sender instanceof Player ? sender.getName() : "Console";
    }

    private String typeName(String id) {
        String key = "type-" + id;
        String name = messages().raw(key);
        return name.equals(key) ? id : name;
    }

    private String typeHint(String id) {
        String key = "type-" + id + "-hint";
        String hint = messages().raw(key);
        return hint.equals(key) ? "" : hint;
    }

    private String join(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 2 && (args[0].equalsIgnoreCase("create") || args[0].equalsIgnoreCase("new")
                || (args[0].equalsIgnoreCase("open") && isAdmin(sender)))) {
            String start = args[1].toLowerCase();
            return (args[0].equalsIgnoreCase("open") ? config().types() : config().playerTypes()).stream().map(t -> t.id()).filter(id -> id.startsWith(start)).toList();
        }
        if (args.length == 2 && List.of("view", "comment", "close", "chat", "reopen", "assign").contains(args[0].toLowerCase())
                && sender instanceof Player player) {
            List<Ticket> pool = isAdmin(sender) ? tickets().getOpen() : tickets().getByOwner(player.getUniqueId().toString());
            return pool.stream().map(t -> String.valueOf(t.getId())).filter(id -> id.startsWith(args[1])).limit(20).toList();
        }
        if (args.length > 1 && args[0].equalsIgnoreCase("battle") && plugin.battles() != null) {
            return plugin.battles().complete(sender, args);
        }
        if (args.length != 1) {
            return List.of();
        }
        List<String> subs = new ArrayList<>(
                Arrays.asList("menu", "create", "types", "list", "view", "comment", "chat", "close", "help"));
        if (isAdmin(sender)) {
            subs.addAll(Arrays.asList("open", "reopen", "assign", "reload"));
        }
        if (plugin.battles() != null) {
            subs.add("battle");
        }
        String prefix = args[0].toLowerCase();
        return subs.stream().filter(s -> s.startsWith(prefix)).toList();
    }
}

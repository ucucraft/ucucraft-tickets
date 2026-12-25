package com.ucucraft.tickets.menu;

import com.ucucraft.tickets.TicketsPlugin;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Comment;
import com.ucucraft.tickets.model.Ticket;
import com.ucucraft.tickets.util.TimeFormat;
import com.ucucraft.ui.paper.MenuHost;
import com.ucucraft.ui.paper.MenuTile;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Opens the ticket screens on the Countries menu host (the same floating menus as the Charter
 * Hall and the class menu) and adds a Tickets tile to its main screen. Without Countries,
 * {@code /ticket} stays in chat. Everything here runs on the server thread.
 */
public final class TicketMenu {

    private static final int PREVIEW = 60;

    private final TicketsPlugin plugin;
    private final MenuHost host;

    private TicketMenu(TicketsPlugin plugin, MenuHost host) {
        this.plugin = plugin;
        this.host = host;
    }

    /** Null when Countries, which owns the menu pack and seat, is missing or too old. */
    public static TicketMenu connect(TicketsPlugin plugin) {
        if (plugin.getServer().getPluginManager().getPlugin("Countries") == null) {
            return null;
        }
        try {
            MenuHost host = plugin.getServer().getServicesManager().load(MenuHost.class);
            if (host == null) {
                return null;
            }
            TicketMenu menu = new TicketMenu(plugin, host);
            menu.addTile();
            return menu;
        } catch (NoClassDefFoundError e) {
            return null;
        }
    }

    private void addTile() {
        try {
            host.addTile(new MenuTile(plugin, "tickets", "minecraft:writable_book",
                    player -> plain("menu.tile", Map.of()),
                    player -> {
                        long open = plugin.ticketManager().getByOwner(player.getUniqueId().toString()).stream()
                                .filter(Ticket::isOpen).count();
                        return open == 0 ? plain("menu.tile-none", Map.of())
                                : plain("menu.tile-open", Map.of("count", String.valueOf(open)));
                    },
                    player -> plain("menu.tile-tip", Map.of()),
                    player -> new TicketsScreen(model(player))));
        } catch (NoSuchMethodError | NoClassDefFoundError olderCountries) {
            // A Countries build without hall tiles: /ticket still opens the menu.
        }
    }

    /** False when the player cannot sit down for a menu right now, so the caller can answer in chat. */
    public boolean open(Player player) {
        if (!host.canOpen(player)) {
            return false;
        }
        host.openMenu(player, new TicketsScreen(model(player)));
        return true;
    }

    /** Opens one ticket's page straight away. */
    public boolean open(Player player, int ticket) {
        if (!host.canOpen(player)) {
            return false;
        }
        var session = host.openMenu(player, new TicketsScreen(model(player)));
        if (session != null) {
            session.push(new TicketScreen(model(player), ticket));
        }
        return true;
    }

    public void closeAll(Iterable<? extends Player> players) {
        try {
            host.removeTile("tickets");
        } catch (NoSuchMethodError olderCountries) {
            // Nothing was added.
        }
        for (Player player : players) {
            var session = host.currentMenu(player);
            if (session != null && (session.top() instanceof TicketsScreen || session.top() instanceof TicketScreen)) {
                session.close();
            }
        }
    }

    TicketsModel model(Player player) {
        return new TicketsModel() {
            private String me() {
                return player.getUniqueId().toString();
            }

            @Override
            public String text(String key, Map<String, String> placeholders) {
                return plain(key, placeholders);
            }

            @Override
            public boolean admin() {
                return player.hasPermission(plugin.pluginConfig().permAdmin());
            }

            @Override
            public int maxLength() {
                return plugin.pluginConfig().maxMessageLength();
            }

            @Override
            public List<Kind> kinds() {
                return plugin.pluginConfig().playerTypes().stream()
                        .map(t -> new Kind(t.id(), typeName(t.id()), typeHint(t.id()))).toList();
            }

            @Override
            public List<Row> mine() {
                return plugin.ticketManager().getByOwner(me()).stream().map(TicketMenu.this::row).toList();
            }

            @Override
            public List<Row> open() {
                return admin() ? plugin.ticketManager().getOpen().stream().map(TicketMenu.this::row).toList() : List.of();
            }

            @Override
            public Detail detail(int id) {
                Ticket t = plugin.ticketManager().get(id);
                if (t == null || !(admin() || t.involves(me()))) {
                    return null;
                }
                List<Line> lines = new ArrayList<>();
                for (Comment c : t.getComments()) {
                    String text = c.getAttachment() == null ? c.getText() : c.getText() + " " + plain("photo-note", Map.of());
                    lines.add(new Line(c.getAuthor(), c.getType() == AuthorType.ADMIN || c.getType() == AuthorType.TELEGRAM, TimeFormat.format(c.getTimestamp()), text));
                }
                boolean owner = t.involves(me());
                boolean admin = admin();
                Integer chat = plugin.ticketChat().ticketOf(player.getUniqueId());
                return new Detail(t.getId(), typeName(t.getType()), t.isOpen(), t.getOwnerName(), t.getAssignee(),
                        TimeFormat.format(t.getCreatedAt()), t.getMessage(), t.getAttachments().size(), lines,
                        t.isOpen() && (admin || (owner && plugin.pluginConfig().allowUserClose() && t.getBattle() == null)),
                        !t.isOpen() && admin,
                        admin && t.isOpen() && !player.getName().equals(t.getAssignee()),
                        chat != null && chat == t.getId());
            }

            @Override
            public Created create(String kind, String text) {
                if (text.length() > maxLength()) {
                    return new Created(-1, "message-too-long");
                }
                int max = plugin.pluginConfig().maxOpenPerUser();
                if (max > 0 && plugin.ticketManager().countOpenByOwner(me()) >= max) {
                    return new Created(-1, "menu.max-open");
                }
                Long telegram = plugin.pluginConfig().telegramNotifyLinked()
                        ? plugin.identity().telegramOf(player.getUniqueId()) : null;
                var type = plugin.pluginConfig().type(kind);
                Ticket t = plugin.ticketManager().createTicket(me(), player.getName(), text,
                        type != null ? type.id() : Ticket.DEFAULT_TYPE, "game", telegram, List.of());
                return new Created(t.getId(), null);
            }

            @Override
            public String reply(int id, String text) {
                Ticket t = plugin.ticketManager().get(id);
                boolean owner = t != null && t.involves(me());
                if (t == null || !(owner || admin())) {
                    return "menu.gone";
                }
                if (text.length() > maxLength()) {
                    return "message-too-long";
                }
                if (!t.isOpen() && owner) {
                    plugin.ticketManager().reopenTicket(id); // Writing again reopens, as in Telegram.
                }
                plugin.ticketManager().addComment(id, player.getName(), owner ? me() : null,
                        owner ? AuthorType.PLAYER : AuthorType.ADMIN, text, null);
                return null;
            }

            @Override
            public String close(int id) {
                Detail d = detail(id);
                if (d == null || !d.canClose()) {
                    return "menu.cannot";
                }
                return plugin.ticketManager().closeTicket(id, player.getName()) ? null : "menu.cannot";
            }

            @Override
            public String reopen(int id) {
                if (!admin()) {
                    return "menu.cannot";
                }
                return plugin.ticketManager().reopenTicket(id) ? null : "menu.cannot";
            }

            @Override
            public String take(int id) {
                if (!admin()) {
                    return "menu.cannot";
                }
                return plugin.ticketManager().assignTicket(id, player.getName()) ? null : "menu.gone";
            }

            @Override
            public String chat(int id) {
                Ticket t = plugin.ticketManager().get(id);
                if (t == null || !(admin() || t.involves(me()))) {
                    return "menu.gone";
                }
                if (!t.isOpen()) {
                    return "menu.chat-closed";
                }
                plugin.ticketChat().enter(player, t);
                return null;
            }
        };
    }

    private TicketsModel.Row row(Ticket t) {
        String message = t.getMessage().replace('\n', ' ');
        String preview = message.length() > PREVIEW ? message.substring(0, PREVIEW) + "…" : message;
        return new TicketsModel.Row(t.getId(), typeName(t.getType()), t.isOpen(), t.getOwnerName(), preview,
                t.getComments().size());
    }

    private String typeName(String id) {
        String key = "type-" + id;
        String name = plugin.messages().raw(key);
        return name.equals(key) ? id : plain(key, Map.of());
    }

    private String typeHint(String id) {
        String key = "type-" + id + "-hint";
        return plugin.messages().raw(key).equals(key) ? "" : plain(key, Map.of());
    }

    private String plain(String key, Map<String, String> placeholders) {
        String[] pairs = new String[placeholders.size() * 2];
        int i = 0;
        for (var e : placeholders.entrySet()) {
            pairs[i++] = e.getKey();
            pairs[i++] = e.getValue();
        }
        return PlainTextComponentSerializer.plainText().serialize(plugin.messages().line(key, pairs));
    }
}

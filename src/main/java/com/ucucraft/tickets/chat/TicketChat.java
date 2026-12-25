package com.ucucraft.tickets.chat;

import com.ucucraft.tickets.TicketsPlugin;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Ticket;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Ticket chat: while a player is in a ticket's chat, what they type in normal chat goes into the
 * ticket as a comment instead of to everyone. Owners, members and staff may join the same
 * ticket's chat and see each other's lines live; Telegram gets them through the usual comment
 * notifications. The action bar reminds the player where their chat goes.
 */
public final class TicketChat implements Listener {

    private static final long HINT_TICKS = 40;

    private final TicketsPlugin plugin;
    /** Player id to the ticket id their chat goes to. */
    private final Map<UUID, Integer> active = new ConcurrentHashMap<>();
    private BukkitTask hints;

    public TicketChat(TicketsPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        hints = Bukkit.getScheduler().runTaskTimer(plugin, this::showHints, HINT_TICKS, HINT_TICKS);
    }

    public void stop() {
        if (hints != null) {
            hints.cancel();
            hints = null;
        }
        active.clear();
    }

    /** The ticket this player's chat goes to, or null. */
    public Integer ticketOf(UUID player) {
        return active.get(player);
    }

    /** Players whose chat goes to this ticket. */
    public Set<UUID> in(int ticket) {
        return active.entrySet().stream().filter(e -> e.getValue() == ticket).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    public void enter(Player player, Ticket ticket) {
        active.put(player.getUniqueId(), ticket.getId());
        player.sendMessage(plugin.messages().get("chat-entered", "id", String.valueOf(ticket.getId())));
        showHint(player, ticket.getId());
    }

    /** Takes the player out of ticket chat; false when they were not in one. */
    public boolean leave(Player player) {
        Integer was = active.remove(player.getUniqueId());
        if (was == null) {
            return false;
        }
        player.sendMessage(plugin.messages().get("chat-left", "id", String.valueOf(was)));
        ActionBars.clear(plugin, player);
        return true;
    }

    /** Ends the chat for everyone in it, after the ticket closed. */
    public void ended(int ticket) {
        for (UUID id : in(ticket)) {
            active.remove(id);
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.sendMessage(plugin.messages().get("chat-ended", "id", String.valueOf(ticket)));
                ActionBars.clear(plugin, player);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Integer id = active.get(player.getUniqueId());
        if (id == null) {
            return;
        }
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).strip();
        if (text.isEmpty()) {
            return;
        }
        Ticket ticket = plugin.ticketManager().get(id);
        boolean participant = ticket != null && ticket.involves(player.getUniqueId().toString());
        boolean admin = player.hasPermission(plugin.pluginConfig().permAdmin());
        if (ticket == null || !ticket.isOpen() || !(participant || admin)) {
            active.remove(player.getUniqueId());
            player.sendMessage(plugin.messages().get("chat-ended", "id", String.valueOf(id)));
            return;
        }
        int max = plugin.pluginConfig().maxMessageLength();
        if (text.length() > max) {
            player.sendMessage(plugin.messages().get("message-too-long", "max", String.valueOf(max)));
            return;
        }
        // The manager is thread-safe; the in-game notifier hops to the main thread to show the line.
        plugin.ticketManager().addComment(id, player.getName(), participant ? player.getUniqueId().toString() : null,
                participant ? AuthorType.PLAYER : AuthorType.ADMIN, text, null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        active.remove(event.getPlayer().getUniqueId());
    }

    private void showHints() {
        for (var entry : active.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                showHint(player, entry.getValue());
            }
        }
    }

    private void showHint(Player player, int ticket) {
        ActionBars.send(plugin, player, plugin.messages().line("chat-hint", "id", String.valueOf(ticket)));
    }
}

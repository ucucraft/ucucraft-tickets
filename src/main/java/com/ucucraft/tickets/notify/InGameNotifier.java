package com.ucucraft.tickets.notify;

import com.ucucraft.tickets.chat.TicketChat;
import com.ucucraft.tickets.config.Messages;
import com.ucucraft.tickets.config.PluginConfig;
import com.ucucraft.tickets.manager.TicketListener;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Comment;
import com.ucucraft.tickets.model.Ticket;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Delivers ticket events to online players. All Bukkit access runs on the main thread.
 * Players in a ticket's chat see each new comment as a chat line; everyone else who should hear
 * about it (the owners for staff replies, staff with the notify permission for owner replies)
 * gets a notice they can click to open the ticket.
 */
public class InGameNotifier implements TicketListener {

    private final Plugin plugin;
    private final PluginConfig config;
    private final Messages messages;
    private final TicketChat chat;

    public InGameNotifier(Plugin plugin, PluginConfig config, Messages messages, TicketChat chat) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.chat = chat;
    }

    @Override
    public void onTicketCreated(Ticket ticket) {
        Component msg = messages.get("notify-new-ticket",
                "id", String.valueOf(ticket.getId()),
                "type", typeName(ticket.getType()),
                "source", messages.raw("source-" + ticket.getSource()),
                "owner", ticket.getOwnerName(),
                "message", ticket.getMessage())
                .clickEvent(ClickEvent.runCommand("/ticket view " + ticket.getId()));
        sync(() -> notifyAdmins(msg, Set.of()));
    }

    @Override
    public void onTicketClosed(Ticket ticket, String closedBy) {
        if (closedBy == null) {
            // A battle ticket: everyone has just heard how the battle ended.
            sync(() -> chat.ended(ticket.getId()));
            return;
        }
        Component msg = messages.get("notify-owner-closed",
                "id", String.valueOf(ticket.getId()), "by", closedBy);
        sync(() -> {
            chat.ended(ticket.getId());
            notifyOwners(ticket, msg, new HashSet<>(), closedBy);
        });
    }

    @Override
    public void onCommentAdded(Ticket ticket, Comment comment) {
        String id = String.valueOf(ticket.getId());
        String text = withPhoto(comment);
        if (comment.getType() == AuthorType.SYSTEM) {
            // Countries tells both countries itself; only staff in the ticket's chat would miss it.
            Component event = messages.get("chat-line-event", "id", id, "message", text);
            sync(() -> chat.in(ticket.getId()).stream().filter(viewer -> !ticket.involves(viewer.toString())).map(Bukkit::getPlayer)
                    .filter(java.util.Objects::nonNull).forEach(player -> player.sendMessage(event)));
            return;
        }
        Component line = messages.get(comment.getType() == AuthorType.PLAYER ? "chat-line" : "chat-line-staff",
                "id", id, "author", comment.getAuthor(), "message", text);
        sync(() -> {
            // Live line for everyone in this ticket's chat, the author included (their chat was held back).
            Set<UUID> shown = new HashSet<>();
            for (UUID viewer : chat.in(ticket.getId())) {
                Player player = Bukkit.getPlayer(viewer);
                if (player != null) {
                    player.sendMessage(line);
                    shown.add(viewer);
                }
            }
            Component reply = messages.get("notify-owner-reply", "id", id, "author", comment.getAuthor(), "message", text)
                    .clickEvent(ClickEvent.runCommand("/ticket view " + ticket.getId()));
            notifyOwners(ticket, reply, shown, comment.getAuthor());
            if (comment.getType() == AuthorType.PLAYER) {
                Component msg = messages.get("notify-admin-comment", "id", id, "author", comment.getAuthor(), "message", text)
                        .clickEvent(ClickEvent.runCommand("/ticket view " + ticket.getId()));
                notifyAdmins(msg, shown);
            }
        });
    }

    private String typeName(String id) {
        String key = "type-" + id;
        String name = messages.raw(key);
        return name.equals(key) ? id : name;
    }

    private String withPhoto(Comment comment) {
        return comment.getAttachment() == null ? comment.getText() : comment.getText() + " " + messages.raw("photo-note");
    }

    private void notifyAdmins(Component message, Set<UUID> skip) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!skip.contains(player.getUniqueId()) && player.hasPermission(config.permNotify())) {
                player.sendMessage(message);
            }
        }
    }

    /** Tells every online owner and member, except those in skip and the one who caused it, and adds them to skip. */
    private void notifyOwners(Ticket ticket, Component message, Set<UUID> skip, String causedBy) {
        for (String id : ticket.participants()) {
            if (id.startsWith(Ticket.GUEST_PREFIX)) {
                continue; // A Telegram guest has no Minecraft account to tell.
            }
            UUID uuid;
            try {
                uuid = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                continue;
            }
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && !skip.contains(uuid) && !player.getName().equals(causedBy)) {
                player.sendMessage(message);
                skip.add(uuid);
            }
        }
    }

    private void sync(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}

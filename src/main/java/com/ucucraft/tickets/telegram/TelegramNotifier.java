package com.ucucraft.tickets.telegram;

import com.ucucraft.tickets.config.Messages;
import com.ucucraft.tickets.config.PluginConfig;
import com.ucucraft.tickets.manager.TicketListener;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Comment;
import com.ucucraft.tickets.model.Ticket;
import com.ucucraft.tickets.model.TicketType;
import com.ucucraft.tickets.telegram.TelegramClient.Button;

import java.util.List;

/**
 * Sends ticket events to Telegram: to the staff chat (and forum topic) of the ticket's type, and
 * everything else its owners should hear to their own Telegram, when they can be reached there.
 */
public class TelegramNotifier implements TicketListener {

    private final PluginConfig config;
    private final Messages messages;
    private final TelegramClient client;
    private final TelegramBot bot;

    public TelegramNotifier(PluginConfig config, Messages messages, TelegramClient client, TelegramBot bot) {
        this.config = config;
        this.messages = messages;
        this.client = client;
        this.bot = bot;
    }

    /** Sends to the default staff chat. */
    public void send(String text) {
        client.sendMessageAsync(config.telegramChatId(), config.telegramPrefix() + text);
    }

    private void toStaff(Ticket ticket, String text, List<List<Button>> rows, String photo) {
        TicketType type = config.type(ticket.getType());
        String chat = config.staffChat(type);
        if (chat == null || chat.isBlank()) {
            return;
        }
        int topic = type == null ? 0 : type.topicId();
        client.send(chat, topic, config.telegramPrefix() + text, rows);
        if (photo != null) {
            client.sendPhoto(chat, topic, photo, "#" + ticket.getId(), List.of());
        }
    }

    /** A photo from the ticket's own text, after the message about the ticket. */
    private void toStaffPhoto(Ticket ticket, String photo, String caption) {
        TicketType type = config.type(ticket.getType());
        String chat = config.staffChat(type);
        if (chat != null && !chat.isBlank()) {
            client.sendPhoto(chat, type == null ? 0 : type.topicId(), photo, config.telegramPrefix() + caption, List.of());
        }
    }

    /** {@code exceptId}: the owner this comes from, or null. */
    private void toOwners(Ticket ticket, String exceptId, String text, String photo) {
        for (String chat : bot.ownerChats(ticket, exceptId)) {
            client.send(chat, 0, config.telegramPrefix() + text, bot.viewButtons(ticket));
            if (photo != null) {
                client.sendPhoto(chat, 0, photo, "#" + ticket.getId(), List.of());
            }
        }
    }

    @Override
    public void onTicketCreated(Ticket ticket) {
        if (ticket.getBattle() != null) {
            // Opened in game for two leaders: both get a message here that they can answer.
            toOwners(ticket, null, messages.raw("tg-p-battle", "id", String.valueOf(ticket.getId()),
                    "type", bot.typeName(ticket.getType()), "message", ticket.getMessage()), null);
        }
        if (!config.telegramNotifyNewTicket()) {
            return;
        }
        toStaff(ticket, messages.raw("tg-new-ticket",
                "id", String.valueOf(ticket.getId()),
                "type", bot.typeName(ticket.getType()),
                "owner", ticket.getOwnerName(),
                "source", messages.raw("source-" + ticket.getSource()),
                "message", ticket.getMessage()), bot.staffButtons(ticket), null);
        for (String photo : ticket.getAttachments()) {
            toStaffPhoto(ticket, photo, messages.raw("tg-photo-of", "id", String.valueOf(ticket.getId())));
        }
    }

    @Override
    public void onTicketClosed(Ticket ticket, String closedBy) {
        if (closedBy == null) {
            return; // A battle ticket: how the battle ended was the message just before.
        }
        if (config.telegramNotifyClosed()) {
            toStaff(ticket, messages.raw("tg-closed",
                    "id", String.valueOf(ticket.getId()), "type", bot.typeName(ticket.getType()), "by", closedBy),
                    bot.staffButtons(ticket), null);
        }
        toOwners(ticket, closedBy.equals(ticket.getOwnerName()) ? ticket.getOwnerUuid() : null, messages.raw("tg-p-closed-by-staff",
                "id", String.valueOf(ticket.getId()), "type", bot.typeName(ticket.getType()), "by", closedBy), null);
    }

    @Override
    public void onCommentAdded(Ticket ticket, Comment comment) {
        String id = String.valueOf(ticket.getId());
        String type = bot.typeName(ticket.getType());
        if (comment.getType() == AuthorType.SYSTEM) {
            toOwners(ticket, null, messages.raw("tg-p-event", "id", id, "type", type, "message", comment.getText()), null);
            if (config.telegramNotifyComment()) {
                toStaff(ticket, messages.raw("tg-event", "id", id, "type", type, "message", comment.getText()),
                        bot.staffButtons(ticket), null);
            }
            return;
        }
        if (comment.getType() == AuthorType.PLAYER) {
            toOwners(ticket, comment.getAuthorId(), messages.raw("tg-p-member-reply", "id", id, "type", type,
                    "author", comment.getAuthor(), "message", comment.getText()), comment.getAttachment());
            if (config.telegramNotifyComment()) {
                toStaff(ticket, messages.raw("tg-comment", "id", id, "type", type,
                        "author", comment.getAuthor(), "message", comment.getText()),
                        bot.staffButtons(ticket), comment.getAttachment());
            }
            return;
        }
        // Staff wrote: the owners hear it in Telegram, and staff chats hear what in-game staff said.
        toOwners(ticket, null, messages.raw("tg-p-staff-reply", "id", id, "type", type,
                "author", comment.getAuthor(), "message", comment.getText()), comment.getAttachment());
        if (comment.getType() == AuthorType.ADMIN && config.telegramNotifyComment()) {
            toStaff(ticket, messages.raw("tg-comment", "id", id, "type", type,
                    "author", comment.getAuthor(), "message", comment.getText()), List.of(), null);
        }
    }
}

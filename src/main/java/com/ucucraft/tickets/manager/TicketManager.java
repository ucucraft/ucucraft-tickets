package com.ucucraft.tickets.manager;

import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Comment;
import com.ucucraft.tickets.model.Ticket;
import com.ucucraft.tickets.model.TicketStatus;
import com.ucucraft.tickets.storage.TicketData;
import com.ucucraft.tickets.storage.TicketStorage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;


/**
 * Owns all ticket state and persistence. Every mutation is synchronized and
 * persisted, then fires events to registered listeners outside the lock.
 * Safe to call from any thread.
 */
public class TicketManager {

    private final TicketStorage storage;
    private final Map<Integer, Ticket> tickets = new LinkedHashMap<>();
    private final List<TicketListener> listeners = new CopyOnWriteArrayList<>();
    /** Telegram users the bot may write to. */
    private final Set<Long> telegramUsers = new LinkedHashSet<>();
    private int nextId;

    public TicketManager(TicketStorage storage) {
        this.storage = storage;
        TicketData data = storage.load();
        this.nextId = Math.max(1, data.nextId);
        for (Ticket ticket : data.tickets) {
            tickets.put(ticket.getId(), ticket);
        }
        if (data.telegramUsers != null) {
            telegramUsers.addAll(data.telegramUsers);
        } else {
            // Before they were remembered: whoever opened a ticket in Telegram has started the bot.
            data.tickets.stream().filter(t -> t.getTelegramChat() != null && t.getSource().equals("telegram"))
                    .forEach(t -> telegramUsers.add(t.getTelegramChat()));
        }
    }

    public void addListener(TicketListener listener) {
        listeners.add(listener);
    }

    public void removeListener(TicketListener listener) {
        listeners.remove(listener);
    }

    public Ticket createTicket(String ownerUuid, String ownerName, String message) {
        return createTicket(ownerUuid, ownerName, message, Ticket.DEFAULT_TYPE, "game", null, List.of());
    }

    /**
     * Opens a ticket of a type. {@code telegramChat} is the owner's Telegram user id, so staff
     * replies reach them there too; {@code attachments} are Telegram photo file ids.
     */
    public Ticket createTicket(String ownerUuid, String ownerName, String message, String type,
                               String source, Long telegramChat, List<String> attachments) {
        return create(ownerUuid, ownerName, message, ticket -> {
            ticket.setType(type);
            ticket.setSource(source);
            ticket.setTelegramChat(telegramChat);
            ticket.getAttachments().addAll(attachments);
        });
    }

    /** Opens the ticket of a battle, owned by the leaders of both countries. */
    public Ticket createBattle(String attackerUuid, String attackerName, String defenderUuid, String message, int battle) {
        return create(attackerUuid, attackerName, message, ticket -> {
            ticket.setType(Ticket.BATTLE_TYPE);
            ticket.setSource("game");
            ticket.setBattle(battle);
            ticket.getMembers().add(defenderUuid);
        });
    }

    private Ticket create(String ownerUuid, String ownerName, String message, Consumer<Ticket> details) {
        Ticket ticket;
        synchronized (this) {
            ticket = new Ticket(nextId++, ownerUuid, ownerName, message, System.currentTimeMillis());
            details.accept(ticket);
            tickets.put(ticket.getId(), ticket);
            save();
        }
        listeners.forEach(l -> l.onTicketCreated(ticket));
        return ticket;
    }

    /** The ticket of this battle, or null. */
    public synchronized Ticket byBattle(int battle) {
        return tickets.values().stream().filter(t -> t.getBattle() != null && t.getBattle() == battle).findFirst().orElse(null);
    }

    public synchronized Ticket get(int id) {
        return tickets.get(id);
    }

    public synchronized List<Ticket> getOpen() {
        return sorted(tickets.values().stream().filter(Ticket::isOpen).toList());
    }

    /** Tickets this player owns or is a member of, newest first. */
    public synchronized List<Ticket> getByOwner(String ownerUuid) {
        return sorted(tickets.values().stream()
                .filter(t -> t.involves(ownerUuid)).toList());
    }

    /** Tickets owned by any of these owner ids, newest first. */
    public synchronized List<Ticket> getByOwners(java.util.Collection<String> owners) {
        return sorted(tickets.values().stream().filter(t -> t.participants().stream().anyMatch(owners::contains)).toList());
    }

    /** For the limit on open tickets; battles have limits of their own. */
    public synchronized int countOpenByOwner(String ownerUuid) {
        return (int) tickets.values().stream()
                .filter(t -> t.isOpen() && t.getBattle() == null && t.getOwnerUuid().equals(ownerUuid)).count();
    }

    /** {@code closedBy} is null for a battle ticket that closed because the battle is over. */
    public boolean closeTicket(int id, String closedBy) {
        Ticket ticket;
        synchronized (this) {
            ticket = tickets.get(id);
            if (ticket == null || !ticket.isOpen()) {
                return false;
            }
            ticket.setStatus(TicketStatus.CLOSED);
            ticket.setClosedAt(System.currentTimeMillis());
            ticket.setClosedBy(closedBy);
            save();
        }
        listeners.forEach(l -> l.onTicketClosed(ticket, closedBy));
        return true;
    }

    public boolean reopenTicket(int id) {
        Ticket ticket;
        synchronized (this) {
            ticket = tickets.get(id);
            if (ticket == null || ticket.isOpen()) {
                return false;
            }
            ticket.setStatus(TicketStatus.OPEN);
            ticket.setClosedAt(0);
            ticket.setClosedBy(null);
            save();
        }
        listeners.forEach(l -> l.onTicketReopened(ticket));
        return true;
    }

    public synchronized boolean assignTicket(int id, String assignee) {
        Ticket ticket = tickets.get(id);
        if (ticket == null) {
            return false;
        }
        ticket.setAssignee(assignee);
        save();
        return true;
    }

    /** Adds a further owner; false when the ticket is missing or already has them. */
    public synchronized boolean addMember(int id, String uuid) {
        Ticket ticket = tickets.get(id);
        if (ticket == null || ticket.involves(uuid)) {
            return false;
        }
        ticket.getMembers().add(uuid);
        save();
        return true;
    }

    public Comment addComment(int id, String author, AuthorType type, String text) {
        return addComment(id, author, type, text, null);
    }

    /** Adds a comment, with a Telegram photo file id when {@code attachment} is not null. */
    public Comment addComment(int id, String author, AuthorType type, String text, String attachment) {
        return addComment(id, author, null, type, text, attachment);
    }

    /** {@code authorId} says which of the ticket's owners wrote it, so the others are told and they aren't. */
    public Comment addComment(int id, String author, String authorId, AuthorType type, String text, String attachment) {
        Ticket ticket;
        Comment comment;
        synchronized (this) {
            ticket = tickets.get(id);
            if (ticket == null) {
                return null;
            }
            comment = new Comment(author, type, text, System.currentTimeMillis());
            comment.setAttachment(attachment);
            comment.setAuthorId(authorId);
            ticket.getComments().add(comment);
            save();
        }
        final Ticket t = ticket;
        final Comment c = comment;
        listeners.forEach(l -> l.onCommentAdded(t, c));
        return comment;
    }

    /** Whether the bot may write to this Telegram user: they started it and haven't blocked it. */
    public synchronized boolean knowsTelegram(long user) {
        return telegramUsers.contains(user);
    }

    public synchronized void setKnowsTelegram(long user, boolean known) {
        if (known ? telegramUsers.add(user) : telegramUsers.remove(user)) {
            save();
        }
    }

    /** Persist current state. Callers already hold the monitor or accept a fresh snapshot. */
    public synchronized void save() {
        TicketData data = new TicketData();
        data.nextId = nextId;
        data.tickets = new ArrayList<>(tickets.values());
        data.telegramUsers = new LinkedHashSet<>(telegramUsers);
        storage.save(data);
    }

    private List<Ticket> sorted(List<Ticket> input) {
        List<Ticket> copy = new ArrayList<>(input);
        copy.sort(Comparator.comparingInt(Ticket::getId).reversed());
        return copy;
    }
}

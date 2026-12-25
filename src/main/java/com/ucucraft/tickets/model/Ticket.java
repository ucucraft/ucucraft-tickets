package com.ucucraft.tickets.model;

import java.util.ArrayList;
import java.util.List;

public class Ticket {

    private int id;
    private String ownerUuid;
    private String ownerName;
    private String message;
    private TicketStatus status;
    private long createdAt;
    private long closedAt;
    private String closedBy;
    private String assignee;
    private List<Comment> comments = new ArrayList<>();
    /** Ticket type id from config.yml; tickets saved before types existed read as {@link #DEFAULT_TYPE}. */
    private String type;
    /** Where it was opened: {@code game} or {@code telegram}. */
    private String source;
    /** The owner's Telegram user id, for replies in Telegram; null when they have none. */
    private Long telegramChat;
    /** Telegram file ids of photos sent with the ticket. */
    private List<String> attachments = new ArrayList<>();
    /**
     * Further owners besides {@link #ownerUuid} (Minecraft UUIDs), for tickets that belong to more
     * than one player, such as a battle between two countries. They see, answer and close it like
     * the owner and hear every reply.
     */
    private List<String> members = new ArrayList<>();

    /** The Countries battle this ticket is about, or null. */
    private Integer battle;

    public static final String DEFAULT_TYPE = "other";
    /** Battle tickets: opened by {@code /ticket battle} only, and closed when the battle is over. */
    public static final String BATTLE_TYPE = "battle";
    /** Owner id prefix of tickets from Telegram users with no linked Minecraft account. */
    public static final String GUEST_PREFIX = "telegram:";

    public Ticket() {
    }

    public Ticket(int id, String ownerUuid, String ownerName, String message, long createdAt) {
        this.id = id;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.message = message;
        this.status = TicketStatus.OPEN;
        this.createdAt = createdAt;
    }

    public int getId() {
        return id;
    }

    public String getOwnerUuid() {
        return ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getMessage() {
        return message;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public void setStatus(TicketStatus status) {
        this.status = status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(long closedAt) {
        this.closedAt = closedAt;
    }

    public String getClosedBy() {
        return closedBy;
    }

    public void setClosedBy(String closedBy) {
        this.closedBy = closedBy;
    }

    public String getAssignee() {
        return assignee;
    }

    public void setAssignee(String assignee) {
        this.assignee = assignee;
    }

    public List<Comment> getComments() {
        if (comments == null) {
            comments = new ArrayList<>();
        }
        return comments;
    }

    public String getType() {
        return type == null || type.isBlank() ? DEFAULT_TYPE : type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getSource() {
        return source == null ? "game" : source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public Long getTelegramChat() {
        return telegramChat;
    }

    public void setTelegramChat(Long telegramChat) {
        this.telegramChat = telegramChat;
    }

    public List<String> getAttachments() {
        if (attachments == null) {
            attachments = new ArrayList<>();
        }
        return attachments;
    }

    public List<String> getMembers() {
        if (members == null) {
            members = new ArrayList<>();
        }
        return members;
    }

    public Integer getBattle() {
        return battle;
    }

    public void setBattle(Integer battle) {
        this.battle = battle;
    }

    /** The owner and every member, owner first. */
    public List<String> participants() {
        List<String> all = new ArrayList<>();
        all.add(ownerUuid);
        for (String member : getMembers()) {
            if (!all.contains(member)) {
                all.add(member);
            }
        }
        return all;
    }

    /** True for the owner or a member. */
    public boolean involves(String uuid) {
        return uuid != null && (uuid.equals(ownerUuid) || getMembers().contains(uuid));
    }

    public boolean isOpen() {
        return status == TicketStatus.OPEN;
    }
}

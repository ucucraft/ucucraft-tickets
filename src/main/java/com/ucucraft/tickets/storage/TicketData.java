package com.ucucraft.tickets.storage;

import com.ucucraft.tickets.model.Ticket;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Serialized container for the whole ticket store. */
public class TicketData {
    public int nextId = 1;
    public List<Ticket> tickets = new ArrayList<>();
    /** Telegram users who have written to the bot, so it may write to them; null in files from before this. */
    public Set<Long> telegramUsers;
}

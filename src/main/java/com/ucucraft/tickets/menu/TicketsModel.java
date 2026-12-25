package com.ucucraft.tickets.menu;

import java.util.List;
import java.util.Map;

/**
 * What the ticket screens read and do, for one viewer. Text comes back plain and translated.
 * Actions return null when they worked, otherwise the language key of the refusal.
 */
public interface TicketsModel {

    /** A ticket kind a player can open. */
    record Kind(String id, String name, String hint) {
    }

    /** One line of a ticket list. */
    record Row(int id, String type, boolean open, String owner, String preview, int comments) {
    }

    /** One message in a ticket's conversation. */
    record Line(String author, boolean staff, String when, String text) {
    }

    /** A ticket as its page shows it. */
    record Detail(int id, String type, boolean open, String owner, String assignee, String created, String message,
                  int photos, List<Line> lines, boolean canClose, boolean canReopen, boolean canTake, boolean inChat) {
    }

    /** The result of opening a ticket: its id, or the refusal's language key. */
    record Created(int id, String refusal) {
    }

    String text(String key, Map<String, String> placeholders);

    default String text(String key) {
        return text(key, Map.of());
    }

    /** May see and manage every ticket. */
    boolean admin();

    int maxLength();

    List<Kind> kinds();

    /** The viewer's own tickets, newest first. */
    List<Row> mine();

    /** Every open ticket, newest first; empty for non-staff. */
    List<Row> open();

    /** Null when the ticket is gone or not the viewer's to see. */
    Detail detail(int id);

    Created create(String kind, String text);

    String reply(int id, String text);

    String close(int id);

    String reopen(int id);

    /** Assigns the ticket to the viewer (staff). */
    String take(int id);

    /** Puts the viewer's chat into this ticket; the menu closes after. */
    String chat(int id);
}

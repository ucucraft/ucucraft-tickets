package com.ucucraft.tickets.battle;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.command.CommandSender;

/**
 * Battle tickets, without naming Countries' classes: {@link BattleTickets} does, and is only loaded
 * when Countries is there. Server thread only, except {@link #telegram}.
 */
public interface BattleDesk {

    /** {@code /ticket battle …}; {@code args[0]} is "battle". */
    void command(CommandSender sender, String[] args);

    List<String> complete(CommandSender sender, String[] args);

    /**
     * {@code /battle …} from Telegram, on any thread; {@code args[0]} is the action. {@code accounts}
     * are the sender's Minecraft accounts, null for staff. {@code answer} gets plain text, also on
     * any thread, or nothing when what happened reaches them as a message about the ticket.
     */
    void telegram(String[] args, List<UUID> accounts, Consumer<String> answer);
}

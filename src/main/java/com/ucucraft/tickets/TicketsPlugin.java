package com.ucucraft.tickets;

import com.ucucraft.tickets.battle.BattleDesk;
import com.ucucraft.tickets.chat.TicketChat;
import com.ucucraft.tickets.command.TicketCommand;
import com.ucucraft.tickets.config.Messages;
import com.ucucraft.tickets.config.PluginConfig;
import com.ucucraft.tickets.identity.Identity;
import com.ucucraft.tickets.listener.AdminJoinListener;
import com.ucucraft.tickets.manager.TicketManager;
import com.ucucraft.tickets.menu.TicketMenu;
import com.ucucraft.tickets.notify.InGameNotifier;
import com.ucucraft.tickets.storage.TicketStorage;
import com.ucucraft.tickets.telegram.TelegramBot;
import com.ucucraft.tickets.telegram.TelegramClient;
import com.ucucraft.tickets.telegram.TelegramNotifier;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

public final class TicketsPlugin extends JavaPlugin {

    private PluginConfig config;
    private Messages messages;
    private TicketManager ticketManager;
    private TicketChat ticketChat;
    /** The floating menu, when Countries hosts one; looked up again until it is found. */
    private TicketMenu menu;
    private boolean menuLooked;
    /** Battle tickets, when Countries has battles; see {@link BattleDesk}. */
    private volatile BattleDesk battles;

    private TelegramNotifier telegramNotifier;
    private TelegramBot telegramBot;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.config = new PluginConfig(this);
        this.messages = new Messages(this, config.language());

        this.ticketManager = new TicketManager(new TicketStorage(this));
        this.ticketChat = new TicketChat(this);
        this.ticketChat.start();
        this.ticketManager.addListener(new InGameNotifier(this, config, messages, ticketChat));

        setupTelegram();

        TicketCommand command = new TicketCommand(this);
        Objects.requireNonNull(getCommand("ticket")).setExecutor(command);
        Objects.requireNonNull(getCommand("ticket")).setTabCompleter(command);

        getServer().getPluginManager().registerEvents(
                new AdminJoinListener(this, config, messages, ticketManager), this);

        // Countries registers its menu host when it enables; look once everything is up.
        getServer().getScheduler().runTask(this, () -> {
            menu();
            connectBattles();
        });

        getLogger().info("UCUCraft Tickets enabled.");
    }

    @Override
    public void onDisable() {
        if (menu != null) {
            menu.closeAll(getServer().getOnlinePlayers());
            menu = null;
        }
        if (ticketChat != null) {
            ticketChat.stop();
        }
        teardownTelegram();
        if (ticketManager != null) {
            ticketManager.save();
        }
        getLogger().info("UCUCraft Tickets disabled.");
    }

    /** Re-reads config.yml and the language file, and restarts the Telegram bot. */
    public void reload() {
        reloadConfig();
        messages.reload(this, config.language());
        teardownTelegram();
        setupTelegram();
    }

    private void setupTelegram() {
        if (!config.telegramEnabled()) {
            return;
        }
        if (config.telegramToken().isBlank() || config.telegramToken().startsWith("PUT-")) {
            getLogger().warning("Telegram is enabled but bot-token is missing; skipping.");
            return;
        }
        if (config.staffChats().isEmpty()) {
            getLogger().warning("No telegram.chat-id is set: staff won't get ticket notifications in Telegram.");
        }
        TelegramClient client = new TelegramClient(config.telegramApiUrl(), config.telegramToken(), getLogger());
        this.telegramBot = new TelegramBot(config, messages, ticketManager, client, getLogger(), this::identity, this::battles);
        this.telegramNotifier = new TelegramNotifier(config, messages, client, telegramBot);
        ticketManager.addListener(telegramNotifier);
        telegramBot.start();
    }

    private void teardownTelegram() {
        if (telegramBot != null) {
            telegramBot.stop();
            telegramBot = null;
        }
        if (telegramNotifier != null) {
            ticketManager.removeListener(telegramNotifier);
            telegramNotifier = null;
        }
    }

    public PluginConfig pluginConfig() {
        return config;
    }

    public Messages messages() {
        return messages;
    }

    public TicketManager ticketManager() {
        return ticketManager;
    }

    public TicketChat ticketChat() {
        return ticketChat;
    }

    /** The ticket menu on the Countries menu host, or null without Countries (then /ticket stays in chat). */
    public TicketMenu menu() {
        if (menu == null && (!menuLooked || getServer().getPluginManager().isPluginEnabled("Countries"))) {
            try {
                // Loading TicketMenu needs Countries' classes, so ask only when it is there.
                menu = getServer().getPluginManager().getPlugin("Countries") == null ? null : TicketMenu.connect(this);
            } catch (LinkageError olderCountries) {
                menu = null;
            }
            if (!menuLooked) {
                getLogger().info(menu != null ? "Tickets menu added to the Countries menu."
                        : "Countries' menu isn't available: /ticket works in chat.");
            }
            menuLooked = true;
        }
        return menu;
    }

    private void connectBattles() {
        if (getServer().getPluginManager().isPluginEnabled("Countries")) {
            try {
                battles = com.ucucraft.tickets.battle.BattleTickets.connect(this);
            } catch (LinkageError olderCountries) {
                battles = null;
            }
        }
    }

    /** Null without a Countries that has battles. */
    public BattleDesk battles() {
        return battles;
    }

    /** The running bot's username, or null when Telegram is off or hasn't answered yet. */
    public String telegramBotName() {
        TelegramBot bot = telegramBot;
        return bot == null ? null : bot.username();
    }

    private volatile Identity identity;

    /**
     * Telegram links from UcucraftAuth when it is installed and enabled. Looked up lazily, so the
     * load order of the two plugins does not matter.
     */
    public Identity identity() {
        Identity current = identity;
        if (current == null || !current.available()) {
            current = getServer().getPluginManager().isPluginEnabled("UcucraftAuth")
                    ? com.ucucraft.tickets.identity.AuthIdentity.create() : Identity.NONE;
            identity = current;
        }
        return current;
    }
}

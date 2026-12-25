package com.ucucraft.tickets.battle;

import com.ucucraft.countries.api.BattleEvent;
import com.ucucraft.countries.api.BattleService;
import com.ucucraft.countries.api.CountriesAPI;
import com.ucucraft.countries.api.CountryView;
import com.ucucraft.countries.api.LeaderCheck;
import com.ucucraft.tickets.TicketsPlugin;
import com.ucucraft.tickets.config.Messages;
import com.ucucraft.tickets.manager.TicketManager;
import com.ucucraft.tickets.model.AuthorType;
import com.ucucraft.tickets.model.Ticket;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.ServicePriority;

/**
 * A battle between two countries as a ticket: the attackers' leader arranges it, both leaders own
 * the ticket and talk there with staff, and everything Countries reports about the battle is
 * written on it. Countries holds the rules; this only passes on what was asked and answers.
 */
public final class BattleTickets implements BattleDesk, Listener, LeaderCheck {

    private static final String LAND = "homeland|outpost\\d*";
    private static final long JOIN_DELAY_TICKS = 60L;

    private final TicketsPlugin plugin;
    private final CountriesAPI countries;
    private final BattleService battles;

    private BattleTickets(TicketsPlugin plugin, CountriesAPI countries, BattleService battles) {
        this.plugin = plugin;
        this.countries = countries;
        this.battles = battles;
    }

    /** Null when Countries is missing or older than battles. */
    public static BattleTickets connect(TicketsPlugin plugin) {
        CountriesAPI api = Bukkit.getServicesManager().load(CountriesAPI.class);
        BattleService battles = api == null ? null : api.battles();
        if (battles == null) {
            return null;
        }
        BattleTickets desk = new BattleTickets(plugin, api, battles);
        Bukkit.getPluginManager().registerEvents(desk, plugin);
        Bukkit.getServicesManager().register(LeaderCheck.class, desk, plugin, ServicePriority.Normal);
        desk.closeForgotten();
        return desk;
    }

    private Messages messages() {
        return plugin.messages();
    }

    private TicketManager tickets() {
        return plugin.ticketManager();
    }

    // ---- commands ----

    @Override
    public void command(CommandSender sender, String[] args) {
        if (!battles.enabled()) {
            sender.sendMessage(messages().get("battle-off"));
            return;
        }
        String[] words = Arrays.copyOfRange(args, 1, args.length);
        boolean staff = sender.hasPermission(plugin.pluginConfig().permAdmin());
        if (isChange(words)) {
            boolean counter = words[0].equalsIgnoreCase("counter");
            if (!counter && !staff) {
                sender.sendMessage(messages().get("no-permission"));
            } else if (counter && !(sender instanceof Player)) {
                sender.sendMessage(messages().get("player-only"));
            } else {
                Result done = change(words, counter ? List.of(((Player) sender).getUniqueId()) : null);
                // Countries has told both countries already; staff may be in neither.
                if (!done.ok() || !counter) {
                    sender.sendMessage(messages().prefixed(done.text()));
                }
            }
        } else if (sender instanceof Player player) {
            arrange(player, words);
        } else {
            sender.sendMessage(messages().get("usage-battle-staff"));
        }
    }

    /** "counter 5 28.12 20:00", "move 5 …" or "cancel 5", and not a country of that name. */
    private static boolean isChange(String[] words) {
        return words.length > 1 && List.of("counter", "move", "cancel").contains(words[0].toLowerCase(Locale.ROOT))
                && number(words[1]) != null;
    }

    private record Result(boolean ok, Component text) {
    }

    private Result refused(Component text) {
        return new Result(false, text);
    }

    /** {@code who}: the accounts of the leader who answers, null for staff. */
    private Result change(String[] words, List<UUID> who) {
        String action = words[0].toLowerCase(Locale.ROOT);
        Ticket ticket = tickets().get(number(words[1]));
        if (ticket == null || ticket.getBattle() == null) {
            return refused(messages().line("battle-not-a-battle", "id", words[1].replace("#", "")));
        }
        int battle = ticket.getBattle();
        if (action.equals("cancel")) {
            return result(battles.cancel(battle));
        }
        Long at = words.length == 4 ? BattleTimes.parse(words[2], words[3], System.currentTimeMillis(), battles.zone()) : null;
        if (at == null) {
            return refused(messages().line("battle-bad-time"));
        }
        if (who == null) {
            return result(battles.move(battle, at));
        }
        BattleService.Leaders leaders = battles.leaders(battle);
        UUID leader = leaders != null && who.contains(leaders.defender()) ? leaders.defender() : null;
        return result(battles.counter(battle, leader, at));
    }

    private Result result(BattleService.Answer answer) {
        return new Result(answer.ok(), answer.text());
    }

    /** {@code <country> <dd.mm> <hh:mm> [homeland|outpost1]}; the country's name may have spaces. */
    private void arrange(Player player, String[] words) {
        int end = words.length;
        String land = "homeland";
        if (end > 0 && words[end - 1].toLowerCase(Locale.ROOT).matches(LAND)) {
            land = words[--end].toLowerCase(Locale.ROOT);
            land = land.equals("outpost") ? "outpost1" : land;
        }
        if (end < 3) {
            player.sendMessage(messages().get("usage-battle"));
            return;
        }
        Long at = BattleTimes.parse(words[end - 2], words[end - 1], System.currentTimeMillis(), battles.zone());
        if (at == null) {
            player.sendMessage(messages().get("battle-bad-time"));
            return;
        }
        String name = String.join(" ", Arrays.copyOf(words, end - 2)).replaceAll("^\"|\"$", "").strip();
        Optional<CountryView> target = countries.getCountry(name);
        if (target.isEmpty()) {
            player.sendMessage(messages().get("battle-no-country", "country", name));
            return;
        }
        Component missing = leads(player) ? missing(player) : null;
        if (missing != null) {
            player.sendMessage(missing);
            return;
        }
        BattleService.Answer made = battles.arrange(player.getUniqueId(), target.get().id(), at, land);
        if (!made.ok()) {
            player.sendMessage(messages().prefixed(made.text()));
            return;
        }
        open(player, target.get(), made);
    }

    private void open(Player attacker, CountryView target, BattleService.Answer made) {
        String until = when(battles.counterUntil(made.battle()));
        String message = plain(made.text()) + "\n" + messages().raw("battle-ticket-rule", "until", until);
        Ticket ticket = tickets().createBattle(attacker.getUniqueId().toString(), attacker.getName(), target.leader().toString(),
                message, made.battle());
        String id = String.valueOf(ticket.getId());
        attacker.sendMessage(messages().get("battle-ticket-opened", "id", id, "country", target.name())
                .clickEvent(ClickEvent.runCommand("/ticket view " + id)));
        Player defender = Bukkit.getPlayer(target.leader());
        if (defender != null) {
            defender.sendMessage(counterLine(ticket, until));
        }
    }

    private Component counterLine(Ticket ticket, String until) {
        String id = String.valueOf(ticket.getId());
        return messages().get("battle-ticket-answer", "id", id, "until", until)
                .clickEvent(ClickEvent.suggestCommand("/ticket battle counter " + id + " "));
    }

    private String when(long millis) {
        return DateTimeFormatter.ofPattern("dd.MM HH:mm").format(Instant.ofEpochMilli(millis).atZone(battles.zone()));
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (!battles.enabled() || args.length < 2) {
            return List.of();
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        boolean staff = sender.hasPermission(plugin.pluginConfig().permAdmin());
        boolean change = List.of("counter", "move", "cancel").contains(args[1].toLowerCase(Locale.ROOT));
        if (args.length == 2) {
            out.add("counter");
            if (staff) {
                out.addAll(List.of("move", "cancel"));
            }
        } else if (change && args.length == 3) {
            String me = sender instanceof Player p ? p.getUniqueId().toString() : null;
            tickets().getOpen().stream().filter(t -> t.getBattle() != null && (staff || t.involves(me)))
                    .forEach(t -> out.add(String.valueOf(t.getId())));
        }
        if (!change && sender instanceof Player player) {
            out.addAll(nextWords(player, args));
        }
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(typed));
        return out;
    }

    /** The next word of an enemy's name, or, after the date and time, what to fight over. */
    private List<String> nextWords(Player player, String[] args) {
        CountryView own = countries.getCountryOf(player.getUniqueId()).orElse(null);
        List<String> out = new ArrayList<>();
        if (own == null) {
            return out;
        }
        int typed = args.length - 2;
        for (UUID id : own.wars()) {
            CountryView enemy = countries.getCountry(id).orElse(null);
            if (enemy == null) {
                continue;
            }
            String[] name = enemy.name().split(" ");
            boolean same = true;
            for (int i = 0; i < Math.min(typed, name.length); i++) {
                same &= name[i].equalsIgnoreCase(args[1 + i]);
            }
            if (same && typed < name.length) {
                out.add(name[typed]);
            } else if (same && typed == name.length + 2) {
                out.addAll(battles.lands(enemy.id()));
            }
        }
        return out;
    }

    // ---- Telegram ----

    @Override
    public void telegram(String[] args, List<UUID> accounts, Consumer<String> answer) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            boolean staff = accounts == null;
            if (!battles.enabled()) {
                answer.accept(plain(messages().line("battle-off")));
            } else if (!isChange(args) || args[0].equalsIgnoreCase("counter") == staff) {
                answer.accept(messages().raw(staff ? "tg-battle-usage-staff" : "tg-battle-usage"));
            } else {
                Result done = change(args, accounts);
                // The ticket's own message tells everyone; staff chats only get it with new-comment on.
                if (!done.ok() || staff && !plugin.pluginConfig().telegramNotifyComment()) {
                    answer.accept(plain(done.text()));
                }
            }
        });
    }

    // ---- what happens to battles ----

    @EventHandler
    public void onBattle(BattleEvent event) {
        Ticket ticket = tickets().byBattle(event.battle());
        if (ticket == null) {
            return; // Arranged this moment, or by staff without a ticket.
        }
        addLeaders(ticket);
        write(ticket, plain(event.text()));
        if (event.last()) {
            tickets().closeTicket(ticket.getId(), null);
        }
    }

    private void write(Ticket ticket, String text) {
        tickets().addComment(ticket.getId(), messages().raw("battle-ticket-author"), AuthorType.SYSTEM, text);
    }

    /** A country may have a new leader since the ticket was opened. */
    private void addLeaders(Ticket ticket) {
        BattleService.Leaders leaders = battles.leaders(ticket.getBattle());
        if (leaders != null) {
            tickets().addMember(ticket.getId(), leaders.attacker().toString());
            tickets().addMember(ticket.getId(), leaders.defender().toString());
        }
    }

    /** Battles that ended while the server or Countries was off leave their tickets open. */
    private void closeForgotten() {
        for (Ticket ticket : tickets().getOpen()) {
            if (ticket.getBattle() != null && !battles.open(ticket.getBattle())) {
                write(ticket, messages().raw("battle-ticket-forgotten"));
                tickets().closeTicket(ticket.getId(), null);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // After Countries' own reminder of the battle.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && battles.enabled()) {
                remind(player);
            }
        }, JOIN_DELAY_TICKS);
    }

    private void remind(Player player) {
        UUID me = player.getUniqueId();
        for (Ticket ticket : tickets().getOpen()) {
            BattleService.Leaders leaders = ticket.getBattle() == null ? null : battles.leaders(ticket.getBattle());
            if (leaders == null || !me.equals(leaders.attacker()) && !me.equals(leaders.defender())) {
                continue;
            }
            addLeaders(ticket);
            long until = me.equals(leaders.defender()) ? battles.counterUntil(ticket.getBattle()) : 0;
            String id = String.valueOf(ticket.getId());
            player.sendMessage(until > 0 ? counterLine(ticket, when(until))
                    : messages().get("battle-ticket-join", "id", id).clickEvent(ClickEvent.runCommand("/ticket view " + id)));
            Component missing = missing(player);
            if (missing != null) {
                player.sendMessage(messages().get("battle-ticket-unreachable"));
                player.sendMessage(missing);
            }
        }
    }

    // ---- who can be reached ----

    private boolean leads(Player player) {
        return countries.getCountryOf(player.getUniqueId()).map(c -> player.getUniqueId().equals(c.leader())).orElse(false);
    }

    /**
     * A leader who starts wars and battles must be reachable: Telegram linked through Auth, and the
     * tickets bot started, because a bot can't write first. Without a working bot or Auth nobody
     * could do that, so it isn't asked.
     */
    @Override
    public Component missing(Player leader) {
        String bot = plugin.telegramBotName();
        if (!plugin.pluginConfig().battleRequireTelegram() || bot == null || !plugin.identity().available()) {
            return null;
        }
        Long telegram = plugin.identity().telegramOf(leader.getUniqueId());
        if (telegram == null) {
            return messages().get("battle-verify-link");
        }
        return tickets().knowsTelegram(telegram) ? null : messages().get("battle-verify-start", "bot", bot)
                .clickEvent(ClickEvent.openUrl("https://t.me/" + bot + "?start=battle"));
    }

    private static Integer number(String s) {
        try {
            return Integer.parseInt(s.replace("#", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }
}

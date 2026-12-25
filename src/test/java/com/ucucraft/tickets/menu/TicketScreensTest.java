package com.ucucraft.tickets.menu;

import static org.junit.jupiter.api.Assertions.*;

import com.ucucraft.ui.core.DrawOp;
import com.ucucraft.ui.core.FontMetrics;
import com.ucucraft.ui.core.Node;
import com.ucucraft.ui.core.Patch;
import com.ucucraft.ui.lint.VisualLint;
import com.ucucraft.ui.preview.Rasterizer;
import com.ucucraft.ui.session.Host;
import com.ucucraft.ui.session.Interrupt;
import com.ucucraft.ui.session.UiConfig;
import com.ucucraft.ui.session.UiSession;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Draws the ticket desk and a ticket page from the shipped language files, clicks through them and checks nothing overflows. */
class TicketScreensTest {
    private static final UiConfig CONFIG = UiConfig.defaults();

    @Test
    void playerWritesRepliesChatsAndCloses() throws IOException {
        for (String locale : List.of("en", "uk")) {
            var model = new FakeModel(locale, false);
            var host = new TestHost();
            var ui = open(model, host);
            preview(ui, locale + "-desk-empty");

            host.answer = "The door at 120 64 -30 won't open after the update, and the chest behind it is stuck.";
            click(ui, "kind-bug");
            assertEquals(1, model.tickets.size());
            assertEquals(2, ui.depth(), "the new ticket's page opens");
            preview(ui, locale + "-ticket-new");

            model.staffReply(1, "Maya", "Thanks, looking at it now. Which chest exactly?");
            host.answer = "The double chest on the left, it has my tools in it.";
            click(ui, "reply");
            assertEquals(2, model.tickets.get(0).lines.size());
            model.staffReply(1, "Maya", "Fixed it, the door was missing its hinge block. Try again?");
            model.staffReply(1, "Oleh (Telegram)", "Closing this in an hour if all is fine.");
            settle(ui);
            preview(ui, locale + "-ticket-conversation");
            assertTrue(shows(ui, "Closing this in an hour"), "the newest reply is in view");

            click(ui, "close");
            assertTrue(ui.hasModal());
            preview(ui, locale + "-ticket-close");

            ui.back();
            settle(ui);
            ui.back();
            settle(ui);
            for (int i = 0; i < 9; i++) {
                model.create(i % 2 == 0 ? "country" : "other", "Ticket number " + (i + 2) + " about something that needs a longer line of text");
            }
            settle(ui);
            preview(ui, locale + "-desk-full");

            click(ui, "ticket-5");
            click(ui, "chat");
            assertEquals(List.of(5), model.chats);
        }
    }

    @Test
    void staffSeeEveryOpenTicketAndTakeOne() throws IOException {
        for (String locale : List.of("en", "uk")) {
            var model = new FakeModel(locale, true);
            model.create("report", "Someone griefed my farm near spawn last night, coordinates 300 70 -120");
            model.create("appeal", "I was banned for x-ray but it was a texture pack");
            model.tickets.forEach(t -> t.owner = "Steve_the_builder");
            var ui = open(model, new TestHost());
            preview(ui, locale + "-staff-open");
            click(ui, "ticket-2");
            preview(ui, locale + "-staff-ticket");
            click(ui, "take");
            assertEquals("Admin", model.tickets.get(1).assignee);
            settle(ui);
            preview(ui, locale + "-staff-taken");
        }
    }

    private static void click(UiSession ui, String id) {
        var hit = ui.frame().hitById(id);
        assertNotNull(hit, id);
        ui.pointer(hit.bounds().cx(), hit.bounds().cy());
        settle(ui);
        ui.click(Node.Click.PRIMARY);
        settle(ui);
    }

    private static UiSession open(FakeModel model, TestHost host) {
        var ui = new UiSession(CONFIG, host, UiSession.Texts.english());
        assertTrue(ui.open(new TicketsScreen(model)));
        ui.anchored();
        settle(ui);
        return ui;
    }

    private static boolean shows(UiSession ui, String label) {
        return ui.frame().ops().stream().anyMatch(op -> op instanceof DrawOp.TextOp line
                && FontMetrics.plain(line.text()).contains(label));
    }

    private static void settle(UiSession ui) {
        for (int i = 0; i <= CONFIG.clickCooldown(); i++) ui.tick();
        ui.render();
    }

    private static void preview(UiSession ui, String name) throws IOException {
        Path dir = Files.createDirectories(Path.of(System.getProperty("ui.previewDir", "build/ui-previews")));
        ImageIO.write(Rasterizer.panel(ui.frame(), 3, Rasterizer.Mode.TEXT, false), "png", dir.resolve(name + ".png").toFile());
        var errors = VisualLint.errors(VisualLint.check(ui.frame(), VisualLint.Rules.defaults(CONFIG.entityBudget())));
        assertTrue(errors.isEmpty(), name + ": " + errors);
    }

    /** Tickets in memory, text from the shipped language files. */
    private static final class FakeModel implements TicketsModel {
        static final class T {
            int id;
            String kind;
            String owner = "n1n1n1";
            String text;
            String assignee;
            boolean open = true;
            final List<Line> lines = new ArrayList<>();
        }

        final YamlConfiguration lang;
        final boolean admin;
        final List<T> tickets = new ArrayList<>();
        final List<Integer> chats = new ArrayList<>();

        FakeModel(String locale, boolean admin) {
            this.lang = YamlConfiguration.loadConfiguration(new File("src/main/resources/lang/" + locale + ".yml"));
            this.admin = admin;
        }

        void staffReply(int id, String who, String text) {
            tickets.get(id - 1).lines.add(new Line(who, true, "25.12 21:4" + tickets.get(id - 1).lines.size(), text));
        }

        @Override public String text(String key, Map<String, String> placeholders) {
            String value = lang.getString(key);
            assertNotNull(value, key);
            for (var e : placeholders.entrySet()) value = value.replace("<" + e.getKey() + ">", e.getValue());
            return value.replaceAll("<[^>]+>", "");
        }

        @Override public boolean admin() { return admin; }
        @Override public int maxLength() { return 2000; }

        @Override public List<Kind> kinds() {
            return List.of("bug", "country", "rules", "report", "appeal", "other").stream()
                    .map(id -> new Kind(id, text("type-" + id), text("type-" + id + "-hint"))).toList();
        }

        private Row row(T t) {
            return new Row(t.id, text("type-" + t.kind), t.open, t.owner, t.text, t.lines.size());
        }

        @Override public List<Row> mine() {
            return tickets.reversed().stream().filter(t -> t.owner.equals("n1n1n1")).map(this::row).toList();
        }

        @Override public List<Row> open() {
            return admin ? tickets.reversed().stream().filter(t -> t.open).map(this::row).toList() : List.of();
        }

        @Override public Detail detail(int id) {
            if (id < 1 || id > tickets.size()) return null;
            T t = tickets.get(id - 1);
            return new Detail(t.id, text("type-" + t.kind), t.open, t.owner, t.assignee, "25.12.2026 21:30", t.text, 0,
                    List.copyOf(t.lines), t.open, !t.open && admin, admin && t.open && !"Admin".equals(t.assignee), false);
        }

        @Override public Created create(String kind, String text) {
            T t = new T();
            t.id = tickets.size() + 1;
            t.kind = kind;
            t.text = text;
            tickets.add(t);
            return new Created(t.id, null);
        }

        @Override public String reply(int id, String text) {
            tickets.get(id - 1).lines.add(new Line(admin ? "Admin" : "n1n1n1", admin, "25.12 21:50", text));
            return null;
        }

        @Override public String close(int id) { tickets.get(id - 1).open = false; return null; }
        @Override public String reopen(int id) { tickets.get(id - 1).open = true; return null; }
        @Override public String take(int id) { tickets.get(id - 1).assignee = "Admin"; return null; }
        @Override public String chat(int id) { chats.add(id); return null; }
    }

    private static final class TestHost implements Host {
        private int live;
        String answer;
        public boolean lock() { return true; }
        public void unlock() {}
        public void apply(Patch patch) { live += patch.added().size() - patch.removed().size(); }
        public void clear() { live = 0; }
        public int live() { return live; }
        public void remask() {}
        public void prompt(Prompt prompt, Consumer<String> submit, Runnable cancel) {
            assertNotNull(answer, "unexpected prompt");
            assertTrue(prompt.maxLength() >= answer.length());
            String value = answer;
            answer = null;
            submit.accept(value);
        }
        public void sound(String name) {}
        public void closed(Interrupt reason) { assertEquals(0, live); }
    }
}

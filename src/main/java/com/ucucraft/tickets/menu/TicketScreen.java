package com.ucucraft.tickets.menu;

import com.ucucraft.ui.core.Box;
import com.ucucraft.ui.core.Label;
import com.ucucraft.ui.core.Node;
import com.ucucraft.ui.core.Paragraph;
import com.ucucraft.ui.session.Kit;
import com.ucucraft.ui.session.Screen;
import com.ucucraft.ui.session.UiSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;

import static net.kyori.adventure.text.Component.text;

/**
 * One ticket: who opened it and what they wrote, the conversation (newest at the bottom, and it
 * follows new messages while scrolled to the end), and Reply, Chat, Take, Close or Reopen. It
 * redraws every second, so replies from Telegram or other players show up while it is open.
 */
public final class TicketScreen extends Screen {

    static final int LINES = 4;
    static final float LINE_H = 24;
    static final float SMALL = TicketsScreen.SMALL;

    private final TicketsModel model;
    private final int id;
    private final Kit.Scroll scroll = new Kit.Scroll();
    /** Scrolled to the newest message, so new ones scroll into view. */
    private boolean follow = true;

    public TicketScreen(TicketsModel model, int id) {
        this.model = model;
        this.id = id;
    }

    @Override
    public Component title() {
        return text(model.text("menu.ticket-title", Map.of("id", String.valueOf(id))));
    }

    @Override
    public int refreshTicks() {
        return 20;
    }

    @Override
    public Node<?> render(UiSession ui, float width, float height) {
        Kit kit = ui.kit();
        TicketsModel.Detail d = model.detail(id);
        if (d == null) {
            return Box.column(kit.muted(text(model.text("menu.gone")))).center().id("gone");
        }
        return Box.column(header(kit, d), message(kit, d, width), conversation(kit, d), actions(ui, kit, d))
                .gap(4).id("ticket");
    }

    private Box header(Kit kit, TicketsModel.Detail d) {
        String assignee = d.assignee() == null ? model.text("menu.unassigned")
                : model.text("menu.assignee", Map.of("name", d.assignee()));
        return Box.row(kit.chip(text(model.text(d.open() ? "menu.status-open" : "menu.status-closed")),
                                kit.c(d.open() ? "success" : "text-dim")).id("status"),
                        kit.chip(text(d.type()), kit.c("info")).id("type"),
                        Label.of(text(model.text("menu.by", Map.of("owner", d.owner(), "date", d.created()))))
                                .color(kit.c("text-muted")).scale(SMALL).id("by"),
                        Box.row().grow(1),
                        kit.dim(text(assignee)).scale(SMALL).id("assignee"))
                .gap(4).height(12).cross(Box.Align.CENTER).id("head");
    }

    private Box message(Kit kit, TicketsModel.Detail d, float width) {
        String body = d.photos() > 0
                ? d.message() + "  " + model.text("menu.photos", Map.of("count", String.valueOf(d.photos())))
                : d.message();
        return kit.sunken().add(Paragraph.of(body).color(kit.c("text")).maxLines(2).preferredWidth(width - 8).id("message"))
                .tooltip(text(d.message())).id("message-box");
    }

    private Box conversation(Kit kit, TicketsModel.Detail d) {
        List<TicketsModel.Line> lines = d.lines();
        Box column = Box.column().gap(2).grow(1).id("lines");
        if (lines.isEmpty()) {
            column.add(Box.column(kit.dim(text(model.text("menu.no-replies")))).center().grow(1).id("no-replies"));
            return column;
        }
        int end = Math.max(0, lines.size() - LINES);
        if (follow) {
            scroll.by(end, lines.size(), LINES);
        }
        int first = scroll.clampTo(lines.size(), LINES);
        List<Node<?>> shown = new ArrayList<>();
        for (int i = first; i < Math.min(lines.size(), first + LINES); i++) {
            TicketsModel.Line line = lines.get(i);
            shown.add(Box.column(
                            Box.row(Label.of(text(line.author())).color(kit.c(line.staff() ? "title" : "text")).scale(SMALL)
                                            .id("author"),
                                    line.staff() ? kit.chip(text(model.text("menu.staff")), kit.c("title")).id("staff")
                                            : Box.row().width(0),
                                    kit.dim(text(line.when())).scale(SMALL).id("when")).gap(4).cross(Box.Align.CENTER),
                            Paragraph.of(line.text()).color(kit.c("text-muted")).scale(SMALL).maxLines(1).id("text"))
                    .id("line-" + i).height(LINE_H).padding(1, 4).gap(1).background(kit.c("surface"))
                    .tooltip(text(line.text())));
        }
        column.add(shown);
        return Box.row(column, kit.scrollbar(first, LINES, lines.size()).id("bar")).gap(3).grow(1)
                .onScroll(delta -> {
                    scroll.by(delta, lines.size(), LINES);
                    follow = scroll.offset() >= Math.max(0, lines.size() - LINES);
                });
    }

    private Box actions(UiSession ui, Kit kit, TicketsModel.Detail d) {
        Box row = Box.row().gap(4).height(Kit.BUTTON_HEIGHT).id("actions");
        row.add(kit.primary("reply", text(model.text("menu.reply")), text(model.text("menu.reply-tip")),
                () -> ui.prompt(text(model.text("menu.reply-title", Map.of("id", String.valueOf(id)))),
                        text(model.text("menu.reply-label")), "", model.maxLength(), value -> {
                            if (value == null || value.isBlank()) {
                                return;
                            }
                            String refusal = model.reply(id, value.strip());
                            follow = true;
                            ui.toast(text(model.text(refusal != null ? refusal : "menu.replied",
                                    Map.of("id", String.valueOf(id), "max", String.valueOf(model.maxLength())))));
                        })).grow(1));
        row.add(kit.button("chat", text(model.text(d.inChat() ? "menu.chat-on" : "menu.chat")),
                text(model.text("menu.chat-tip")), d.open() ? () -> {
                    String refusal = model.chat(id);
                    if (refusal != null) {
                        ui.toast(text(model.text(refusal, Map.of("id", String.valueOf(id)))));
                    } else {
                        ui.close();
                    }
                } : null).grow(1));
        if (d.canTake()) {
            row.add(kit.button("take", text(model.text("menu.take")), text(model.text("menu.take-tip")),
                    () -> result(ui, model.take(id), "menu.taken")).grow(1));
        }
        if (d.canClose()) {
            row.add(kit.danger("close", text(model.text("menu.close")), null,
                    () -> ui.confirm(text(model.text("menu.close-title", Map.of("id", String.valueOf(id)))),
                            text(model.text("menu.close-ask")), text(model.text("menu.close")), true,
                            () -> result(ui, model.close(id), "menu.closed"))).grow(1));
        } else if (d.canReopen()) {
            row.add(kit.button("reopen", text(model.text("menu.reopen")), null,
                    () -> result(ui, model.reopen(id), "menu.reopened")).grow(1));
        }
        return row;
    }

    private void result(UiSession ui, String refusal, String done) {
        ui.toast(text(model.text(refusal != null ? refusal : done, Map.of("id", String.valueOf(id)))));
    }
}

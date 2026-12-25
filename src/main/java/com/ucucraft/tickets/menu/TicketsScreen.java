package com.ucucraft.tickets.menu;

import com.ucucraft.ui.core.Box;
import com.ucucraft.ui.core.Icon;
import com.ucucraft.ui.core.IconRef;
import com.ucucraft.ui.core.Label;
import com.ucucraft.ui.core.Node;
import com.ucucraft.ui.core.Paragraph;
import com.ucucraft.ui.session.Kit;
import com.ucucraft.ui.session.Screen;
import com.ucucraft.ui.session.UiSession;

import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;

import static net.kyori.adventure.text.Component.text;

/**
 * The ticket desk: open a new ticket by kind on the left, your tickets (and, for staff, every
 * open one) on the right. A row opens the ticket's page.
 */
public final class TicketsScreen extends Screen {

    static final int ROWS = 7;
    static final float ROW_H = 20;
    static final float SIDE_W = 140;
    static final float SMALL = 0.8f;

    private final TicketsModel model;
    private final Kit.Scroll scroll = new Kit.Scroll();
    /** Staff only: the list shows every open ticket instead of their own. */
    private boolean openTab;

    public TicketsScreen(TicketsModel model) {
        this.model = model;
        this.openTab = model.admin() && !model.open().isEmpty();
    }

    @Override
    public Component title() {
        return text(model.text("menu.title"));
    }

    @Override
    public Node<?> render(UiSession ui, float width, float height) {
        Kit kit = ui.kit();
        return Box.row(side(ui, kit), list(ui, kit, width - SIDE_W - 6)).gap(6).id("desk");
    }

    @Override
    public Component hints() {
        return text(model.text("menu.hints"));
    }

    private Box side(UiSession ui, Kit kit) {
        Box side = Box.column(kit.heading(text(model.text("menu.new"))).id("new-head")).gap(3).width(SIDE_W).id("kinds");
        for (TicketsModel.Kind kind : model.kinds()) {
            side.add(kit.button("kind-" + kind.id(), text(kind.name()), text(kind.hint()), () -> write(ui, kind)));
        }
        side.add(Paragraph.of(model.text("menu.new-tip")).color(kit.c("text-dim")).scale(SMALL).maxLines(4)
                .preferredWidth(SIDE_W).id("new-tip"));
        return side;
    }

    private void write(UiSession ui, TicketsModel.Kind kind) {
        ui.prompt(text(model.text("menu.new-title", Map.of("type", kind.name()))), text(kind.hint()), "",
                model.maxLength(), value -> {
                    if (value == null || value.isBlank()) {
                        return;
                    }
                    TicketsModel.Created made = model.create(kind.id(), value.strip());
                    if (made.refusal() != null) {
                        ui.toast(text(model.text(made.refusal(), Map.of("max", String.valueOf(model.maxLength())))));
                        return;
                    }
                    openTab = false;
                    ui.toast(text(model.text("menu.created", Map.of("id", String.valueOf(made.id())))));
                    ui.push(new TicketScreen(model, made.id()));
                });
    }

    private Box list(UiSession ui, Kit kit, float width) {
        List<TicketsModel.Row> rows = openTab ? model.open() : model.mine();
        Box head = Box.row().gap(4).height(Kit.BUTTON_HEIGHT).cross(Box.Align.CENTER).id("tabs");
        if (model.admin()) {
            int mine = model.mine().size();
            int open = model.open().size();
            head.add(tab(kit, "tab-mine", model.text("menu.tab-mine", Map.of("count", String.valueOf(mine))), !openTab,
                    () -> { openTab = false; scroll.clampTo(0, ROWS); }),
                    tab(kit, "tab-open", model.text("menu.tab-open", Map.of("count", String.valueOf(open))), openTab,
                            () -> { openTab = true; scroll.clampTo(0, ROWS); }));
        } else {
            head.add(kit.heading(text(model.text("menu.mine"))).id("mine-head"));
        }
        Box column = Box.column(head).gap(4).grow(1).width(width).id("list-side");
        if (rows.isEmpty()) {
            column.add(Box.column(kit.muted(text(model.text(openTab ? "menu.none-open" : "menu.none-mine"))))
                    .center().grow(1).id("empty"));
            return column;
        }
        int first = scroll.clampTo(rows.size(), ROWS);
        Box list = Box.column().gap(2).grow(1).id("rows");
        for (int i = first; i < Math.min(rows.size(), first + ROWS); i++) {
            list.add(row(ui, kit, rows.get(i)));
        }
        column.add(Box.row(list, kit.scrollbar(first, ROWS, rows.size()).id("bar")).gap(3).grow(1)
                .onScroll(d -> scroll.by(d, rows.size(), ROWS)));
        return column;
    }

    private Box tab(Kit kit, String id, String label, boolean on, Runnable action) {
        Box tab = on ? kit.primary(id, text(label), null, action) : kit.button(id, text(label), action);
        return tab.grow(1);
    }

    private Box row(UiSession ui, Kit kit, TicketsModel.Row row) {
        String who = openTab ? row.owner() + " · " : "";
        String replies = model.text("menu.replies", Map.of("count", String.valueOf(row.comments())));
        Box info = Box.column(
                        Box.row(Label.of(text("#" + row.id())).color(kit.c("title")).shrink(false).id("id"),
                                kit.dim(text(who + row.type() + " · " + replies)).scale(SMALL).shrink(true).id("type"))
                                .gap(4).cross(Box.Align.CENTER),
                        Paragraph.of(row.preview()).color(kit.c("text")).scale(SMALL).maxLines(1).id("preview"))
                .gap(1).grow(1).shrink(true);
        return Box.row(Icon.of(IconRef.of(row.open() ? "minecraft:writable_book" : "minecraft:book"), 12), info,
                        kit.chip(text(model.text(row.open() ? "menu.status-open" : "menu.status-closed")),
                                kit.c(row.open() ? "success" : "text-dim")).id("status"))
                .id("ticket-" + row.id()).height(ROW_H).padding(0, 4).gap(5).cross(Box.Align.CENTER)
                .background(kit.c("surface")).hover(kit.c("surface-hover")).hoverAccent(kit.c("accent"))
                .tooltip(text(model.text("menu.row-tip")))
                .onClick(() -> ui.push(new TicketScreen(model, row.id())));
    }
}

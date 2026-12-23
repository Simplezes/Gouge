package net.gouge;

import net.gouge.config.ConfigData;
import net.gouge.config.ConfigData.PickaxeStats;
import net.gouge.config.GougeConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class PickaxesScreen extends EditorScreen {

    private interface Painter {
        void paint(GuiGraphics g, Flat b);
    }

    private static final class Flat extends AbstractButton {
        private final Supplier<Component> label;
        private final Runnable press;
        private final Painter painter;

        Flat(int x, int y, int w, int h, Supplier<Component> label, Runnable press, Painter painter) {
            super(x, y, w, h, label.get());
            this.label = label;
            this.press = press;
            this.painter = painter;
        }

        @Override
        public Component getMessage() {
            return label == null ? super.getMessage() : label.get();
        }

        @Override
        public void onPress(InputWithModifiers input) {
            press.run();
        }

        @Override
        protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
            painter.paint(g, this);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private record Move(String label, String hint, Function<PickaxeStats, Boolean> get, Consumer<PickaxeStats> flip) {
    }

    private static final List<Move> MOVES = List.of(
            new Move("Climb", "Hold jump to go up", s -> s.can_climb, s -> s.can_climb = !s.can_climb),
            new Move("Shimmy", "Move sideways along the wall", s -> s.can_shimmy, s -> s.can_shimmy = !s.can_shimmy),
            new Move("Launch", "Boost over a soft cap at the top of a climb", s -> s.can_launch, s -> s.can_launch = !s.can_launch),
            new Move("Wall jump", "Double-tap crouch to kick off", s -> s.can_wall_jump, s -> s.can_wall_jump = !s.can_wall_jump));
    private static final String FALLBACK = "fallback";
    private static final int HEAD_H = 30;
    private static final int FOOT_H = 32;
    private static final int GRAY = 0xFFA9A9B4;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF9A8F;
    private static final int SELECTED = 0xFF2A2A33;
    private static final int HOVER = 0xFFB4B4BE;
    private static final int OFF = 0xFF45454D;
    private static final int GREEN = 0xFF3D7A35;

    private final Screen parent;
    private final ConfigData config;
    private final Map<String, PickaxeStats> entries = new LinkedHashMap<>();
    private final List<String> blocked;
    private boolean blacklist;
    private boolean detail;
    private String selected;
    private String draft = "";
    private int scroll;
    private boolean syncing;
    private EditBox input;
    private EditBox hangBox;
    private EditBox wearBox;
    private Button remove;

    public PickaxesScreen(Screen parent, ConfigData config) {
        super(Component.literal("Pickaxes"), false);
        this.parent = parent;
        this.config = config;
        this.blocked = new ArrayList<>(config.pickaxe_blacklist);
        config.pickaxes.forEach((id, stats) -> {
            if (!id.equals(FALLBACK)) {
                entries.put(id, copy(stats));
            }
        });
        entries.put(FALLBACK, copy(config.pickaxes.getOrDefault(FALLBACK, new PickaxeStats(3.0, 2))));
        selected = entries.keySet().iterator().next();
    }

    private static PickaxeStats copy(PickaxeStats from) {
        PickaxeStats to = new PickaxeStats(from.hang_time, from.damage_rate);
        to.can_grip = from.can_grip;
        to.can_climb = from.can_climb;
        to.can_shimmy = from.can_shimmy;
        to.can_launch = from.can_launch;
        to.can_wall_jump = from.can_wall_jump;
        return to;
    }

    private PickaxeStats stats() {
        return entries.get(selected);
    }

    private int panelW() {
        return Math.min(width - 8, 560) / 2 * 2;
    }

    private int panelH() {
        return Math.min(height - 12, 316);
    }

    private int panelX() {
        return (width - panelW()) / 2;
    }

    private int panelY() {
        return (height - panelH()) / 2;
    }

    private int bodyY() {
        return panelY() + HEAD_H;
    }

    private int bodyH() {
        return panelH() - HEAD_H - FOOT_H;
    }

    private boolean split() {
        return panelW() >= 400;
    }

    private boolean detailOnly() {
        return !split() && !blacklist && detail;
    }

    private int listW() {
        return split() ? Math.min(190, panelW() * 18 / 100 * 2) : panelW();
    }

    private int detailX() {
        return split() ? panelX() + listW() + 10 : panelX() + 10;
    }

    private int detailW() {
        return panelX() + panelW() - 10 - detailX();
    }

    private boolean roomy() {
        return bodyH() >= 250 && detailW() >= 300;
    }

    private int columns() {
        return blacklist && split() ? 2 : 1;
    }

    private int rowH() {
        return blacklist ? 30 : bodyH() >= 220 ? 28 : 22;
    }

    private int rowsY() {
        return bodyY() + (blacklist ? 46 : 34);
    }

    private int visibleRows() {
        return Math.max(1, (bodyY() + bodyH() - 4 - rowsY()) / (rowH() + 2));
    }

    private int totalRows() {
        int n = blacklist ? blocked.size() : entries.size();
        return (n + columns() - 1) / columns();
    }

    private int maxScroll() {
        return Math.max(0, totalRows() - visibleRows());
    }

    private int areaW() {
        return blacklist ? panelW() : listW();
    }

    private int rowW() {
        int w = areaW() - 16 - (maxScroll() > 0 ? 8 : 0);
        return (w - (columns() - 1) * 4) / columns();
    }

    private static String fmt(double v) {
        return new java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private String fit(String text, int room) {
        return font.width(text) <= room ? text : font.plainSubstrByWidth(text, Math.max(0, room - font.width("..."))) + "...";
    }

    private void button(int x, int y, int w, String text, Runnable press) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> press.run()).bounds(x, y, w, 20).build());
    }

    private void flat(int x, int y, int w, int h, Supplier<Component> label, String tip, Runnable press, Painter painter) {
        Flat b = new Flat(x, y, w, h, label, press, painter);
        if (tip != null) {
            b.setTooltip(Tooltip.create(Component.literal(tip)));
        }
        addRenderableWidget(b);
    }

    @Override
    protected void init() {
        input = null;
        hangBox = null;
        wearBox = null;
        remove = null;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        if (detailOnly()) {
            button(panelX() + 8, panelY() + 5, 44, "Back", () -> {
                detail = false;
                rebuildWidgets();
            });
        } else {
            int x = panelX() + (split() ? 50 : 8);
            x = tab(x, "Pickaxes", false);
            tab(x, "Blacklist (" + blocked.size() + ")", true);
        }
        if (blacklist) {
            initBlacklist();
        } else {
            if (!detailOnly()) {
                initList();
            }
            if (split() || detail) {
                initDetail();
            }
        }
        int bw = split() ? 80 : 65;
        int right = panelX() + panelW() - 8;
        int y = panelY() + panelH() - FOOT_H + 6;
        button(right - bw * 2 - 6, y, bw, "Cancel", this::onClose);
        button(right - bw, y, bw, "Done", () -> {
            config.pickaxes = entries;
            config.pickaxe_blacklist = blocked;
            GougeConfig.save();
            onClose();
        });
    }

    private int tab(int x, String text, boolean target) {
        int w = font.width(text) + 20;
        flat(x, panelY() + 7, w, HEAD_H - 7, () -> Component.literal(text), null, () -> {
            blacklist = target;
            draft = "";
            scroll = 0;
            rebuildWidgets();
        }, (g, b) -> {
            boolean on = blacklist == target;
            g.fill(b.getX(), b.getY(), b.getX() + w, b.getY() + b.getHeight(), on ? SELECTED : PANEL);
            g.renderOutline(b.getX(), b.getY(), w, b.getHeight(), on ? ACCENT : b.isHoveredOrFocused() ? HOVER : PANEL_LINE);
            g.drawCenteredString(font, text, b.getX() + w / 2, b.getY() + 8, on ? WHITE : GRAY);
        });
        return x + w + 4;
    }

    private void initInput(int y, String hint, String action, int buttonW, Consumer<String> add, java.util.function.Predicate<String> taken) {
        int x = panelX() + 8;
        int w = areaW() - 16 - buttonW - 4;
        Button go = Button.builder(Component.literal(action), b -> {
            String id = draft;
            draft = "";
            add.accept(id);
            rebuildWidgets();
        }).bounds(x + w + 4, y, buttonW, 20).build();
        input = new EditBox(font, x, y, w, 20, Component.literal(hint));
        input.setMaxLength(128);
        input.setHint(Component.literal(fit(hint, w - 10)).withStyle(ChatFormatting.DARK_GRAY));
        Consumer<String> check = v -> {
            draft = v.trim().toLowerCase(Locale.ROOT);
            boolean ok = valid(draft) && !draft.equals(FALLBACK) && !taken.test(draft);
            go.active = ok;
            input.setTextColor(ok || draft.isEmpty() ? 0xFFE0E0E0 : 0xFFFFC14D);
        };
        input.setValue(draft);
        input.setResponder(check);
        check.accept(draft);
        addRenderableWidget(input);
        addRenderableWidget(go);
    }

    private void initList() {
        initInput(bodyY() + 8, "Add item or #tag", "Add", 36, id -> {
            PickaxeStats last = entries.remove(FALLBACK);
            entries.put(id, copy(last));
            entries.get(id).can_grip = null;
            entries.put(FALLBACK, last);
            selected = id;
            detail = true;
            scroll = entries.size();
        }, entries::containsKey);
        List<String> ids = new ArrayList<>(entries.keySet());
        int h = rowH();
        int w = rowW();
        for (int i = scroll; i < Math.min(ids.size(), scroll + visibleRows()); i++) {
            String id = ids.get(i);
            flat(panelX() + 8, rowsY() + (i - scroll) * (h + 2), w, h, () -> info(id).name(), null, () -> select(id), (g, b) -> {
                boolean on = split() && id.equals(selected);
                int x = b.getX();
                int y = b.getY();
                g.fill(x, y, x + w, y + h, on ? SELECTED : CARD);
                g.renderOutline(x, y, w, h, on ? ACCENT : b.isHoveredOrFocused() ? HOVER : CARD_LINE);
                icon(g, info(id), x + 5, y + (h - 16) / 2);
                String note = note(id);
                int ty = y + (h - 8) / 2;
                int nw = note.isEmpty() ? 0 : font.width(note) + 6;
                g.drawString(font, fit(info(id).name().getString(), w - 32 - nw), x + 26, ty, info(id).ok() ? WHITE : RED);
                g.drawString(font, note, x + w - nw, ty, note.endsWith("off") ? 0xFFFFC14D : RED);
            });
        }
    }

    private String note(String id) {
        PickaxeStats s = entries.get(id);
        if (blocked.contains(id)) {
            return "Blocked";
        }
        if (Boolean.FALSE.equals(s.can_grip)) {
            return "No grip";
        }
        long off = MOVES.stream().filter(m -> !m.get().apply(s)).count();
        return off == 0 ? "" : off + " off";
    }

    private void select(String id) {
        selected = id;
        if (!split()) {
            detail = true;
            rebuildWidgets();
            return;
        }
        sync();
    }

    private void sync() {
        syncing = true;
        hangBox.setValue(fmt(stats().hang_time));
        wearBox.setValue(String.valueOf(stats().damage_rate));
        syncing = false;
        remove.visible = !selected.equals(FALLBACK);
    }

    private int numbersY() {
        return bodyY() + (roomy() ? 10 : 6) + (split() ? roomy() ? 32 : 26 : 0);
    }

    private int boxH() {
        return roomy() ? 34 : 26;
    }

    private int gap() {
        return roomy() ? 8 : 4;
    }

    private int gripY() {
        return numbersY() + boxH() + gap();
    }

    private int movesY() {
        return gripY() + boxH() + gap();
    }

    private void initDetail() {
        int x = detailX();
        int w = detailW();
        remove = Button.builder(Component.literal("Remove").withStyle(ChatFormatting.RED), b -> {
            entries.remove(selected);
            selected = entries.keySet().iterator().next();
            detail = false;
            rebuildWidgets();
        }).bounds(x + w - 54, detailOnly() ? panelY() + 5 : bodyY() + (roomy() ? 12 : 6), 54, 20).build();
        addRenderableWidget(remove);

        int cw = (w - gap()) / 2;
        hangBox = number(x, cw, "Hang time in seconds", 0.5, v -> stats().hang_time = v, () -> stats().hang_time, 3600);
        wearBox = number(x + cw + gap(), cw, "Wear in durability per second", 1, v -> stats().damage_rate = (int) v,
                () -> stats().damage_rate, 1000);
        sync();

        int sw = Math.min(46, (w - 60) / 3);
        String[] names = {"Auto", "Always", "Never"};
        Boolean[] values = {null, true, false};
        String[] tips = {"Pickaxes can grip, other items can't.", "Grips even if it is not a pickaxe.", "Never grips. Turns every move off."};
        for (int i = 0; i < 3; i++) {
            String name = names[i];
            Boolean value = values[i];
            flat(x + w - 5 - (3 - i) * sw, gripY() + (boxH() - 20) / 2, sw, 20, () -> Component.literal("Grip: " + name), tips[i],
                    () -> stats().can_grip = value, (g, b) -> {
                        boolean on = stats().can_grip == value || value != null && value.equals(stats().can_grip);
                        g.fill(b.getX(), b.getY(), b.getX() + sw, b.getY() + 20, on ? ACCENT : OFF);
                        g.renderOutline(b.getX(), b.getY(), sw, 20, b.isHoveredOrFocused() ? WHITE : 0xFF000000);
                        Component text = Component.literal(name).withStyle(on ? ChatFormatting.BLACK : ChatFormatting.WHITE);
                        g.drawString(font, text, b.getX() + (sw - font.width(text)) / 2, b.getY() + 6, WHITE, !on);
                    });
        }

        for (int i = 0; i < MOVES.size(); i++) {
            Move m = MOVES.get(i);
            BooleanSupplier on = () -> m.get().apply(stats());
            int sx = moveX(i) + moveW() - 49;
            flat(sx, moveY(i) + (moveH() - 18) / 2, 44, 18, () -> Component.literal(m.label() + (on.getAsBoolean() ? ": on" : ": off")),
                    roomy() ? null : m.hint(), () -> m.flip().accept(stats()), (g, b) -> {
                        boolean yes = on.getAsBoolean();
                        int bx = b.getX();
                        int by = b.getY();
                        g.fill(bx, by, bx + 44, by + 18, yes ? GREEN : OFF);
                        g.renderOutline(bx, by, 44, 18, b.isHoveredOrFocused() ? WHITE : 0xFF000000);
                        int knob = yes ? bx + 29 : bx + 2;
                        g.fill(knob, by + 2, knob + 13, by + 16, 0xFFC9C9D0);
                        g.fill(knob, by + 15, knob + 13, by + 16, 0xFF85858D);
                        g.drawString(font, yes ? "On" : "Off", yes ? bx + 9 : bx + 21, by + 5, WHITE);
                    });
        }
    }

    private int moveH() {
        return roomy() ? 28 : 26;
    }

    private int moveW() {
        return roomy() ? detailW() : (detailW() - gap()) / 2;
    }

    private int moveX(int i) {
        return roomy() ? detailX() : detailX() + i % 2 * (moveW() + gap());
    }

    private int moveY(int i) {
        return movesY() + (roomy() ? i * moveH() : i / 2 * (moveH() + gap()));
    }

    private EditBox number(int x, int cw, String label, double step, DoubleConsumer set, Supplier<Number> get, double max) {
        int y = numbersY() + (boxH() - 20) / 2;
        boolean steps = cw >= 138;
        int right = x + cw - 5;
        int bw = 36;
        EditBox box = new EditBox(font, right - bw - (steps ? 20 : 0), y, bw, 20, Component.literal(label));
        box.setMaxLength(7);
        box.setResponder(v -> {
            if (syncing) {
                box.setTextColor(0xFFE0E0E0);
                return;
            }
            try {
                double n = Double.parseDouble(v.trim());
                boolean ok = n >= 0 && n <= max;
                box.setTextColor(ok ? 0xFFE0E0E0 : 0xFFFF5555);
                if (ok) {
                    set.accept(n);
                }
            } catch (NumberFormatException e) {
                box.setTextColor(0xFFFF5555);
            }
        });
        addRenderableWidget(box);
        if (steps) {
            button(right - bw - 40, y, 18, "-", () -> box.setValue(fmt(Math.max(0, get.get().doubleValue() - step))));
            button(right - 18, y, 18, "+", () -> box.setValue(fmt(Math.min(max, get.get().doubleValue() + step))));
        }
        return box;
    }

    private void initBlacklist() {
        initInput(bodyY() + 22, "Block an item or #tag", "Block", 44, id -> {
            blocked.add(id);
            scroll = blocked.size();
        }, blocked::contains);
        for (int i = scroll * columns(); i < Math.min(blocked.size(), (scroll + visibleRows()) * columns()); i++) {
            String id = blocked.get(i);
            button(blockX(i) + rowW() - 57, blockY(i) + 5, 52, "Unblock", () -> {
                blocked.remove(id);
                rebuildWidgets();
            });
        }
    }

    private int blockX(int i) {
        return panelX() + 8 + i % columns() * (rowW() + 4);
    }

    private int blockY(int i) {
        return rowsY() + (i / columns() - scroll) * (rowH() + 2);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    protected EditBox idBox() {
        return input != null && input.isFocused() ? input : null;
    }

    private int barX() {
        return panelX() + areaW() - 12;
    }

    private void scrollTo(int target) {
        int next = Math.max(0, Math.min(maxScroll(), target));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
        }
    }

    private boolean overRows(double x, double y) {
        return !detailOnly() && x >= panelX() && x < panelX() + areaW() && y >= rowsY() && y < bodyY() + bodyH();
    }

    @Override
    protected boolean scrolled(double x, double y, int direction) {
        if (!overRows(x, y)) {
            return false;
        }
        scrollTo(scroll - direction);
        return true;
    }

    @Override
    protected boolean pressed(double x, double y) {
        if (maxScroll() == 0 || !overRows(x, y) || x < barX() || x > barX() + 8) {
            return false;
        }
        drag = my -> scrollTo((int) Math.round((my - rowsY()) / (visibleRows() * (rowH() + 2.0)) * maxScroll()));
        drag.accept(y);
        return true;
    }

    private void box(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, CARD);
        g.renderOutline(x, y, w, h, CARD_LINE);
    }

    private void label(GuiGraphics g, int x, int y, int h, String text, String hint, int color) {
        g.drawString(font, text, x + 7, roomy() ? y + h / 2 - 10 : y + (h - 8) / 2, color);
        if (roomy()) {
            g.drawString(font, hint, x + 7, y + h / 2 + 2, GRAY);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        int px = panelX();
        int py = panelY();
        int pw = panelW();
        int ph = panelH();
        g.fill(px, py, px + pw, py + ph, 0xF0131318);
        g.renderOutline(px, py, pw, ph, PANEL_LINE);
        g.fill(px, bodyY() - 1, px + pw, bodyY(), PANEL_LINE);
        g.fill(px, py + ph - FOOT_H, px + pw, py + ph - FOOT_H + 1, PANEL_LINE);
        if (split()) {
            g.drawString(font, "Gouge", px + 10, py + 12, 0xFFFFD36B);
        }
        int n = blacklist ? blocked.size() : entries.size();
        g.drawString(font, n + (blacklist ? " blocked" : n == 1 ? " entry" : " entries"), px + 10, py + ph - FOOT_H + 12, GRAY);
        if (maxScroll() > 0 && !detailOnly()) {
            int track = visibleRows() * (rowH() + 2) - 2;
            int thumb = Math.max(12, track * visibleRows() / totalRows());
            int ty = rowsY() + (track - thumb) * scroll / maxScroll();
            g.fill(barX(), rowsY(), barX() + 4, rowsY() + track, 0xFF2A2A32);
            g.fill(barX(), ty, barX() + 4, ty + thumb, ACCENT);
        }
        if (blacklist) {
            paintBlacklist(g);
        } else if (split() || detail) {
            paintDetail(g);
        }
    }

    private void paintBlacklist(GuiGraphics g) {
        g.drawString(font, fit("These can never grip, whatever the Pickaxes tab says.", panelW() - 20), panelX() + 9, bodyY() + 8, GRAY);
        if (blocked.isEmpty()) {
            g.drawString(font, "Nothing is blocked.", panelX() + 9, rowsY() + 6, WHITE);
        }
        for (int i = scroll * columns(); i < Math.min(blocked.size(), (scroll + visibleRows()) * columns()); i++) {
            Info info = info(blocked.get(i));
            box(g, blockX(i), blockY(i), rowW(), rowH());
            icon(g, info, blockX(i) + 6, blockY(i) + 7);
            int room = rowW() - 90;
            g.drawString(font, fit(info.name().getString(), room), blockX(i) + 28, blockY(i) + 5, info.ok() ? WHITE : RED);
            g.drawString(font, fit(blocked.get(i), room), blockX(i) + 28, blockY(i) + 17, GRAY);
        }
    }

    private void paintDetail(GuiGraphics g) {
        int x = detailX();
        int w = detailW();
        Info info = info(selected);
        if (split()) {
            g.fill(x - 10, bodyY(), x - 9, bodyY() + bodyH(), PANEL_LINE);
            int hy = bodyY() + (roomy() ? 10 : 5);
            g.fill(x, hy, x + 24, hy + 24, 0xFF08080A);
            g.renderOutline(x, hy, 24, 24, 0xFF5A5A66);
            icon(g, info, x + 4, hy + 4);
            int room = w - 90;
            g.drawString(font, fit(info.name().getString(), room), x + 30, hy + 3, info.ok() ? WHITE : RED);
            g.drawString(font, fit(selected.equals(FALLBACK) ? "No entry of its own" : selected, room), x + 30, hy + 14, GRAY);
        } else {
            icon(g, info, panelX() + 58, panelY() + 7);
            g.drawString(font, fit(info.name().getString(), panelW() - 150), panelX() + 80, panelY() + 11, info.ok() ? WHITE : RED);
        }
        int cw = (w - gap()) / 2;
        box(g, x, numbersY(), cw, boxH());
        box(g, x + cw + gap(), numbersY(), cw, boxH());
        label(g, x, numbersY(), boxH(), "Hang time", "seconds", WHITE);
        label(g, x + cw + gap(), numbersY(), boxH(), "Wear", "per second", WHITE);
        box(g, x, gripY(), w, boxH());
        Boolean grip = stats().can_grip;
        boolean isBlocked = blocked.contains(selected);
        label(g, x, gripY(), boxH(), roomy() ? "Grip walls" : "Grip", isBlocked ? "Blocked by the blacklist"
                : grip == null ? "Pickaxes can, other items can't" : grip ? "Even if it is not a pickaxe" : "Turns every move off", isBlocked ? RED : WHITE);
        boolean dead = isBlocked || Boolean.FALSE.equals(grip);
        if (roomy()) {
            box(g, x, movesY(), w, moveH() * MOVES.size());
        }
        for (int i = 0; i < MOVES.size(); i++) {
            Move m = MOVES.get(i);
            if (!roomy()) {
                box(g, moveX(i), moveY(i), moveW(), moveH());
            } else if (i > 0) {
                g.fill(x + 1, moveY(i), x + w - 1, moveY(i) + 1, 0xFF2A2A33);
            }
            boolean noClimb = m.label().equals("Launch") && !stats().can_climb;
            label(g, moveX(i), moveY(i), moveH(), m.label(), noClimb ? "Does nothing while Climb is off" : m.hint(),
                    dead || noClimb || !m.get().apply(stats()) ? GRAY : WHITE);
        }
    }
}

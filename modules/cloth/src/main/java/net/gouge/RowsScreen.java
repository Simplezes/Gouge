package net.gouge;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class RowsScreen extends EditorScreen {

    public record Spec(String title, String hint, String[] labels, boolean kindColumn, String[] blank, boolean blocks) {
    }

    private static final int CARD_H = 42;
    private static final int ROW = 46;
    private static final int ID_W = 170;
    private static final int VAL_W = 64;
    private static final int KIND_W = 130;
    private static final int NARROW_VAL_W = 54;
    private static final int NARROW_KIND_W = 90;

    private final Screen parent;
    private final Spec spec;
    private final List<String[]> rows;
    private final Consumer<List<String[]>> onDone;
    private final List<EditBox> idBoxes = new ArrayList<>();
    private final List<String[]> shown = new ArrayList<>();
    private int page;

    public RowsScreen(Screen parent, Spec spec, List<String[]> rows, Consumer<List<String[]>> onDone) {
        super(Component.literal(spec.title()), spec.blocks());
        this.parent = parent;
        this.spec = spec;
        this.rows = rows;
        this.onDone = onDone;
    }

    private static String kindText(String kind) {
        return switch (kind) {
            case "hard" -> "Hard (you hang)";
            case "soft" -> "Soft (you slide)";
            default -> "Default";
        };
    }

    private static String nextKind(String kind) {
        return switch (kind) {
            case "default" -> "hard";
            case "hard" -> "soft";
            default -> "default";
        };
    }

    private boolean narrow() {
        return width - 32 < 74 + ID_W + valuesWidth(KIND_W, VAL_W);
    }

    private int valWidth() {
        return narrow() ? NARROW_VAL_W : VAL_W;
    }

    private int kindWidth() {
        return narrow() ? NARROW_KIND_W : KIND_W;
    }

    private int valuesWidth(int kind, int val) {
        int n = spec.labels().length - 1;
        return spec.kindColumn() ? kind + (n - 1) * (val + 6) : Math.max(0, n * val + (n - 1) * 6);
    }

    private int idWidth() {
        return cardWidth() - 74 - valuesWidth(kindWidth(), valWidth());
    }

    private String header(int column, int room) {
        String label = spec.labels()[column];
        return font.plainSubstrByWidth(narrow() ? label.replaceAll(",.*| or .*| \\(.*", "") : label, room);
    }

    private int cardWidth() {
        return Math.min(width - 32, 74 + ID_W + valuesWidth(KIND_W, VAL_W));
    }

    private int panelWidth() {
        return Math.min(width - 8, Math.max(cardWidth() + 24, 360));
    }

    private int cardLeft() {
        return (width - cardWidth()) / 2;
    }

    private List<FormattedCharSequence> hintLines() {
        List<FormattedCharSequence> lines = font.split(Component.literal(spec.hint()), panelWidth() - 24);
        return height - 128 - lines.size() * 11 < ROW ? List.of() : lines;
    }

    private int rowsTop() {
        return 30 + hintLines().size() * 11 + 22;
    }

    private int perPage() {
        return Math.max(1, (height - 76 - rowsTop()) / ROW);
    }

    @Override
    protected void init() {
        idBoxes.clear();
        shown.clear();
        int perPage = perPage();
        int pages = Math.max(1, (rows.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pages - 1));
        int left = cardLeft();
        int cardY = rowsTop();
        for (int i = page * perPage; i < Math.min(rows.size(), (page + 1) * perPage); i++) {
            String[] row = rows.get(i);
            shown.add(row);
            int y = cardY + 6;
            EditBox id = new EditBox(font, left + 37, y + 1, idWidth() - 2, 18, Component.literal(spec.labels()[0]));
            id.setMaxLength(128);
            id.setValue(row[0]);
            id.setTextColor(valid(row[0]) ? 0xFFE0E0E0 : 0xFFFF5555);
            id.setResponder(v -> {
                row[0] = v;
                id.setTextColor(valid(v) ? 0xFFE0E0E0 : 0xFFFF5555);
            });
            idBoxes.add(addRenderableWidget(id));
            int x = left + 36 + idWidth() + 6;
            for (int c = 1; c < spec.labels().length; c++) {
                final int col = c;
                if (c == 1 && spec.kindColumn()) {
                    addRenderableWidget(Button.builder(Component.literal(kindText(row[1])), b -> {
                        row[1] = nextKind(row[1]);
                        b.setMessage(Component.literal(kindText(row[1])));
                    }).bounds(x, y, kindWidth(), 20).build());
                    x += kindWidth() + 6;
                } else {
                    EditBox v = new EditBox(font, x + 1, y + 1, valWidth() - 2, 18, Component.literal(spec.labels()[c]));
                    v.setMaxLength(16);
                    v.setValue(row[c]);
                    v.setResponder(t -> row[col] = t);
                    addRenderableWidget(v);
                    x += valWidth() + 6;
                }
            }
            addRenderableWidget(Button.builder(Component.literal("X").withStyle(ChatFormatting.RED), b -> {
                rows.remove(row);
                rebuildWidgets();
            }).bounds(left + cardWidth() - 26, y, 20, 20).build());
            cardY += ROW;
        }
        int cx = width / 2;
        int buttons = height - 56;
        int bw = Math.max(60, Math.min(150, panelWidth() / 2 - 17));
        addRenderableWidget(Button.builder(Component.literal("+ Add"), b -> {
            rows.add(spec.blank().clone());
            page = Integer.MAX_VALUE;
            rebuildWidgets();
        }).bounds(cx - 147, buttons, 80, 20).build());
        Button prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            page--;
            rebuildWidgets();
        }).bounds(cx - 59, buttons, 24, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            page++;
            rebuildWidgets();
        }).bounds(cx + 123, buttons, 24, 20).build());
        prev.active = page > 0;
        next.active = page < pages - 1;
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> {
            onDone.accept(rows);
            minecraft.setScreen(parent);
        }).bounds(cx - bw - 5, height - 30, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx + 5, height - 30, bw, 20).build());
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    protected EditBox idBox() {
        for (EditBox b : idBoxes) {
            if (b.isFocused()) {
                return b;
            }
        }
        return null;
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        super.renderBackground(g);
        int mouseX = lastMx;
        int mouseY = lastMy;
        int pw = panelWidth();
        int px = (width - pw) / 2;
        g.fill(px, 6, px + pw, height - 6, PANEL);
        g.renderOutline(px, 6, pw, height - 12, PANEL_LINE);

        g.drawCenteredString(font, title, width / 2, 14, 0xFFFFD36B);
        int hy = 28;
        for (FormattedCharSequence line : hintLines()) {
            g.drawString(font, line, (width - font.width(line)) / 2, hy, 0xFFA0A0A8);
            hy += 11;
        }
        g.fill(px + 12, hy + 4, px + pw - 12, hy + 5, PANEL_LINE);

        int left = cardLeft();
        int labelY = rowsTop() - 12;
        g.drawString(font, header(0, idWidth()), left + 38, labelY, ACCENT);
        int lx = left + 36 + idWidth() + 6;
        for (int c = 1; c < spec.labels().length; c++) {
            g.drawString(font, header(c, c == 1 && spec.kindColumn() ? kindWidth() : valWidth() + 4), lx + 2, labelY, ACCENT);
            lx += (c == 1 && spec.kindColumn() ? kindWidth() : valWidth()) + 6;
        }

        int cardY = rowsTop();
        for (String[] row : shown) {
            boolean hover = mouseX >= left && mouseX < left + cardWidth() && mouseY >= cardY && mouseY < cardY + CARD_H;
            g.fill(left, cardY, left + cardWidth(), cardY + CARD_H, hover ? 0xFF22222B : CARD);
            g.renderOutline(left, cardY, cardWidth(), CARD_H, hover ? ACCENT : CARD_LINE);
            Info info = info(row[0]);
            g.fill(left + 6, cardY + 8, left + 30, cardY + 32, 0xFF0B0B0E);
            g.renderOutline(left + 6, cardY + 8, 24, 24, info.ok() ? 0xFF5A5A66 : 0xFF70404A);
            icon(g, info, left + 10, cardY + 12);
            g.drawString(font, info.name(), left + 38, cardY + 30, 0xFFFFFFFF);
            cardY += ROW;
        }

        int footer = height - 62;
        g.fill(px + 12, footer, px + pw - 12, footer + 1, PANEL_LINE);
        int pages = Math.max(1, (rows.size() + perPage() - 1) / perPage());
        g.drawCenteredString(font, "Page " + (page + 1) + " / " + pages + "   " + rows.size() + (rows.size() == 1 ? " entry" : " entries"),
                width / 2 + 44, height - 50, 0xFFA0A0A8);
    }
}

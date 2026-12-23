package net.gouge;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.regex.Pattern;

abstract class EditorScreen extends Screen {

    protected record Info(Component name, boolean ok, ItemStack stack, String glyph, ResourceLocation texture) {
    }

    private static final Pattern ID = Pattern.compile("fallback|#?[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final int SUGGEST_H = 22;
    private static final int SUGGEST_W = 210;
    private static final int SUGGEST_ROWS = 5;
    private static final int MAX_MATCHES = 400;
    protected static final int PANEL = 0xD0101014;
    protected static final int PANEL_LINE = 0xFF3C3C46;
    protected static final int CARD = 0xFF1B1B22;
    protected static final int CARD_LINE = 0xFF34343F;
    protected static final int ACCENT = 0xFFFFAA00;

    private final boolean blocks;
    protected DoubleConsumer drag;
    private final List<String> ids;
    private final Map<String, Info> infoCache = new HashMap<>();
    private EditBox suggestBox;
    private List<String> suggestions = List.of();
    private int suggestOffset;
    private int suggestTop;
    private String suggestQuery = "";
    protected int lastMx;
    protected int lastMy;

    protected EditorScreen(Component title, boolean blocks) {
        super(title);
        this.blocks = blocks;
        List<String> all = new ArrayList<>();
        if (blocks) {
            BuiltInRegistries.BLOCK.keySet().forEach(k -> all.add(k.toString()));
        } else {
            BuiltInRegistries.ITEM.keySet().forEach(k -> all.add(k.toString()));
        }
        all.sort(null);
        this.ids = all;
    }

    protected abstract EditBox idBox();

    protected boolean scrolled(double x, double y, int direction) {
        return false;
    }

    protected boolean pressed(double x, double y) {
        return false;
    }

    protected static boolean valid(String id) {
        return ID.matcher(id).matches();
    }

    private List<String> matches(String text) {
        String q = text.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty() || q.startsWith("#")) {
            return List.of();
        }
        List<String> starts = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        for (String id : ids) {
            if (id.equals(q)) {
                return List.of();
            }
            String path = id.substring(id.indexOf(':') + 1);
            if (id.startsWith(q) || path.startsWith(q)) {
                starts.add(id);
            } else if (id.contains(q)) {
                contains.add(id);
            }
        }
        starts.addAll(contains);
        return starts.size() > MAX_MATCHES ? starts.subList(0, MAX_MATCHES) : starts;
    }

    private int visibleSuggestions() {
        return Math.min(suggestions.size(), SUGGEST_ROWS);
    }

    private int maxOffset() {
        return Math.max(0, suggestions.size() - SUGGEST_ROWS);
    }

    private boolean overDropdown(double x, double y) {
        return suggestBox != null && !suggestions.isEmpty() && x >= suggestBox.getX() && x < suggestBox.getX() + SUGGEST_W
                && y >= suggestTop && y < suggestTop + visibleSuggestions() * SUGGEST_H + 2;
    }

    private void scrollTo(double y) {
        double ratio = (y - suggestTop - 2) / (visibleSuggestions() * SUGGEST_H - 2.0);
        suggestOffset = Math.max(0, Math.min(maxOffset(), (int) Math.round(ratio * maxOffset())));
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (drag != null) {
            drag.accept(my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (drag != null) {
            drag = null;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollY) {
        if (overDropdown(x, y) || (suggestBox != null && !suggestions.isEmpty() && suggestBox.isMouseOver(x, y))) {
            suggestOffset = Math.max(0, Math.min(maxOffset(), suggestOffset - (int) Math.signum(scrollY)));
            return true;
        }
        if (scrolled(x, y, (int) Math.signum(scrollY))) {
            return true;
        }
        return super.mouseScrolled(x, y, scrollY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (overDropdown(mx, my)) {
            if (suggestions.size() > SUGGEST_ROWS && mx >= suggestBox.getX() + SUGGEST_W - 9) {
                drag = this::scrollTo;
                scrollTo(my);
                return true;
            }
            int idx = suggestOffset + (int) ((my - suggestTop - 1) / SUGGEST_H);
            if (idx >= 0 && idx < suggestions.size()) {
                suggestBox.setValue(suggestions.get(idx));
                suggestions = List.of();
                return true;
            }
        }
        if (pressed(mx, my)) {
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    protected Info info(String raw) {
        String id = raw == null ? "" : raw.trim();
        return infoCache.computeIfAbsent(id, this::lookup);
    }

    private Info lookup(String id) {
        if (id.isEmpty()) {
            return new Info(Component.literal("Type an id").withStyle(ChatFormatting.DARK_GRAY), false, null, "?", null);
        }
        if (id.equals("fallback")) {
            return new Info(Component.literal("Every other pickaxe").withStyle(ChatFormatting.GRAY), true, null, "*", null);
        }
        if (id.startsWith("#")) {
            return new Info(Component.literal("Tag (everything in it)").withStyle(ChatFormatting.GRAY), true, null, "#", null);
        }
        ResourceLocation key = valid(id) ? ResourceLocation.tryParse(id) : null;
        String kind = blocks ? "block" : "item";
        if (key != null && blocks && BuiltInRegistries.BLOCK.containsKey(key)) {
            var block = BuiltInRegistries.BLOCK.get(key);
            ItemStack st = stack(block.asItem());
            return new Info(Component.translatable(block.getDescriptionId()).withStyle(ChatFormatting.GREEN), true, st, "", st == null ? texture(key, "block") : null);
        }
        if (key != null && !blocks && BuiltInRegistries.ITEM.containsKey(key)) {
            var item = BuiltInRegistries.ITEM.get(key);
            ItemStack st = stack(item);
            return new Info(Component.translatable(item.getDescriptionId()).withStyle(ChatFormatting.GREEN), true, st, "", st == null ? texture(key, "item") : null);
        }
        return new Info(Component.literal("Unknown " + kind + " (ignored in game)").withStyle(ChatFormatting.RED), false, null, "?", null);
    }

    private ResourceLocation texture(ResourceLocation key, String folder) {
        ResourceLocation tex = ResourceLocation.tryParse(key.getNamespace() + ":textures/" + folder + "/" + key.getPath() + ".png");
        return tex != null && minecraft.getResourceManager().getResource(tex).isPresent() ? tex : null;
    }

    private static ItemStack stack(net.minecraft.world.item.Item item) {
        try {
            return new ItemStack(item);
        } catch (RuntimeException e) {
            return null;
        }
    }

    protected void icon(GuiGraphics g, Info info, int x, int y) {
        if (info.stack() != null) {
            g.renderItem(info.stack(), x, y);
        } else if (info.texture() != null) {
            g.blit(info.texture(), x, y, 0f, 0f, 16, 16, 16, 16);
        } else {
            String glyph = info.glyph().isEmpty() ? "?" : info.glyph();
            g.drawCenteredString(font, glyph, x + 8, y + 4, info.ok() ? 0xFFB0B0B8 : 0xFFFF7070);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        lastMx = mouseX;
        lastMy = mouseY;
        renderBackground(g);
        super.render(g, mouseX, mouseY, delta);
        EditBox focused = idBox();
        suggestBox = focused;
        suggestions = focused != null ? matches(focused.getValue()) : List.of();
        if (suggestions.isEmpty()) {
            return;
        }
        if (!focused.getValue().equals(suggestQuery)) {
            suggestQuery = focused.getValue();
            suggestOffset = 0;
        }
        suggestOffset = Math.max(0, Math.min(maxOffset(), suggestOffset));
        int visible = visibleSuggestions();
        int h = visible * SUGGEST_H + 2;
        int sx = focused.getX() - 1;
        int sy = focused.getY() + 21;
        if (sy + h > height - 8) {
            sy = focused.getY() - h - 2;
        }
        suggestTop = sy;
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 300f);
        g.fill(sx, sy, sx + SUGGEST_W, sy + h, 0xFF101014);
        g.renderOutline(sx, sy, SUGGEST_W, h, ACCENT);
        for (int i = 0; i < visible; i++) {
            String id = suggestions.get(suggestOffset + i);
            Info info = info(id);
            int ly = sy + 1 + i * SUGGEST_H;
            boolean hover = mouseX >= sx && mouseX < sx + SUGGEST_W - 9 && mouseY >= ly && mouseY < ly + SUGGEST_H;
            if (hover) {
                g.fill(sx + 1, ly, sx + SUGGEST_W - 9, ly + SUGGEST_H, 0xFF3A3A46);
            }
            if (info.stack() != null) {
                g.renderItem(info.stack(), sx + 4, ly + 3);
            } else if (info.texture() != null) {
                g.blit(info.texture(), sx + 4, ly + 3, 0f, 0f, 16, 16, 16, 16);
            } else {
                g.drawCenteredString(font, "?", sx + 12, ly + 7, 0xFFB0B0B8);
            }
            g.drawString(font, info.name(), sx + 26, ly + 3, 0xFFFFFFFF);
            g.drawString(font, id, sx + 26, ly + 12, hover ? 0xFFFFFFA0 : 0xFF8A8A94);
        }
        if (suggestions.size() > SUGGEST_ROWS) {
            int trackX = sx + SUGGEST_W - 7;
            int trackY = sy + 2;
            int trackH = h - 4;
            g.fill(trackX, trackY, trackX + 4, trackY + trackH, 0xFF2A2A32);
            int thumbH = Math.max(12, trackH * SUGGEST_ROWS / suggestions.size());
            int thumbY = trackY + (trackH - thumbH) * suggestOffset / maxOffset();
            g.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, ACCENT);
        }
        g.pose().popPose();
    }
}

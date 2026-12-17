package com.example.coconut;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Coconut Client v2 menu. Clicks come from the game's real mouse events. */
public class ClickGuiScreen extends Screen {
    private interface Action {
        void run(int button, double mx, double my);
    }

    private interface DragFn {
        void drag(double mx, double my);
    }

    private record Hit(int x1, int y1, int x2, int y2, Action action) {
    }

    private enum Tab {
        MODULES("Modules"), FAVORITES("Favorites"), KEYBINDS("Keybinds"), BLOCKS("Block ESP"), THEMES("Themes"),
        HUD("HUD Editor"), STATS("Statistics"), NOTIFS("Notifications"), LIBRARY("Library");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private static final Feature.Category[] CATS = Feature.Category.values();
    private static final int HEADER = 18;
    private static final int ROW = 16;
    private static final int SROW = 13;
    private static final int SIDE = 96;
    private static final int WINW = 112;
    private static final int FAVWIN = CATS.length;
    private static final int RECWIN = CATS.length + 1;

    private static Tab tab = Tab.MODULES;

    private final List<Hit> hits = new ArrayList<>();
    private DragFn dragFn;

    // windows
    private final float[] wx = new float[CATS.length + 2];
    private final float[] wy = new float[CATS.length + 2];
    private final boolean[] placed = new boolean[CATS.length + 2];
    private final boolean[] collapsed = new boolean[CATS.length + 2];
    private final float[] scroll = new float[CATS.length + 2];
    private final int[][] rect = new int[CATS.length + 2][4];
    private final List<Integer> order = new ArrayList<>();

    // list tabs
    private float listScroll;
    private float wpScroll;

    private EditBox search;
    private final EditBox[] macroBoxes = new EditBox[4];
    private String query = "";
    private String status = "";
    private long statusUntil;
    private String hoverDesc = "";
    private int profile = 1;
    private Feature binding;
    private Feature pendingBind;

    // effects and open/close animation
    private record Fx(double x, double y, long t) {
    }

    private final List<Fx> fx = new ArrayList<>();
    private final long openTime = System.currentTimeMillis();
    private boolean closing;
    private long closeTime;
    private static final double ANIM_MS = 220;

    // block picker
    private List<Block> allBlocks;
    private List<Block> shownBlocks = new ArrayList<>();
    private String shownQuery;

    // tooltip
    private Feature.Setting tipSetting;
    private Feature.Setting lastTip;
    private long tipSince;
    private int tipX, tipY;

    // starfield
    private static final int STARS = 170;
    private final float[] sx = new float[STARS];
    private final float[] sy = new float[STARS];
    private final float[] sd = new float[STARS];
    private final float[] sp = new float[STARS];
    private double shootStart = -100;
    private double shootNext = 3;
    private float shootX, shootY;
    private final Random rnd = new Random();

    public ClickGuiScreen() {
        super(Component.literal("Coconut Client"));
        Random r = new Random(1337);
        for (int i = 0; i < STARS; i++) {
            sx[i] = r.nextFloat();
            sy[i] = r.nextFloat();
            sd[i] = 0.2f + r.nextFloat() * 0.8f;
            sp[i] = r.nextFloat() * 6.28f;
        }
        for (int i = 0; i <= RECWIN; i++) {
            order.add(i);
            int[] saved = CoconutClient.CONFIG.windows.get(winName(i));
            if (saved != null && saved.length >= 2) {
                wx[i] = saved[0];
                wy[i] = saved[1];
                placed[i] = true;
            }
        }
    }

    private static String winName(int i) {
        return i == FAVWIN ? "Favorites" : (i == RECWIN ? "Recent" : CATS[i].label);
    }

    @Override
    protected void init() {
        search = new EditBox(this.font, this.width - 134, 5, 126, 14, Component.literal("Search"));
        search.setHint(Component.literal("Search..."));
        search.setValue(query);
        search.setResponder(s -> query = s.toLowerCase().trim());
        addRenderableWidget(search);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            EditBox b = new EditBox(this.font, 0, 0, 200, 14, Component.literal("Macro " + (i + 1)));
            b.setMaxLength(200);
            b.setValue(CoconutClient.CONFIG.macros.get(i));
            b.setResponder(s -> CoconutClient.CONFIG.macros.set(idx, s));
            macroBoxes[i] = b;
            addRenderableWidget(b);
        }
        layoutDefaults();
    }

    private int hmax() {
        int availH = this.height - 28 - 34;
        int availW = this.width - SIDE - 14;
        int perRow = Math.max(1, availW / (WINW + 6));
        int rows = (int) Math.ceil(CATS.length / (double) perRow);
        return Math.max(110, availH / rows - 6);
    }

    private void layoutDefaults() {
        int availW = this.width - SIDE - 14;
        int perRow = Math.max(1, availW / (WINW + 6));
        for (int i = 0; i < CATS.length; i++) {
            if (placed[i]) continue;
            wx[i] = SIDE + 8 + (i % perRow) * (WINW + 6);
            wy[i] = 34 + (i / perRow) * (hmax() + 6);
            placed[i] = true;
        }
        if (!placed[FAVWIN]) {
            wx[FAVWIN] = SIDE + 8;
            wy[FAVWIN] = 34;
            placed[FAVWIN] = true;
        }
        if (!placed[RECWIN]) {
            wx[RECWIN] = SIDE + 8 + WINW + 8;
            wy[RECWIN] = 34;
            placed[RECWIN] = true;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // we paint our own background
    }

    private float openAmount() {
        if (Theme.num("Open Animation", 1) < 0.5) return 1f;
        long now = System.currentTimeMillis();
        double t = closing ? 1 - (now - closeTime) / ANIM_MS : (now - openTime) / ANIM_MS;
        t = Math.max(0, Math.min(1, t));
        return (float) (t * (2 - t));
    }

    @Override
    public void onClose() {
        if (!closing && Theme.num("Open Animation", 1) >= 0.5) {
            closing = true;
            closeTime = System.currentTimeMillis();
        } else {
            super.onClose();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (closing && System.currentTimeMillis() - closeTime >= ANIM_MS) super.onClose();
    }

    private void clickFx(double x, double y) {
        if (Theme.num("Click Effects", 1) >= 0.5) {
            fx.add(new Fx(x, y, System.currentTimeMillis()));
            while (fx.size() > 24) fx.remove(0);
        }
        if (Theme.num("UI Sounds", 0) >= 0.5 && this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private void drawFx(GuiGraphics g) {
        long now = System.currentTimeMillis();
        fx.removeIf(f -> now - f.t() > 500);
        for (Fx f : fx) {
            double age = (now - f.t()) / 500.0;
            int cx = (int) f.x();
            int cy = (int) f.y();
            Gfx.circle(g, cx, cy, (int) (3 + age * 24), Gfx.alpha(Theme.accent(0.4f), (int) (110 * (1 - age))));
            for (int k = 0; k < 8; k++) {
                double ang = k * 0.785 + (f.t() % 100) / 16.0;
                int px = (int) (cx + Math.cos(ang) * age * 34);
                int py = (int) (cy + Math.sin(ang) * age * 34);
                g.fill(px, py, px + 2, py + 2, Gfx.alpha(0xFFFFFFFF, (int) (230 * (1 - age))));
            }
        }
    }

    @Override
    public void removed() {
        for (int i = 0; i <= RECWIN; i++) {
            CoconutClient.CONFIG.windows.put(winName(i), new int[]{(int) wx[i], (int) wy[i]});
        }
        Features.save();
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (mx >= h.x1 && mx < h.x2 && my >= h.y1 && my < h.y2) {
                if (search != null) search.setFocused(false);
                binding = null;
                pendingBind = null;
                h.action.run(btn, mx, my);
                if (pendingBind != null) binding = pendingBind;
                clickFx(mx, my);
                return true;
            }
        }
        binding = null;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragFn != null) {
            dragFn.drag(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragFn = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (tab == Tab.MODULES || tab == Tab.FAVORITES) {
            for (int k = order.size() - 1; k >= 0; k--) {
                int wi = order.get(k);
                if (!windowVisible(wi)) continue;
                int[] r = rect[wi];
                if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
                    scroll[wi] = Math.max(0, scroll[wi] - (float) scrollY * 16f);
                    return true;
                }
            }
        } else if (tab == Tab.LIBRARY && x > SIDE + 250) {
            wpScroll = Math.max(0, wpScroll - (float) scrollY * 14f);
        } else {
            listScroll = Math.max(0, listScroll - (float) scrollY * 16f);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key();
        if (binding != null) {
            if (k == GLFW.GLFW_KEY_BACKSPACE || k == GLFW.GLFW_KEY_DELETE) bindKey(binding, -1);
            else if (k != GLFW.GLFW_KEY_ESCAPE) bindKey(binding, k);
            binding = null;
            return true;
        }
        boolean typing = search != null && search.isFocused();
        for (EditBox b : macroBoxes) if (b != null && b.isFocused()) typing = true;
        if (k == GLFW.GLFW_KEY_RIGHT_SHIFT && !typing) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private void bindKey(Feature f, int code) {
        KeyMapping km = CoconutClient.KEYS.get(f);
        if (km == null) return;
        km.setKey(code < 0 ? InputConstants.UNKNOWN : InputConstants.Type.KEYSYM.getOrCreate(code));
        KeyMapping.resetMapping();
        this.minecraft.options.save();
        setStatus(f.name + " bound to " + (km.isUnbound() ? "nothing" : km.getTranslatedKeyMessage().getString()));
    }

    private static void applySlider(Feature.Setting s, double mx, int x, int w) {
        double f = Math.max(0, Math.min(1, (mx - x) / Math.max(1, w)));
        s.set(s.min + f * (s.max - s.min));
    }

    private void setStatus(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 3000;
    }

    private void addHit(int x1, int y1, int x2, int y2, int top, int bottom, Action a) {
        int cy1 = Math.max(y1, top);
        int cy2 = Math.min(y2, bottom);
        if (cy2 > cy1) hits.add(new Hit(x1, cy1, x2, cy2, a));
    }

    private boolean matches(Feature f) {
        return query.isEmpty() || f.name.toLowerCase().contains(query)
                || f.description.toLowerCase().contains(query);
    }

    private boolean windowVisible(int wi) {
        return tab == Tab.MODULES ? wi < CATS.length : (tab == Tab.FAVORITES && wi >= FAVWIN);
    }

    // ---------------------------------------------------------------- render

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        hits.clear();
        hoverDesc = "";
        tipSetting = null;
        double t = System.nanoTime() / 1.0e9;

        drawSpace(g, t);
        float opacity = (float) Theme.num("Panel Opacity", 0.82);

        // title
        String title = "COCONUT CLIENT";
        int tx = 10;
        for (int i = 0; i < title.length(); i++) {
            String ch = String.valueOf(title.charAt(i));
            g.drawString(this.font, ch, tx, 8, Theme.accent(i / (float) title.length()));
            tx += this.font.width(ch);
        }
        g.drawString(this.font, "v2.0", 10, 19, 0xFF7C84B0);

        search.visible = tab == Tab.MODULES || tab == Tab.FAVORITES || tab == Tab.KEYBINDS || tab == Tab.BLOCKS;
        for (EditBox b : macroBoxes) b.visible = false;

        drawSidebar(g, mouseX, mouseY, opacity);

        int cx = SIDE + 8;
        int cy = 34;
        int cw = this.width - cx - 8;
        int ch = this.height - 28 - cy;
        switch (tab) {
            case MODULES, FAVORITES -> drawWindows(g, mouseX, mouseY, opacity);
            case KEYBINDS -> drawKeybinds(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
            case BLOCKS -> drawBlocks(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
            case THEMES -> drawThemes(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
            case HUD -> drawHudEditor(g, cx, cy, cw, ch, mouseX, mouseY);
            case STATS -> drawStats(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
            case NOTIFS -> drawNotifs(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
            case LIBRARY -> drawLibrary(g, cx, cy, cw, ch, mouseX, mouseY, opacity);
        }

        drawFooter(g);
        super.render(g, mouseX, mouseY, delta);
        drawTooltip(g, mouseX, mouseY);
        drawFx(g);
        float open = openAmount();
        if (open < 1f) g.fill(0, 0, this.width, this.height, Gfx.alpha(themeTop(), (int) ((1 - open) * 255)));
    }

    private int themeTop() {
        return switch ((int) Theme.num("Theme", 0)) {
            case 1 -> 0xFF0B0221;
            case 2 -> 0xFF03120F;
            case 3 -> 0xFF140505;
            default -> 0xFF04061A;
        };
    }

    private int themeBottom() {
        return switch ((int) Theme.num("Theme", 0)) {
            case 1 -> 0xFF3A0B3F;
            case 2 -> 0xFF0B3A4A;
            case 3 -> 0xFF4A1A05;
            default -> 0xFF1B0B3A;
        };
    }

    private void drawSpace(GuiGraphics g, double t) {
        int w = this.width;
        int h = this.height;
        boolean stars = Theme.num("Stars", 1) >= 0.5;
        boolean planets = Theme.num("Planets", 1) >= 0.5;
        boolean shooting = Theme.num("Shooting Stars", 1) >= 0.5;
        double speed = Theme.num("Star Speed", 1.0);

        g.fillGradient(0, 0, w, h, themeTop(), themeBottom());
        Gfx.circle(g, (int) (w * 0.25), (int) (h * 0.35), (int) (h * 0.35), Gfx.alpha(Theme.accent1(), 0x12));
        Gfx.circle(g, (int) (w * 0.75), (int) (h * 0.7), (int) (h * 0.4), Gfx.alpha(Theme.accent2(), 0x12));

        if (planets) {
            int py = (int) (h * 0.78 + Math.sin(t * 0.3) * 3);
            Gfx.circle(g, (int) (w * 0.10), py, 46, 0xFF5B3FD6);
            Gfx.circle(g, (int) (w * 0.10) - 10, py - 10, 30, 0x407F6BFF);
            Gfx.circle(g, (int) (w * 0.10) + 14, py + 14, 24, 0x55120A3A);
            int py2 = (int) (h * 0.2 + Math.cos(t * 0.25) * 3);
            Gfx.circle(g, (int) (w * 0.92), py2, 22, 0xFFE8803A);
            Gfx.circle(g, (int) (w * 0.92) - 5, py2 - 5, 14, 0x40FFD9A0);
            Gfx.circle(g, (int) (w * 0.92) + 7, py2 + 7, 12, 0x40300A00);
        }

        if (stars) {
            for (int i = 0; i < STARS; i++) {
                double fx = (sx[i] + t * 0.004 * speed * sd[i]) % 1.0;
                int x = (int) (fx * w);
                int y = (int) (sy[i] * h);
                double tw = Math.sin(t * 2.0 + sp[i]);
                int a = (int) (90 + 160 * sd[i] * (0.5 + 0.5 * tw * tw));
                int col = Gfx.alpha(0xFFFFFFFF, Math.min(255, a));
                if (sd[i] > 0.85f) {
                    g.fill(x - 1, y, x + 2, y + 1, col);
                    g.fill(x, y - 1, x + 1, y + 2, col);
                } else if (sd[i] > 0.5f) {
                    g.fill(x, y, x + 2, y + 2, col);
                } else {
                    g.fill(x, y, x + 1, y + 1, col);
                }
            }
        }

        if (shooting) {
            if (t > shootNext) {
                shootStart = t;
                shootNext = t + 3 + rnd.nextDouble() * 5;
                shootX = rnd.nextFloat() * w * 0.7f;
                shootY = rnd.nextFloat() * h * 0.4f;
            }
            double k = (t - shootStart) / 0.9;
            if (k >= 0 && k <= 1) {
                for (int i = 0; i < 16; i++) {
                    double kk = k - i * 0.012;
                    if (kk < 0) break;
                    int x = (int) (shootX + kk * w * 0.45);
                    int y = (int) (shootY + kk * h * 0.3);
                    int a = (int) (255 * (1 - i / 16.0) * (1 - k * 0.5));
                    g.fill(x, y, x + 2, y + 2, Gfx.alpha(0xFFDDEEFF, a));
                }
            }
        }
    }

    // ---------------------------------------------------------------- sidebar / footer

    private void drawSidebar(GuiGraphics g, int mx, int my, float opacity) {
        int top = 32;
        int bottom = this.height - 28;
        Gfx.rrect(g, 4, top, SIDE - 2, bottom, Theme.radius(), Gfx.alpha(0xFF080A1A, (int) (opacity * 255)));
        int y = top + 6;
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tb = tabs[i];
            boolean over = mx >= 8 && mx < SIDE - 6 && my >= y && my < y + 18;
            boolean active = tb == tab;
            if (active) Gfx.rrect(g, 8, y, SIDE - 6, y + 18, 4, Gfx.alpha(Theme.accent(i / 8f), 0x99));
            else if (over) Gfx.rrect(g, 8, y, SIDE - 6, y + 18, 4, 0x28FFFFFF);
            g.fill(12, y + 6, 18, y + 12, Theme.accent(i / 8f));
            g.drawString(this.font, tb.label, 24, y + 5, active ? 0xFFFFFFFF : 0xFFB8BCD6);
            hits.add(new Hit(8, y, SIDE - 6, y + 18, (b, x, yy) -> {
                tab = tb;
                listScroll = 0;
                wpScroll = 0;
            }));
            y += 21;
        }
    }

    private void drawFooter(GuiGraphics g) {
        int h = this.height;
        g.fill(0, h - 24, this.width, h, 0xA005061A);
        g.fill(0, h - 24, this.width, h - 23, 0x40FFFFFF);
        String text = System.currentTimeMillis() < statusUntil ? status : hoverDesc;
        if (text.isEmpty()) text = "Left click: toggle   Right click: settings   Middle click: favorite";
        if (this.font.width(text) > this.width - 150) text = this.font.plainSubstrByWidth(text, this.width - 160) + "...";
        g.drawString(this.font, text, 8, h - 16, 0xFFC9CDE8);
        String r = "Right Shift / Esc: close";
        g.drawString(this.font, r, this.width - 8 - this.font.width(r), h - 16, 0xFF7C84B0);
    }

    private void drawTooltip(GuiGraphics g, int mx, int my) {
        if (tipSetting != lastTip) {
            lastTip = tipSetting;
            tipSince = System.currentTimeMillis();
        }
        if (tipSetting == null || System.currentTimeMillis() - tipSince < 350) return;
        Feature.Setting s = tipSetting;
        List<String> lines = new ArrayList<>();
        lines.add(s.name);
        if (s.options != null) lines.add("Options: " + String.join(" / ", s.options));
        else if (s.bool) lines.add("Toggle. Default " + (s.def >= 0.5 ? "ON" : "OFF"));
        else lines.add("Range " + fmt(s.min) + " to " + fmt(s.max) + ", default " + fmt(s.def));
        lines.add(s.options != null ? "Right click: previous" : (s.bool ? "Click to flip" : "Right click: reset"));
        int w = 0;
        for (String l : lines) w = Math.max(w, this.font.width(l));
        int bx = Math.min(mx + 12, this.width - w - 14);
        int by = Math.min(my + 12, this.height - lines.size() * 11 - 12);
        Gfx.rrect(g, bx - 1, by - 1, bx + w + 11, by + lines.size() * 11 + 7, 4, Gfx.alpha(Theme.accent(), 0xA0));
        Gfx.rrect(g, bx, by, bx + w + 10, by + lines.size() * 11 + 6, 4, 0xF00A0C1E);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(this.font, lines.get(i), bx + 5, by + 4 + i * 11, i == 0 ? 0xFFFFFFFF : 0xFFB8BCD6);
        }
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    // ---------------------------------------------------------------- module windows

    private void drawWindows(GuiGraphics g, int mx, int my, float opacity) {
        for (int k = 0; k < order.size(); k++) {
            int wi = order.get(k);
            if (!windowVisible(wi)) continue;
            List<Feature> list = new ArrayList<>();
            int color;
            String title;
            if (wi == FAVWIN) {
                for (Feature f : Features.ALL) if (Features.isFav(f) && matches(f)) list.add(f);
                color = 0xFFFFC857;
                title = "Favorites";
            } else if (wi == RECWIN) {
                for (String id : CoconutClient.CONFIG.recent) {
                    Feature f = Features.get(id);
                    if (f != null && matches(f)) list.add(f);
                }
                color = 0xFF6CB6FF;
                title = "Recent";
            } else {
                for (Feature f : Features.in(CATS[wi])) if (matches(f)) list.add(f);
                color = CATS[wi].color;
                title = CATS[wi].label;
            }
            drawWindow(g, wi, title, color, list, mx, my, opacity);
        }
    }

    private void drawWindow(GuiGraphics g, int wi, String title, int color, List<Feature> list, int mx, int my, float opacity) {
        int px = (int) wx[wi];
        int py = (int) wy[wi] + (int) ((1 - openAmount()) * 16);
        int pw = WINW;
        double spd = Theme.num("Animation Speed", 0.3);
        int total = 0;
        int enabled = 0;
        for (Feature f : list) {
            if (f.isEnabled()) enabled++;
            float target = f.expanded ? 1f : 0f;
            f.anim += (target - f.anim) * (float) spd;
            if (Math.abs(target - f.anim) < 0.02f) f.anim = target;
        }
        total = list.size();
        int content = 0;
        for (Feature f : list) content += ROW + (int) ((vis(f).size() + 1) * SROW * f.anim);
        int maxBody = collapsed[wi] ? 0 : Math.max(0, Math.min(hmax() - HEADER, this.height - 28 - py - HEADER));
        int bodyH = Math.min(content, maxBody);
        float maxScroll = Math.max(0, content - bodyH);
        if (scroll[wi] > maxScroll) scroll[wi] = maxScroll;
        int bodyTop = py + HEADER;
        int bodyBot = bodyTop + bodyH;
        int r = Theme.radius();
        rect[wi] = new int[]{px, py, px + pw, bodyBot};

        Gfx.rrect(g, px - 1, py - 1, px + pw + 1, bodyBot + 1, r + 1, Gfx.alpha(color, 0x55));
        Gfx.rrect(g, px, py, px + pw, bodyBot, r, Gfx.alpha(0xFF0A0C1E, (int) (opacity * 255)));
        Gfx.rrect(g, px, py, px + pw, py + HEADER, r, Gfx.alpha(color, 0x66));
        g.fill(px + r, py + HEADER - 1, px + pw - r, py + HEADER, color);
        g.drawString(this.font, title, px + 7, py + 5, 0xFFFFFFFF);
        String cnt = enabled + "/" + total;
        g.drawString(this.font, cnt, px + pw - 7 - this.font.width(cnt), py + 5, 0xFFC9CDE8);

        final int fwi = wi;
        hits.add(new Hit(px, py, px + pw, py + HEADER, (btn, x, y) -> {
            if (btn == 0) {
                order.remove(Integer.valueOf(fwi));
                order.add(fwi);
                final double ox = x - wx[fwi];
                final double oy = y - wy[fwi];
                dragFn = (mx2, my2) -> {
                    wx[fwi] = (float) Math.max(0, Math.min(this.width - 40, mx2 - ox));
                    wy[fwi] = (float) Math.max(0, Math.min(this.height - 40, my2 - oy));
                };
            } else if (btn == 1) {
                collapsed[fwi] = !collapsed[fwi];
            }
        }));

        if (bodyH <= 0) return;
        g.enableScissor(px, bodyTop, px + pw, bodyBot);
        int y = bodyTop - (int) scroll[wi];
        int idx = 0;
        for (Feature f : list) {
            boolean over = mx >= px && mx < px + pw && my >= Math.max(y, bodyTop) && my < Math.min(y + ROW, bodyBot);
            if (over) hoverDesc = f.name + ": " + f.description;
            boolean on = f.isEnabled();
            float pos = list.size() <= 1 ? 0f : idx / (float) (list.size() - 1);
            int acc = Theme.accent(pos);
            f.glow += ((on ? 1f : 0f) - f.glow) * 0.25f;
            f.hover += ((over ? 1f : 0f) - f.hover) * 0.3f;
            int bg = Gfx.lerp(0x14FFFFFF, Gfx.alpha(acc, 0x78), f.glow);
            Gfx.rrect(g, px + 3, y + 1, px + pw - 3, y + ROW - 1, 3, bg);
            if (f.hover > 0.02f) Gfx.rrect(g, px + 3, y + 1, px + pw - 3, y + ROW - 1, 3, Gfx.alpha(0xFFFFFFFF, (int) (f.hover * 0x2A)));
            int bar = (int) (3 * f.glow + 0.5f);
            if (bar > 0) Gfx.rrect(g, px + 3, y + 3, px + 3 + bar, y + ROW - 3, 1, acc);
            g.drawString(this.font, f.name, px + 8 + bar, y + 4, Gfx.lerp(0xFFB8BCD6, 0xFFFFFFFF, f.glow));
            boolean fav = Features.isFav(f);
            g.drawString(this.font, "*", px + pw - 24, y + 4, fav ? 0xFFFFC857 : 0x40FFFFFF);
            if (!f.settings.isEmpty()) g.drawString(this.font, f.expanded ? "-" : "+", px + pw - 12, y + 4, 0xFFC9CDE8);
            final Feature ff = f;
            addHit(px + 3, y, px + pw - 3, y + ROW, bodyTop, bodyBot, (btn, x, yy) -> {
                if (btn == 0) ff.toggle();
                else if (btn == 1 && !ff.settings.isEmpty()) ff.expanded = !ff.expanded;
                else if (btn == 2) Features.toggleFav(ff);
            });
            addHit(px + pw - 28, y, px + pw - 18, y + ROW, bodyTop, bodyBot, (btn, x, yy) -> {
                if (btn == 0) Features.toggleFav(ff);
                else if (btn == 1 && !ff.settings.isEmpty()) ff.expanded = !ff.expanded;
            });
            y += ROW;

            int visible = (int) ((vis(f).size() + 1) * SROW * f.anim);
            if (visible > 0) {
                g.enableScissor(px, Math.max(bodyTop, y), px + pw, Math.min(bodyBot, y + visible));
                int sy = y;
                boolean active = f.anim >= 0.95f;
                for (Feature.Setting s : vis(f)) {
                    drawSetting(g, s, px + 5, sy, pw - 10, mx, my, bodyTop, bodyBot, active);
                    sy += SROW;
                }
                // reset row
                boolean ov = mx >= px + 5 && mx < px + pw - 5 && my >= Math.max(sy, bodyTop) && my < Math.min(sy + SROW - 1, bodyBot);
                Gfx.rrect(g, px + 5, sy, px + pw - 5, sy + SROW - 1, 3, ov ? 0x50FF6B81 : 0x28FF6B81);
                g.drawString(this.font, "Reset module", px + 9, sy + 2, 0xFFFFB3BE);
                if (active) {
                    addHit(px + 5, sy, px + pw - 5, sy + SROW - 1, bodyTop, bodyBot, (btn, x, yy) -> {
                        if (btn == 0) {
                            ff.resetSettings();
                            setStatus(ff.name + " settings reset");
                        }
                    });
                }
                g.disableScissor();
                y += visible;
            }
            idx++;
        }
        g.disableScissor();
    }

    /** Settings shown for a module: normal ones, plus the advanced ones in Expert Mode. */
    private static List<Feature.Setting> vis(Feature f) {
        boolean expert = Theme.num("Expert Mode", 0) >= 0.5;
        List<Feature.Setting> out = new ArrayList<>();
        for (Feature.Setting st : f.settings) if (!st.advanced) out.add(st);
        if (expert) for (Feature.Setting st : f.settings) if (st.advanced) out.add(st);
        return out;
    }

    private void drawSetting(GuiGraphics g, Feature.Setting s, int x, int y, int w, int mx, int my, int top, int bottom, boolean active) {
        boolean over = mx >= x && mx < x + w && my >= Math.max(y, top) && my < Math.min(y + SROW - 1, bottom);
        if (over) tipSetting = s;
        Gfx.rrect(g, x, y, x + w, y + SROW - 1, 3, over ? 0x30FFFFFF : 0x1CFFFFFF);
        if (s.options == null && !s.bool) {
            s.shown += (s.value - s.shown) * 0.3;
            double frac = (s.shown - s.min) / (s.max - s.min);
            int fill = (int) (w * Math.max(0, Math.min(1, frac)));
            if (fill > 0) Gfx.rrect(g, x, y, x + Math.max(fill, 4), y + SROW - 1, 3, Gfx.alpha(Theme.accent(0.3f), 0x90));
        }
        g.drawString(this.font, s.name, x + 3, y + 2, 0xFFE4E6F5);
        if (s.bool) {
            s.shown += (s.value - s.shown) * 0.3;
            Gfx.rrect(g, x + w - 24, y + 2, x + w - 4, y + 10, 4, Gfx.lerp(0x50FFFFFF, Theme.accent(0.3f), (float) s.shown));
            int kx = x + w - 23 + (int) (s.shown * 11);
            Gfx.rrect(g, kx, y + 3, kx + 7, y + 9, 3, 0xFFFFFFFF);
        } else {
            String val = s.display();
            g.drawString(this.font, val, x + w - 3 - this.font.width(val), y + 2, 0xFFFFFFFF);
        }

        if (!active) return;
        final int fx = x;
        final int fw = w;
        addHit(x, y, x + w, y + SROW - 1, top, bottom, (btn, mouseX, mouseY) -> {
            if (s.options != null) {
                if (btn == 1) s.lower();
                else s.raise();
            } else if (s.bool) {
                s.raise();
            } else if (btn == 0) {
                dragFn = (m, n) -> applySlider(s, m, fx, fw);
                applySlider(s, mouseX, fx, fw);
            } else if (btn == 1) {
                s.value = s.def;
            }
        });
    }

    // ---------------------------------------------------------------- panel helper

    private void panel(GuiGraphics g, int x, int y, int w, int h, String title, float opacity) {
        Gfx.rrect(g, x - 1, y - 1, x + w + 1, y + h + 1, Theme.radius() + 1, Gfx.alpha(Theme.accent(0.5f), 0x50));
        Gfx.rrect(g, x, y, x + w, y + h, Theme.radius(), Gfx.alpha(0xFF0A0C1E, (int) (opacity * 255)));
        g.drawString(this.font, title, x + 8, y + 6, 0xFFFFFFFF);
        g.fill(x + 6, y + 18, x + w - 6, y + 19, 0x30FFFFFF);
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, int mx, int my, Runnable r) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + 14;
        Gfx.rrect(g, x, y, x + w, y + 14, 4, over ? Gfx.alpha(Theme.accent(0.2f), 0xD0) : Gfx.alpha(Theme.accent(0.2f), 0x80));
        g.drawString(this.font, label, x + (w - this.font.width(label)) / 2, y + 3, 0xFFFFFFFF);
        hits.add(new Hit(x, y, x + w, y + 14, (b, m, n) -> {
            if (b == 0) r.run();
        }));
    }

    // ---------------------------------------------------------------- keybinds

    private void drawKeybinds(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        w = Math.min(w, 560);
        panel(g, x, y, w, h, "Keybind Manager", opacity);
        button(g, x + w - 84, y + 3, 76, "Unbind all", mx, my, () -> {
            for (Feature f : Features.ALL) {
                KeyMapping km = CoconutClient.KEYS.get(f);
                if (km != null) km.setKey(InputConstants.UNKNOWN);
            }
            KeyMapping.resetMapping();
            this.minecraft.options.save();
            setStatus("All module keys cleared");
        });
        int top = y + 22;
        int bottom = y + h - 4;
        List<Feature> list = new ArrayList<>();
        for (Feature f : Features.ALL) if (matches(f)) list.add(f);
        int rowH = 16;
        float max = Math.max(0, list.size() * rowH - (bottom - top));
        if (listScroll > max) listScroll = max;
        g.enableScissor(x, top, x + w, bottom);
        int ry = top - (int) listScroll;
        for (Feature f : list) {
            KeyMapping km = CoconutClient.KEYS.get(f);
            if (km != null && ry + rowH > top && ry < bottom) {
                boolean bind = binding == f;
                String label = bind ? "Press a key..." : (km.isUnbound() ? "None" : km.getTranslatedKeyMessage().getString());
                boolean conflict = false;
                if (!km.isUnbound()) {
                    for (Map.Entry<Feature, KeyMapping> en : CoconutClient.KEYS.entrySet()) {
                        if (en.getKey() != f && km.same(en.getValue())) conflict = true;
                    }
                }
                g.fill(x + 8, ry + 5, x + 12, ry + 9, f.category.color);
                g.drawString(this.font, f.name, x + 18, ry + 4, f.isEnabled() ? 0xFFFFFFFF : 0xFFB8BCD6);
                int bx = x + w - 140;
                boolean over = mx >= bx && mx < bx + 130 && my >= Math.max(ry, top) && my < Math.min(ry + rowH, bottom);
                int bg = bind ? Gfx.alpha(Theme.accent(), 0xC0) : (over ? 0x40FFFFFF : 0x20FFFFFF);
                Gfx.rrect(g, bx, ry + 1, bx + 130, ry + rowH - 1, 3, bg);
                g.drawString(this.font, label, bx + 6, ry + 4, conflict ? 0xFFFF6B81 : 0xFFFFFFFF);
                if (conflict) g.drawString(this.font, "conflict", bx - 44, ry + 4, 0xFFFF6B81);
                final Feature ff = f;
                addHit(bx, ry, bx + 130, ry + rowH, top, bottom, (btn, a, b2) -> {
                    if (btn == 0) pendingBind = ff;
                    else if (btn == 1) bindKey(ff, -1);
                });
            }
            ry += rowH;
        }
        g.disableScissor();
        hoverDesc = "Click a key box, then press the key you want. Right click clears it. Esc cancels.";
    }

    // ---------------------------------------------------------------- block picker

    private static final String[] ORES = {"coal_ore", "deepslate_coal_ore", "iron_ore", "deepslate_iron_ore", "copper_ore",
            "deepslate_copper_ore", "gold_ore", "deepslate_gold_ore", "redstone_ore", "deepslate_redstone_ore", "lapis_ore",
            "deepslate_lapis_ore", "diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
            "nether_quartz_ore", "nether_gold_ore", "ancient_debris"};
    private static final String[] VALUABLES = {"diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
            "ancient_debris", "spawner", "beacon", "diamond_block", "emerald_block", "netherite_block", "enchanting_table"};
    private static final String[] STORAGE = {"chest", "trapped_chest", "barrel", "ender_chest", "shulker_box", "hopper"};

    private void setBlocks(String[] names) {
        List<String> l = CoconutClient.CONFIG.blockEsp;
        l.clear();
        for (String n : names) l.add("minecraft:" + n);
        BlockEsp.refresh();
    }

    private void ensureBlocks() {
        if (allBlocks == null) {
            allBlocks = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) {
                String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
                if (id.equals("air") || id.equals("cave_air") || id.equals("void_air")) continue;
                allBlocks.add(b);
            }
            allBlocks.sort(Comparator.comparing((Block b) -> b.getName().getString()));
        }
        if (!query.equals(shownQuery)) {
            shownQuery = query;
            shownBlocks = new ArrayList<>();
            for (Block b : allBlocks) {
                if (query.isEmpty() || b.getName().getString().toLowerCase().contains(query)
                        || BuiltInRegistries.BLOCK.getKey(b).getPath().contains(query)) shownBlocks.add(b);
            }
            listScroll = 0;
        }
    }

    private void drawBlocks(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        ensureBlocks();
        w = Math.min(w, 560);
        List<String> sel = CoconutClient.CONFIG.blockEsp;
        Set<String> selSet = new HashSet<>(sel);
        panel(g, x, y, w, h, "Block ESP: " + sel.size() + " picked, " + shownBlocks.size() + " shown", opacity);

        Feature mod = Features.get("blockesp");
        if (mod != null) {
            button(g, x + w - 112, y + 3, 104, mod.isEnabled() ? "ESP is ON" : "Turn ESP on", mx, my, mod::toggle);
        }
        String[] names = {"Ores", "Valuables", "Storage", "Clear", "Add shown"};
        int bx = x + 8;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            button(g, bx, y + 24, 70, names[i], mx, my, () -> {
                switch (k) {
                    case 0 -> setBlocks(ORES);
                    case 1 -> setBlocks(VALUABLES);
                    case 2 -> setBlocks(STORAGE);
                    case 3 -> setBlocks(new String[0]);
                    default -> {
                        int added = 0;
                        for (Block b : shownBlocks) {
                            String id = BuiltInRegistries.BLOCK.getKey(b).toString();
                            if (!sel.contains(id) && added < 300) {
                                sel.add(id);
                                added++;
                            }
                        }
                        BlockEsp.refresh();
                    }
                }
            });
            bx += 74;
        }

        int top = y + 44;
        int bottom = y + h - 4;
        int rowH = 15;
        float max = Math.max(0, shownBlocks.size() * rowH - (bottom - top));
        if (listScroll > max) listScroll = max;
        int first = Math.max(0, (int) (listScroll / rowH));
        int last = Math.min(shownBlocks.size(), first + (bottom - top) / rowH + 2);
        g.enableScissor(x, top, x + w, bottom);
        for (int i = first; i < last; i++) {
            Block b = shownBlocks.get(i);
            String id = BuiltInRegistries.BLOCK.getKey(b).toString();
            boolean on = selSet.contains(id);
            int ry = top + i * rowH - (int) listScroll;
            boolean over = mx >= x + 6 && mx < x + w - 6 && my >= Math.max(ry, top) && my < Math.min(ry + rowH, bottom);
            Gfx.rrect(g, x + 6, ry, x + w - 6, ry + rowH - 1, 3, on ? Gfx.alpha(Theme.accent(i % 20 / 20f), 0x55) : (over ? 0x30FFFFFF : 0x10FFFFFF));
            Gfx.rrect(g, x + 11, ry + 3, x + 20, ry + 12, 2, on ? Theme.accent(0.3f) : 0x40FFFFFF);
            if (on) g.fill(x + 13, ry + 7, x + 18, ry + 8, 0xFFFFFFFF);
            g.drawString(this.font, b.getName().getString(), x + 26, ry + 3, on ? 0xFFFFFFFF : 0xFFC9CDE8);
            String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
            g.drawString(this.font, path, x + w - 12 - this.font.width(path), ry + 3, 0xFF6F7599);
            addHit(x + 6, ry, x + w - 6, ry + rowH, top, bottom, (btn, a, c) -> {
                if (!sel.remove(id)) sel.add(id);
                BlockEsp.refresh();
            });
        }
        g.disableScissor();
        hoverDesc = "Type in the search box to find any block. Click blocks to add or remove them. Turn ESP on with the button.";
    }

    // ---------------------------------------------------------------- themes

    private void preset(String name, int theme, int[] a, int[] b) {
        Feature gui = Features.get("clickgui");
        if (gui == null) return;
        gui.s("Theme").set(theme);
        gui.s("Accent R").set(a[0]);
        gui.s("Accent G").set(a[1]);
        gui.s("Accent B").set(a[2]);
        gui.s("Accent 2 R").set(b[0]);
        gui.s("Accent 2 G").set(b[1]);
        gui.s("Accent 2 B").set(b[2]);
        setStatus("Theme: " + name);
    }

    private void drawThemes(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        Feature gui = Features.get("clickgui");
        if (gui == null) return;
        w = Math.min(w, 420);
        panel(g, x, y, w, h, "Theme Editor", opacity);

        // live gradient preview
        int pw = w - 16;
        for (int i = 0; i < pw; i += 2) {
            g.fill(x + 8 + i, y + 24, x + 8 + i + 2, y + 38, Theme.accent(i / (float) pw));
        }

        // presets
        String[] names = {"Cosmos", "Nebula", "Aurora", "Solar", "Mono"};
        int[][][] cols = {
                {{123, 92, 255}, {255, 111, 181}}, {{200, 80, 255}, {80, 200, 255}},
                {{60, 220, 160}, {80, 160, 255}}, {{255, 160, 60}, {255, 80, 80}}, {{230, 230, 240}, {130, 130, 150}}};
        int[] themes = {0, 1, 2, 3, 0};
        int bx = x + 8;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            button(g, bx, y + 44, 58, names[i], mx, my, () -> preset(names[k], themes[k], cols[k][0], cols[k][1]));
            bx += 62;
        }
        button(g, x + w - 140, y + 62, 64, "Copy code", mx, my, () -> {
            String code = (int) gui.s("Accent R").value + "," + (int) gui.s("Accent G").value + "," + (int) gui.s("Accent B").value + ";"
                    + (int) gui.s("Accent 2 R").value + "," + (int) gui.s("Accent 2 G").value + "," + (int) gui.s("Accent 2 B").value;
            this.minecraft.keyboardHandler.setClipboard(code);
            setStatus("Theme code copied: " + code);
        });
        button(g, x + w - 72, y + 62, 64, "Paste code", mx, my, () -> {
            try {
                String[] parts = this.minecraft.keyboardHandler.getClipboard().trim().split(";");
                String[] a = parts[0].split(",");
                String[] b = parts[1].split(",");
                String[] names1 = {"Accent R", "Accent G", "Accent B"};
                String[] names2 = {"Accent 2 R", "Accent 2 G", "Accent 2 B"};
                for (int i = 0; i < 3; i++) {
                    gui.s(names1[i]).set(Integer.parseInt(a[i].trim()));
                    gui.s(names2[i]).set(Integer.parseInt(b[i].trim()));
                }
                setStatus("Theme code applied");
            } catch (Exception e) {
                setStatus("Clipboard does not hold a theme code");
            }
        });

        int top = y + 80;
        int bottom = y + h - 4;
        List<Feature.Setting> tl = vis(gui);
        float max = Math.max(0, tl.size() * SROW - (bottom - top));
        if (listScroll > max) listScroll = max;
        g.enableScissor(x, top, x + w, bottom);
        int sy = top - (int) listScroll;
        for (Feature.Setting s : tl) {
            drawSetting(g, s, x + 8, sy, w - 16, mx, my, top, bottom, true);
            sy += SROW;
        }
        g.disableScissor();
    }

    // ---------------------------------------------------------------- HUD editor

    private void drawHudEditor(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.drawString(this.font, "Drag a widget to move it. Right click turns it on or off. Grey = off.", x, y - 2, 0xFFC9CDE8);
        Gfx.rrect(g, x, y + 10, x + w, y + h, 4, 0x30FFFFFF);
        g.fill(x, y + 10, x + w, y + 11, 0x50FFFFFF);
        for (Feature f : Features.ALL) {
            int[] box = f.hudBox();
            if (box == null) continue;
            final Feature ff = f;
            int px = (int) f.s("X").value;
            int py = (int) f.s("Y").value;
            boolean on = f.isEnabled();
            int col = on ? Theme.accent(0.4f) : 0xFF8A8FA8;
            Gfx.rrect(g, px - 1, py - 1, px + box[0] + 1, py + box[1] + 1, 4, Gfx.alpha(col, 0xB0));
            Gfx.rrect(g, px, py, px + box[0], py + box[1], 4, Gfx.alpha(0xFF0A0C1E, 0xD0));
            g.drawString(this.font, f.name, px + 4, py + 3, on ? 0xFFFFFFFF : 0xFFB8BCD6);
            hits.add(new Hit(px, py, px + box[0], py + box[1], (btn, mx2, my2) -> {
                if (btn == 0) {
                    final double ox = mx2 - ff.s("X").value;
                    final double oy = my2 - ff.s("Y").value;
                    dragFn = (m, n) -> {
                        ff.s("X").set(m - ox);
                        ff.s("Y").set(n - oy);
                    };
                } else if (btn == 1) {
                    ff.toggle();
                }
            }));
        }
        hoverDesc = "HUD editor: positions are saved when you close the menu.";
    }

    // ---------------------------------------------------------------- stats

    private void drawStats(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        w = Math.min(w, 560);
        panel(g, x, y, w, h, "Statistics (stored on this computer only)", opacity);
        int on = 0;
        for (Feature f : Features.ALL) if (f.isEnabled()) on++;
        String[][] cards = {
                {"Total playtime", Stats.time(Stats.get("playTicks"))},
                {"This session", Stats.time(Stats.sessionTicks)},
                {"Sessions", String.valueOf((int) Stats.get("sessions"))},
                {"Modules on now", on + " / " + Features.ALL.size()}};
        int cwid = (w - 16 - 3 * 6) / 4;
        for (int i = 0; i < 4; i++) {
            int cx = x + 8 + i * (cwid + 6);
            Gfx.rrect(g, cx, y + 24, cx + cwid, y + 58, 5, 0x24FFFFFF);
            g.drawString(this.font, cards[i][0], cx + 6, y + 29, 0xFFB8BCD6);
            g.drawString(this.font, cards[i][1], cx + 6, y + 42, Theme.accent(i / 4f));
        }
        button(g, x + w - 100, y + 3, 92, "Reset usage", mx, my, () -> {
            Stats.clearUsage();
            setStatus("Module usage cleared");
        });

        g.drawString(this.font, "Most used modules", x + 8, y + 66, 0xFFFFFFFF);
        List<Map.Entry<String, Double>> usage = new ArrayList<>();
        for (Map.Entry<String, Double> en : Stats.all().entrySet()) {
            if (en.getKey().startsWith("usage.") && en.getValue() > 0) usage.add(en);
        }
        usage.sort(Comparator.comparingDouble((Map.Entry<String, Double> e) -> e.getValue()).reversed());
        int top = y + 80;
        int bottom = y + h - 4;
        float max = Math.max(0, usage.size() * 16 - (bottom - top));
        if (listScroll > max) listScroll = max;
        double best = usage.isEmpty() ? 1 : usage.get(0).getValue();
        g.enableScissor(x, top, x + w, bottom);
        int ry = top - (int) listScroll;
        int i = 0;
        for (Map.Entry<String, Double> en : usage) {
            String id = en.getKey().substring(6);
            Feature f = Features.get(id);
            String name = f != null ? f.name : id;
            int bw = w - 190;
            Gfx.rrect(g, x + 110, ry + 3, x + 110 + bw, ry + 11, 3, 0x20FFFFFF);
            int fill = (int) (bw * (en.getValue() / best));
            Gfx.rrect(g, x + 110, ry + 3, x + 110 + Math.max(4, fill), ry + 11, 3, Theme.accent(i / 10f));
            g.drawString(this.font, name, x + 8, ry + 3, 0xFFE4E6F5);
            String tm = Stats.time(en.getValue());
            g.drawString(this.font, tm, x + w - 8 - this.font.width(tm), ry + 3, 0xFFB8BCD6);
            ry += 16;
            i++;
        }
        g.disableScissor();
        if (usage.isEmpty()) g.drawString(this.font, "Turn some modules on and your usage will show up here.", x + 8, top + 4, 0xFF7C84B0);
    }

    // ---------------------------------------------------------------- notifications

    private void drawNotifs(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        w = Math.min(w, 480);
        panel(g, x, y, w, h, "Notification Center (" + Notifications.HISTORY.size() + ")", opacity);
        button(g, x + w - 64, y + 3, 56, "Clear", mx, my, Notifications.HISTORY::clear);
        int top = y + 22;
        int bottom = y + h - 4;
        float max = Math.max(0, Notifications.HISTORY.size() * 24 - (bottom - top));
        if (listScroll > max) listScroll = max;
        g.enableScissor(x, top, x + w, bottom);
        int ry = top - (int) listScroll;
        long now = System.currentTimeMillis();
        for (Notifications.Note n : Notifications.HISTORY) {
            if (ry + 22 > top && ry < bottom) {
                Gfx.rrect(g, x + 8, ry, x + w - 8, ry + 22, 4, 0x1CFFFFFF);
                Gfx.rrect(g, x + 8, ry, x + 11, ry + 22, 2, n.color());
                g.drawString(this.font, n.title(), x + 17, ry + 3, 0xFFFFFFFF);
                g.drawString(this.font, n.msg(), x + 17, ry + 13, 0xFFB8BCD6);
                String ago = Stats.time((now - n.time()) / 50.0) + " ago";
                g.drawString(this.font, ago, x + w - 14 - this.font.width(ago), ry + 8, 0xFF7C84B0);
            }
            ry += 24;
        }
        g.disableScissor();
        if (Notifications.HISTORY.isEmpty()) g.drawString(this.font, "Nothing yet. Toggle a module or run a scanner.", x + 8, top + 4, 0xFF7C84B0);
    }

    // ---------------------------------------------------------------- library: profiles, waypoints, macros

    private void drawLibrary(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float opacity) {
        int lw = 240;
        panel(g, x, y, lw, h, "Profiles", opacity);
        int ry = y + 24;
        for (int i = 1; i <= 5; i++) {
            final int n = i;
            boolean exists = Features.profileExists(n);
            Gfx.rrect(g, x + 8, ry, x + lw - 8, ry + 30, 5, profile == n ? Gfx.alpha(Theme.accent(n / 5f), 0x70) : 0x1CFFFFFF);
            g.drawString(this.font, "Profile " + n, x + 16, ry + 5, 0xFFFFFFFF);
            g.drawString(this.font, exists ? "saved" : "empty", x + 16, ry + 17, exists ? 0xFF3DDC97 : 0xFF7C84B0);
            hits.add(new Hit(x + 8, ry, x + lw - 8, ry + 30, (b, a, c) -> profile = n));
            button(g, x + lw - 100, ry + 8, 44, "Save", mx, my, () -> {
                profile = n;
                setStatus(Features.saveProfile(n) ? "Saved profile " + n : "Could not save profile " + n);
            });
            button(g, x + lw - 52, ry + 8, 40, "Load", mx, my, () -> {
                profile = n;
                setStatus(Features.loadProfile(n) ? "Loaded profile " + n : "Profile " + n + " is empty");
            });
            ry += 34;
        }
        g.drawString(this.font, "A profile stores every module, setting and key.", x + 8, ry + 2, 0xFF7C84B0);
        button(g, x + 8, ry + 16, 108, "Export to clipboard", mx, my, () -> {
            this.minecraft.keyboardHandler.setClipboard(Features.exportCode());
            setStatus("Setup copied. Paste it to a friend, they use Import.");
        });
        button(g, x + 122, ry + 16, 110, "Import clipboard", mx, my, () -> {
            boolean ok = Features.importCode(this.minecraft.keyboardHandler.getClipboard());
            setStatus(ok ? "Imported setup" : "Clipboard does not hold a Coconut setup");
        });

        int rx = x + lw + 8;
        int rw = Math.min(w - lw - 8, 420);
        int wpH = h - 4 * 20 - 52;
        panel(g, rx, y, rw, wpH, "Waypoints (" + CoconutClient.CONFIG.waypoints.size() + ")", opacity);
        button(g, rx + rw - 100, y + 3, 92, "Add here", mx, my, () -> {
            if (this.minecraft.player != null && this.minecraft.level != null) Waypoints.addHere(this.minecraft);
        });
        int top = y + 22;
        int bottom = y + wpH - 4;
        List<ModConfig.Waypoint> wps = CoconutClient.CONFIG.waypoints;
        float max = Math.max(0, wps.size() * 18 - (bottom - top));
        if (wpScroll > max) wpScroll = max;
        g.enableScissor(rx, top, rx + rw, bottom);
        int wy2 = top - (int) wpScroll;
        for (int i = 0; i < wps.size(); i++) {
            ModConfig.Waypoint wp = wps.get(i);
            if (wy2 + 16 > top && wy2 < bottom) {
                Gfx.rrect(g, rx + 8, wy2, rx + rw - 8, wy2 + 16, 3, 0x1CFFFFFF);
                g.drawString(this.font, wp.name + "  " + wp.x + " " + wp.y + " " + wp.z, rx + 14, wy2 + 4, 0xFFE4E6F5);
                final int idx = i;
                int dx = rx + rw - 40;
                boolean over = mx >= dx && mx < dx + 28 && my >= Math.max(wy2, top) && my < Math.min(wy2 + 16, bottom);
                Gfx.rrect(g, dx, wy2 + 2, dx + 28, wy2 + 14, 3, over ? 0xA0FF6B81 : 0x50FF6B81);
                g.drawString(this.font, "Del", dx + 6, wy2 + 4, 0xFFFFFFFF);
                addHit(dx, wy2, dx + 28, wy2 + 16, top, bottom, (b, a, c) -> {
                    if (idx < wps.size()) wps.remove(idx);
                });
            }
            wy2 += 18;
        }
        g.disableScissor();

        int my2 = y + wpH + 8;
        int mh = h - wpH - 8;
        panel(g, rx, my2, rw, mh, "Macros (keys are set in the Keybinds tab, Macro 1-4)", opacity);
        for (int i = 0; i < 4; i++) {
            EditBox b = macroBoxes[i];
            b.visible = true;
            b.setPosition(rx + 34, my2 + 24 + i * 20);
            b.setWidth(rw - 44);
            g.drawString(this.font, "M" + (i + 1), rx + 10, my2 + 28 + i * 20, 0xFFB8BCD6);
        }
    }
}

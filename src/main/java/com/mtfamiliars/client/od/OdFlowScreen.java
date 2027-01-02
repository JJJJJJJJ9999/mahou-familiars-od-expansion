package com.mtfamiliars.client.od;

import com.mtfamiliars.od.OdProtocol;
import com.mtfamiliars.network.Network;
import com.mtfamiliars.client.Keybinds;
import com.mtfamiliars.od.LeakMode;
import com.mtfamiliars.od.OdAllocation;
import com.mtfamiliars.od.OdPart;
import com.mtfamiliars.od.OdStats;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Od Flow section: a body diagram with one slider per body part. Each slider moves on its own; the split is
 * only saved while the total is 100% or less. Open with U or the "Od" button in the inventory.
 */
public class OdFlowScreen extends Screen {
    private static final int W = 330;
    private static final int H = 262;
    private static final int GOLD = 0xFFC9A44C;
    private static final int TEXT = 0xFFE9DDF7;
    private static final int MUTED = 0xFF9C8DB0;
    private static final int ROW_X = 150;
    private static final int ROW_Y = 30;
    private static final int ROW_H = 30;

    private int left;
    private int top;
    private OdAllocation local = OdClient.alloc;
    private OdAllocation lastSent = OdClient.alloc;
    private int seenVersion = -1;
    private final Map<OdPart, PartSlider> sliders = new EnumMap<>(OdPart.class);
    private final Map<OdPart, int[]> bodyBoxes = new EnumMap<>(OdPart.class);
    private Button flowButton;
    private Button modeButton;
    private Button filmButton;
    private net.minecraft.client.gui.components.EditBox limitBox;
    private int limitLabelW;

    public OdFlowScreen() {
        super(Component.translatable("gui.mahou_familiars.od_flow"));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        seenVersion = OdClient.version;
        sliders.clear();
        for (OdPart part : OdPart.values()) {
            int y = top + ROW_Y + part.ordinal() * ROW_H + 11;
            PartSlider s = new PartSlider(left + ROW_X, y, W - ROW_X - 10, part);
            sliders.put(part, s);
            addRenderableWidget(s);
        }
        // presets
        String[] names = {"balanced", "head", "torso", "arms", "legs"};
        int pw = (W - 20 - 4 * 4) / 5;
        for (int i = 0; i < names.length; i++) {
            final String n = names[i];
            addRenderableWidget(Button.builder(Component.translatable("gui.mahou_familiars.preset." + n), b -> applyPreset(n))
                    .bounds(left + 10 + i * (pw + 4), top + H - 52, pw, 20).build());
        }
        int invW = 80;
        int flowW = 100;
        int modeW = W - 20 - 8 - invW - flowW;
        addRenderableWidget(Button.builder(Component.translatable("gui.mahou_familiars.back_to_inventory"), b -> openInventory())
                .bounds(left + 10, top + H - 28, invW, 20).build());
        flowButton = addRenderableWidget(Button.builder(flowLabel(), b -> OdClient.toggleFlow())
                .bounds(left + 14 + invW, top + H - 28, flowW, 20).build());
        modeButton = addRenderableWidget(Button.builder(modeLabel(), b -> cycleMode())
                .bounds(left + 18 + invW + flowW, top + H - 28, modeW, 20).build());
        // Bare-fist block-breaking craters (saved on the server)
        addRenderableWidget(Button.builder(craterLabel(), b -> {
            OdClient.fistCraters = !OdClient.fistCraters;
            b.setMessage(craterLabel());
            boolean on = OdClient.fistCraters;
            Network.sendOdToServer(OdProtocol.build(OdProtocol.C_FIST_CRATERS, buf -> buf.writeBoolean(on)));
        }).bounds(left + 10, top + H - 100, 104, 20).build());
        // Landing craters from long falls (saved on the server)
        addRenderableWidget(Button.builder(fallCraterLabel(), b -> {
            OdClient.fallCraters = !OdClient.fallCraters;
            b.setMessage(fallCraterLabel());
            boolean on = OdClient.fallCraters;
            Network.sendOdToServer(OdProtocol.build(OdProtocol.C_FALL_CRATERS, buf -> buf.writeBoolean(on)));
        }).bounds(left + 118, top + H - 100, 104, 20).build());
        // How many Mahou Tsukai blood circles are drawn at once, nearest first (your own game only)
        int circleX = left + 228 + font.width(Component.translatable("gui.mahou_familiars.circle_limit")) + 4;
        net.minecraft.client.gui.components.EditBox circleBox = new net.minecraft.client.gui.components.EditBox(font,
                circleX, top + H - 100, Math.max(24, left + W - 10 - circleX), 20, Component.translatable("gui.mahou_familiars.circle_limit"));
        circleBox.setMaxLength(4);
        circleBox.setFilter(v -> v.isEmpty() || v.chars().allMatch(Character::isDigit));
        circleBox.setHint(Component.translatable("gui.mahou_familiars.esp_all").withStyle(ChatFormatting.GRAY));
        circleBox.setValue(OdClientSettings.circleCap > 0 ? Integer.toString(OdClientSettings.circleCap) : "");
        circleBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.mahou_familiars.circle_limit_tip")));
        circleBox.setResponder(v -> {
            OdClientSettings.circleCap = v.isEmpty() ? 0 : Math.max(0, Integer.parseInt(v));
            OdClientSettings.save();
        });
        addRenderableWidget(circleBox);

        // Od Leak display options (your own game only)
        int ry = top + H - 76;
        Component limitLabel = Component.translatable("gui.mahou_familiars.esp_limit");
        limitLabelW = font.width(limitLabel) + 6;
        limitBox = new net.minecraft.client.gui.components.EditBox(font, left + 10 + limitLabelW, ry, 44, 20, limitLabel);
        limitBox.setMaxLength(4);
        limitBox.setFilter(v -> v.isEmpty() || v.chars().allMatch(Character::isDigit));
        limitBox.setHint(Component.translatable("gui.mahou_familiars.esp_all").withStyle(ChatFormatting.GRAY));
        limitBox.setValue(OdClientSettings.espCap > 0 ? Integer.toString(OdClientSettings.espCap) : "");
        limitBox.setResponder(v -> {
            OdClientSettings.espCap = v.isEmpty() ? 0 : Math.max(0, Integer.parseInt(v));
            OdClientSettings.save();
        });
        addRenderableWidget(limitBox);
        addRenderableWidget(Button.builder(Component.translatable("gui.mahou_familiars.esp_all"), b -> limitBox.setValue(""))
                .bounds(left + 14 + limitLabelW + 44, ry, 36, 20).build());
        filmButton = addRenderableWidget(Button.builder(filmLabel(), b -> {
            OdClientSettings.film = !OdClientSettings.film;
            OdClientSettings.save();
            b.setMessage(filmLabel());
        }).bounds(left + W - 10 - 84, ry, 84, 20).build());
        // Od Leak sensing range (your own game only): up to what your max mahou allows
        int rangeX = left + 164 + font.width(Component.translatable("gui.mahou_familiars.esp_range")) + 4;
        net.minecraft.client.gui.components.EditBox rangeBox = new net.minecraft.client.gui.components.EditBox(font,
                rangeX, ry, Math.max(24, left + W - 10 - 84 - 4 - rangeX), 20, Component.translatable("gui.mahou_familiars.esp_range"));
        rangeBox.setMaxLength(3);
        rangeBox.setFilter(v -> v.isEmpty() || v.chars().allMatch(Character::isDigit));
        rangeBox.setHint(Component.translatable("gui.mahou_familiars.esp_range_max").withStyle(ChatFormatting.GRAY));
        rangeBox.setValue(OdClientSettings.espRange > 0 ? Integer.toString(OdClientSettings.espRange) : "");
        rangeBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.mahou_familiars.esp_range_tip",
                (int) com.mtfamiliars.od.OdStats.espRange(OdClient.maxMahou))));
        rangeBox.setResponder(v -> {
            OdClientSettings.espRange = v.isEmpty() ? 0 : Math.max(0, Integer.parseInt(v));
            OdClientSettings.save();
        });
        addRenderableWidget(rangeBox);
        addRenderableWidget(Button.builder(Component.translatable("gui.mahou_familiars.aura_colour"),
                b -> Minecraft.getInstance().setScreen(new OdColourScreen(this))).bounds(left + 10, top + 144, 96, 14).build());
        layoutBody();
    }

    private void layoutBody() {
        int cx = left + 62;
        int y0 = top + 36;
        bodyBoxes.put(OdPart.HEAD, new int[]{cx - 11, y0, cx + 11, y0 + 22});
        bodyBoxes.put(OdPart.TORSO, new int[]{cx - 13, y0 + 25, cx + 13, y0 + 63});
        bodyBoxes.put(OdPart.ARMS, new int[]{cx - 24, y0 + 25, cx + 24, y0 + 61}); // drawn as two arms
        bodyBoxes.put(OdPart.LEGS, new int[]{cx - 13, y0 + 66, cx + 13, y0 + 106}); // drawn as two legs
    }

    private Component flowLabel() {
        return Component.translatable(OdClient.flow ? "gui.mahou_familiars.od_flow_on" : "gui.mahou_familiars.od_flow_off");
    }

    private static Component craterLabel() {
        return Component.translatable(OdClient.fistCraters ? "gui.mahou_familiars.fist_craters_on" : "gui.mahou_familiars.fist_craters_off");
    }

    private static Component fallCraterLabel() {
        return Component.translatable(OdClient.fallCraters ? "gui.mahou_familiars.fall_craters_on" : "gui.mahou_familiars.fall_craters_off");
    }

    private static Component filmLabel() {
        return Component.translatable(OdClientSettings.film ? "gui.mahou_familiars.film_on" : "gui.mahou_familiars.film_off");
    }

    private Component modeLabel() {
        return Component.translatable(OdClient.mode.langKey());
    }

    private void cycleMode() {
        LeakMode next = LeakMode.byId((OdClient.mode.ordinal() + 1) % LeakMode.values().length);
        OdClient.sendMode(next);
    }

    private void applyPreset(String name) {
        local = name.equals("balanced") ? OdAllocation.BALANCED : OdAllocation.focus(partByKey(name));
        syncSliders();
    }

    private static OdPart partByKey(String key) {
        for (OdPart p : OdPart.values()) if (p.key.equals(key)) return p;
        return OdPart.HEAD;
    }

    private void openInventory() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new InventoryScreen(mc.player));
    }

    private void onSliderMoved(OdPart part, int value) {
        local = local.with(part, value); // only this part changes
    }

    private void syncSliders() {
        for (PartSlider s : sliders.values()) s.showValue(local.get(s.part));
    }

    @Override
    public void tick() {
        super.tick();
        boolean mouseDown = Minecraft.getInstance().mouseHandler.isLeftPressed();
        // Send the new split once the slider is let go (no packet spam while dragging).
        // A split over 100% is never sent / saved.
        if (!local.equals(lastSent) && !mouseDown && local.valid()) {
            lastSent = local;
            OdClient.sendAllocation(local);
        }
        if (seenVersion != OdClient.version) {
            seenVersion = OdClient.version;
            if (local.equals(lastSent) && !mouseDown && local.valid()) {
                local = OdClient.alloc;
                lastSent = local;
                syncSliders();
            }
            flowButton.setMessage(flowLabel());
            modeButton.setMessage(modeLabel());
        }
    }

    // ------------------------------------------------------------------ rendering (cheap: fills + text only)

    // 1.21.1: Screen#render draws the background first. A plain dim fill instead of the menu blur keeps FPS up.
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x88000000);
        drawPanel(g, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawTooltip(g, mouseX, mouseY);
    }

    private void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, GOLD);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, 0xFF3A2352);
        g.fill(left, top, left + W, top + H, 0xF0160D22);
        g.fill(left, top, left + W, top + 20, 0xFF24153A);
        g.fill(left, top + 20, left + W, top + 21, GOLD);
        g.drawString(font, title, left + 8, top + 6, TEXT, false);
        Component state = flowLabel();
        g.drawString(font, state, left + W - 8 - font.width(state), top + 6, OdClient.flow ? 0xFFD49BFF : MUTED, false);

        g.drawString(font, Component.translatable("gui.mahou_familiars.esp_limit"), left + 10, top + H - 70, MUTED, false);
        g.drawString(font, Component.translatable("gui.mahou_familiars.circle_limit"), left + 228, top + H - 94, MUTED, false);
        g.drawString(font, Component.translatable("gui.mahou_familiars.esp_range"), left + 164, top + H - 70, MUTED, false);

        // current aura colour swatch, next to its button
        g.fill(left + 109, top + 144, left + 125, top + 158, GOLD);
        g.fill(left + 110, top + 145, left + 124, top + 157, 0xFF000000 | OdClient.colour);

        // body diagram
        OdPart hovered = hoveredPart(mouseX, mouseY);
        for (OdPart part : OdPart.values()) drawPart(g, part, part == hovered);

        // leader lines from each body part to its row, like the sketch
        for (OdPart part : OdPart.values()) {
            int[] b = bodyBoxes.get(part);
            int fromX = Math.max(b[2], bodyBoxes.get(OdPart.ARMS)[2]);
            int fromY = (b[1] + b[3]) / 2;
            int rowY = top + ROW_Y + part.ordinal() * ROW_H + 4;
            int elbowX = left + 118 + part.ordinal() * 4;
            int c = part == hovered ? GOLD : 0xFF6B5A86;
            g.hLine(fromX + 1, elbowX, fromY, c);
            g.vLine(elbowX, Math.min(fromY, rowY), Math.max(fromY, rowY), c);
            g.hLine(elbowX, left + ROW_X - 3, rowY, c);
        }

        // row labels
        for (OdPart part : OdPart.values()) {
            int y = top + ROW_Y + part.ordinal() * ROW_H;
            g.drawString(font, Component.translatable(part.langKey()).withStyle(ChatFormatting.BOLD), left + ROW_X, y, TEXT, false);
            String pct = local.get(part) + "%";
            g.drawString(font, pct, left + W - 10 - font.width(pct), y, 0xFFD49BFF, false);
        }

        // running total: red and unsaved above 100%
        int total = local.total();
        Component tot = Component.translatable(total > 100 ? "gui.mahou_familiars.od_total_over" : "gui.mahou_familiars.od_total", total);
        g.drawString(font, tot, left + ROW_X, top + ROW_Y + 4 * ROW_H, total > 100 ? 0xFFFF5555 : MUTED, false);

        // how much of the 20,000 max mahou cap is unlocked
        double power = new OdStats(OdClient.maxMahou, local, OdClient.mode == com.mtfamiliars.od.LeakMode.LEAK).progress() * 100.0;
        Component info = Component.translatable("gui.mahou_familiars.od_power", OdClient.maxMahou, String.format(Locale.ROOT, "%.0f", power));
        g.drawString(font, info, left + (W - font.width(info)) / 2, top + 6, MUTED, false);
    }

    private void drawPart(GuiGraphics g, OdPart part, boolean hovered) {
        int[] b = bodyBoxes.get(part);
        int fill = partColour(local.get(part));
        int edge = hovered ? GOLD : 0xFF8B6FB0;
        switch (part) {
            case ARMS -> {
                box(g, b[0], b[1], b[0] + 9, b[3], fill, edge);
                box(g, b[2] - 9, b[1], b[2], b[3], fill, edge);
            }
            case LEGS -> {
                box(g, b[0], b[1], b[0] + 12, b[3], fill, edge);
                box(g, b[2] - 12, b[1], b[2], b[3], fill, edge);
            }
            default -> box(g, b[0], b[1], b[2], b[3], fill, edge);
        }
    }

    private static void box(GuiGraphics g, int x0, int y0, int x1, int y1, int fill, int edge) {
        g.fill(x0, y0, x1, y1, edge);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
    }

    /** Dark when empty, bright violet when most Od flows through the part. */
    private static int partColour(int pct) {
        float t = Math.min(1f, pct / 70f);
        int r = (int) (0x2A + (0xB8 - 0x2A) * t);
        int gg = (int) (0x20 + (0x72 - 0x20) * t);
        int bb = (int) (0x36 + (0xFF - 0x36) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | bb;
    }

    private OdPart hoveredPart(int mx, int my) {
        for (OdPart part : OdPart.values()) {
            int rowY = top + ROW_Y + part.ordinal() * ROW_H;
            if (mx >= left + ROW_X && mx < left + W - 8 && my >= rowY && my < rowY + 10) return part;
        }
        for (OdPart part : new OdPart[]{OdPart.HEAD, OdPart.LEGS, OdPart.TORSO, OdPart.ARMS}) {
            int[] b = bodyBoxes.get(part);
            if (mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) return part;
        }
        return null;
    }

    private void drawTooltip(GuiGraphics g, int mouseX, int mouseY) {
        OdPart part = hoveredPart(mouseX, mouseY);
        if (part == null) return;
        g.renderComponentTooltip(font, effectLines(part), mouseX, mouseY);
    }

    private List<Component> effectLines(OdPart part) {
        OdStats now = new OdStats(OdClient.maxMahou, local, OdClient.mode == com.mtfamiliars.od.LeakMode.LEAK);
        OdStats full = new OdStats(OdClient.maxMahou, OdAllocation.focusAll(part), OdClient.mode == com.mtfamiliars.od.LeakMode.LEAK);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(part.langKey()).append(" (" + local.get(part) + "%)").withStyle(ChatFormatting.LIGHT_PURPLE));
        switch (part) {
            case ARMS -> {
                line(lines, "attack_damage", now.attackDamage(), full.attackDamage(), "");
                line(lines, "mining_speed", now.breakSpeed(), full.breakSpeed(), "x");
                line(lines, "knockback", now.knockback(), full.knockback(), "");
                line(lines, "attack_speed", now.attackSpeed(), full.attackSpeed(), "/s");
                line(lines, "crater", now.craterSize(), full.craterSize(), " b");
            }
            case LEGS -> {
                line(lines, "jump", now.jumpHeight(), full.jumpHeight(), " b");
                line(lines, "safe_fall", now.safeFall(), full.safeFall(), " b");
                line(lines, "fall_damage", now.fallMultiplier(), full.fallMultiplier(), "x");
                line(lines, "walk_speed", now.moveSpeed() * 43.17, full.moveSpeed() * 43.17, " b/s");
                line(lines, "swim_speed", now.swimSpeed(), full.swimSpeed(), "x");
                line(lines, "step", now.stepHeight(), full.stepHeight(), " b");
            }
            case TORSO -> {
                line(lines, "max_health", now.maxHealth(), full.maxHealth(), "");
                line(lines, "armor", now.armor(), full.armor(), "");
            }
            case HEAD -> {
                line(lines, "poison_resist", now.poisonResist() * 100, full.poisonResist() * 100, "%");
                line(lines, "frost_resist", now.frostResist() * 100, full.frostResist() * 100, "%");
                line(lines, "ailment_resist", now.ailmentResist() * 100, full.ailmentResist() * 100, "%");
                line(lines, "hunger", now.hungerReduction() * 100, full.hungerReduction() * 100, "%");
                line(lines, "regen", now.healthRegen(), full.healthRegen(), " HP/s");
                line(lines, "od_regen", now.mahouRegen(), full.mahouRegen(), "/s");
            }
        }
        lines.add(Component.translatable("gui.mahou_familiars.od_full_hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static void line(List<Component> lines, String key, double now, double full, String unit) {
        lines.add(Component.translatable("gui.mahou_familiars.od_stat." + key,
                        String.format(Locale.ROOT, "%.1f%s", now, unit), String.format(Locale.ROOT, "%.1f%s", full, unit))
                .withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (Keybinds.OD_SCREEN.matches(keyCode, scanCode) && (limitBox == null || !limitBox.isFocused())) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        // Don't lose a change made right before closing.
        if (!local.equals(lastSent) && local.valid()) OdClient.sendAllocation(local);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** One body part's slider. Moving it rebalances the others through the screen. */
    private final class PartSlider extends AbstractSliderButton {
        final OdPart part;

        PartSlider(int x, int y, int w, OdPart part) {
            super(x, y, w, 16, Component.empty(), local.get(part) / 100.0);
            this.part = part;
            updateMessage();
        }

        void showValue(int pct) {
            this.value = pct / 100.0;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal((int) Math.round(value * 100) + "%"));
        }

        @Override
        protected void applyValue() {
            onSliderMoved(part, (int) Math.round(value * 100));
        }
    }
}

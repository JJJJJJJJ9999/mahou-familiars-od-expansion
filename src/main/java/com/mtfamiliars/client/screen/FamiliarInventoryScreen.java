package com.mtfamiliars.client.screen;

import com.mtfamiliars.client.ClientFamiliarData;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The familiar inventory: up to 15 parchment slots (6 + 1 per 3000 max mahou), plus "Movement" and
 * "Attack Logic" buttons that apply to every familiar currently on the field.
 */
public class FamiliarInventoryScreen extends FamiliarScreenBase {
    private enum Page { MAIN, MOVEMENT, ATTACK }

    private static final int COLS = 5;
    private static final int ROWS = 3;
    private static final int SLOT = 28;

    private Page page = Page.MAIN;

    public FamiliarInventoryScreen() {
        super(Component.translatable("gui.mahou_familiars.inventory"));
    }

    private int gridX() {
        return left + (PANEL_W - COLS * SLOT) / 2;
    }

    private int gridY() {
        return top + 40;
    }

    private void setPage(Page p) {
        page = p;
        rebuildWidgets();
    }

    @Override
    protected void buildWidgets() {
        int y = top + 150;
        switch (page) {
            case MAIN -> {
                button(Component.translatable("gui.mahou_familiars.movement"), left + 10, y, 106, b -> setPage(Page.MOVEMENT));
                button(Component.translatable("gui.mahou_familiars.attack_logic"), left + 120, y, 106, b -> setPage(Page.ATTACK));

                Button summonAll = button(Component.translatable("gui.mahou_familiars.summon_all"), left + 10, y + 24, 106,
                        b -> send(FamiliarAction.SUMMON_ALL, null));
                summonAll.active = ClientFamiliarData.restingCount() > 0;
                Button dismissAll = button(Component.translatable("gui.mahou_familiars.dismiss_all"), left + 120, y + 24, 106,
                        b -> send(FamiliarAction.DISMISS_ALL, null));
                dismissAll.active = ClientFamiliarData.onFieldCount() > 0;

                long fallen = ClientFamiliarData.fallenCount();
                long cost = fallen * ClientFamiliarData.reviveCost;
                Button reviveAll = button(Component.translatable("gui.mahou_familiars.revive_all", cost), left + 10, y + 48, 216,
                        b -> send(FamiliarAction.REVIVE_ALL, null));
                reviveAll.active = fallen > 0;
                int mahou = ClientFamiliarData.mahou;
                reviveAll.setTooltip(Tooltip.create(Component.translatable("gui.mahou_familiars.revive_all.tooltip",
                        fallen, ClientFamiliarData.reviveCost,
                        mahou >= 0 ? Component.literal(String.valueOf(mahou)) : Component.translatable("gui.mahou_familiars.unknown"))));
            }
            case MOVEMENT -> {
                button(Component.translatable("gui.mahou_familiars.movement.call_back"), left + 10, y, 70, b -> send(FamiliarAction.CALL_BACK, null));
                button(Component.translatable("gui.mahou_familiars.movement.follow"), left + 83, y, 70, b -> send(FamiliarAction.FOLLOW, null));
                button(Component.translatable("gui.mahou_familiars.movement.stay"), left + 156, y, 70, b -> send(FamiliarAction.STAY, null));
                button(Component.translatable("gui.mahou_familiars.back"), left + (PANEL_W - 100) / 2, y + 28, 100, b -> setPage(Page.MAIN));
            }
            case ATTACK -> {
                button(Component.translatable("gui.mahou_familiars.attack.neutral"), left + 10, y, 70, b -> send(FamiliarAction.NEUTRAL, null));
                button(Component.translatable("gui.mahou_familiars.attack.defensive"), left + 83, y, 70, b -> send(FamiliarAction.DEFENSIVE, null));
                button(Component.translatable("gui.mahou_familiars.attack.aggressive"), left + 156, y, 70, b -> send(FamiliarAction.AGGRESSIVE, null));
                button(Component.translatable("gui.mahou_familiars.back"), left + (PANEL_W - 100) / 2, y + 28, 100, b -> setPage(Page.MAIN));
            }
        }
    }

    @Override
    protected void drawForeground(GuiGraphics g, int mouseX, int mouseY) {
        centered(g, title, top + 6, GOLD);

        List<FamiliarEntry> entries = ClientFamiliarData.entries;
        int cap = ClientFamiliarData.capacity;
        int used = entries.size() + ClientFamiliarData.pending;
        Component slots = Component.translatable("gui.mahou_familiars.slots", used, cap);
        Component field = Component.translatable("gui.mahou_familiars.on_field", ClientFamiliarData.onFieldCount());
        g.drawString(font, slots, left + 10, top + 27, TEXT, false);
        g.drawString(font, field, left + PANEL_W - 10 - font.width(field), top + 27, TEXT, false);

        int hovered = slotAt(mouseX, mouseY);
        for (int i = 0; i < COLS * ROWS; i++) {
            int x = gridX() + (i % COLS) * SLOT;
            int y = gridY() + (i / COLS) * SLOT;
            drawSlot(g, i, x, y, i == hovered);
        }

        centered(g, Component.translatable("gui.mahou_familiars.inventory.hint"), top + 132, MUTED);
        if (page != Page.MAIN) {
            centered(g, Component.translatable("gui.mahou_familiars.applies_to_all"), top + 140, GOLD);
        }

        if (hovered >= 0 && hovered < entries.size()) {
            g.renderComponentTooltip(font, tooltip(entries.get(hovered)), mouseX, mouseY);
        } else if (hovered >= cap) {
            g.renderComponentTooltip(font, List.of(Component.translatable("gui.mahou_familiars.slot_locked").withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (hovered >= entries.size() && hovered < used) {
            ClientFamiliarData.PendingBind pb = pendingAt(hovered);
            List<Component> lines = new ArrayList<>();
            if (pb != null) {
                lines.add(Component.literal(pb.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
                if (!pb.type().isEmpty()) lines.add(Component.translatable("entity." + pb.type().replace(':', '.')).withStyle(ChatFormatting.DARK_GRAY));
            }
            lines.add(Component.translatable("gui.mahou_familiars.slot_reserved").withStyle(ChatFormatting.GRAY));
            if (pb != null) {
                lines.add(pb.entity().equals(armedCancel)
                        ? Component.translatable("gui.mahou_familiars.pending_confirm").withStyle(ChatFormatting.RED)
                        : Component.translatable("gui.mahou_familiars.pending_cancel").withStyle(ChatFormatting.GOLD));
            }
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void drawSlot(GuiGraphics g, int index, int x, int y, boolean hovered) {
        List<FamiliarEntry> entries = ClientFamiliarData.entries;
        int cap = ClientFamiliarData.capacity;
        int s = SLOT - 2;
        if (index >= cap) {
            g.fill(x, y, x + s, y + s, 0xFF0B0712);
            g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0xFF120B1C);
            g.drawString(font, "x", x + (s - font.width("x")) / 2, y + 9, 0xFF3D3050, false);
            return;
        }
        g.fill(x, y, x + s, y + s, 0xFF6B4C8F);
        g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0xFF22162F);
        if (index < entries.size()) {
            FamiliarEntry e = entries.get(index);
            g.renderItem(new ItemStack(ModItems.FAMILIAR_PARCHMENT.get()), x + 5, y + 5);
            ItemStack egg = eggFor(e);
            if (!egg.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x + 13, y + 13, 100);
                g.pose().scale(0.5f, 0.5f, 1f);
                g.renderItem(egg, 0, 0);
                g.pose().popPose();
            }
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            if (e.dead()) g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x55AA1020); // fallen: red tint
            if (e.onField()) g.fill(x + s - 5, y + 2, x + s - 2, y + 5, e.dead() ? 0xFF77CCFF : 0xFF55FF77);
            g.pose().popPose();
        } else if (index < entries.size() + ClientFamiliarData.pending) {
            ClientFamiliarData.PendingBind pb = pendingAt(index);
            ItemStack egg = pb == null ? ItemStack.EMPTY : EntityType.byString(pb.type()).map(SpawnEggItem::byId)
                    .map(egg2 -> new ItemStack(egg2)).orElse(ItemStack.EMPTY);
            if (!egg.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x + 5, y + 5, 0);
                g.renderItem(egg, 0, 0);
                g.pose().popPose();
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);
                g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x66000000); // not yours yet: dimmed
                g.drawString(font, "...", x + (s - font.width("...")) / 2, y + s - 9, 0xFFFFFFFF, false);
                g.pose().popPose();
            } else {
                g.drawString(font, "...", x + (s - font.width("...")) / 2, y + 8, MUTED, false);
            }
            if (pb != null && pb.entity().equals(armedCancel)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 305);
                g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x66CC2020);
                g.pose().popPose();
            }
        }
        if (hovered) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 310);
            g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x40FFFFFF);
            g.pose().popPose();
        }
    }

    static ItemStack eggFor(FamiliarEntry e) {
        return EntityType.byString(e.entityType())
                .map(SpawnEggItem::byId)
                .map(egg -> new ItemStack(egg))
                .orElse(ItemStack.EMPTY);
    }

    static List<Component> tooltip(FamiliarEntry e) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(e.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("entity." + e.entityType().replace(':', '.')).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(status(e));
        lines.add(levelLine(e));
        Component hp = health(e);
        if (hp != null) lines.add(hp);
        lines.add(Component.translatable("gui.mahou_familiars.current_movement", Component.translatable(e.movementMode().translationKey())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.mahou_familiars.current_attack", Component.translatable(e.attackMode().translationKey())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.mahou_familiars.click_to_open").withStyle(ChatFormatting.GOLD));
        return lines;
    }

    static Component status(FamiliarEntry e) {
        if (e.dead()) {
            return e.onField()
                    ? Component.translatable("gui.mahou_familiars.status.ghost", ClientFamiliarData.reviveCost).withStyle(ChatFormatting.AQUA)
                    : Component.translatable("gui.mahou_familiars.status.fallen").withStyle(ChatFormatting.RED);
        }
        return Component.translatable(e.onField() ? "gui.mahou_familiars.status.on_field" : "gui.mahou_familiars.status.resting")
                .withStyle(e.onField() ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    static Component levelLine(FamiliarEntry e) {
        int level = Math.max(1, e.level());
        if (level >= com.mtfamiliars.familiar.FamiliarLevels.MAX_LEVEL) {
            return Component.translatable("gui.mahou_familiars.level_max", level).withStyle(ChatFormatting.GOLD);
        }
        return Component.translatable("gui.mahou_familiars.level", level, e.xp(),
                com.mtfamiliars.familiar.FamiliarLevels.xpToNext(level)).withStyle(ChatFormatting.YELLOW);
    }

    @org.jetbrains.annotations.Nullable
    static Component health(FamiliarEntry e) {
        if (e.dead() || e.maxHealth() <= 0) return null;
        float hp = e.health() > 0 ? Math.min(e.health(), e.maxHealth()) : e.maxHealth();
        return Component.translatable("gui.mahou_familiars.health", String.format("%.1f", hp), String.format("%.1f", e.maxHealth()))
                .withStyle(ChatFormatting.RED);
    }

    /** The familiarised creature (not yet defeated) shown in this "..." slot, if the server has said which. */
    @org.jetbrains.annotations.Nullable
    private static ClientFamiliarData.PendingBind pendingAt(int index) {
        int i = index - ClientFamiliarData.entries.size();
        List<ClientFamiliarData.PendingBind> list = ClientFamiliarData.pendingList;
        return i >= 0 && i < list.size() ? list.get(i) : null;
    }

    /** First click on a pending slot arms its cancel; a second click on the same slot cancels the binding. */
    @org.jetbrains.annotations.Nullable
    private java.util.UUID armedCancel;

    private int slotAt(double mx, double my) {
        int gx = gridX();
        int gy = gridY();
        if (mx < gx || my < gy) return -1;
        int col = (int) ((mx - gx) / SLOT);
        int row = (int) ((my - gy) / SLOT);
        if (col >= COLS || row >= ROWS) return -1;
        if ((mx - gx) % SLOT >= SLOT - 2 || (my - gy) % SLOT >= SLOT - 2) return -1;
        return row * COLS + col;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int idx = slotAt(mouseX, mouseY);
            List<FamiliarEntry> entries = ClientFamiliarData.entries;
            if (idx >= 0 && idx < entries.size()) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                minecraft.setScreen(new FamiliarControlScreen(entries.get(idx).id()));
                return true;
            }
            ClientFamiliarData.PendingBind pb = idx >= 0 ? pendingAt(idx) : null;
            if (pb != null) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                if (pb.entity().equals(armedCancel)) {
                    armedCancel = null;
                    java.util.UUID id = pb.entity();
                    com.mtfamiliars.network.Network.sendOdToServer(com.mtfamiliars.od.OdProtocol.build(
                            com.mtfamiliars.od.OdProtocol.C_CANCEL_PENDING, buf -> buf.writeUUID(id)));
                } else {
                    armedCancel = pb.entity();
                }
                return true;
            }
            armedCancel = null;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}

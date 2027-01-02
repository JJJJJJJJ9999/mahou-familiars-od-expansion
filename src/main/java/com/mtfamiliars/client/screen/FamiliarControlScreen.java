package com.mtfamiliars.client.screen;

import com.mtfamiliars.client.ClientFamiliarData;
import com.mtfamiliars.familiar.AttackMode;
import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.familiar.FamiliarEntry;
import com.mtfamiliars.familiar.MovementMode;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * Control panel of a single familiar (opened by left-clicking its parchment).
 * Main page: Summon/Dismiss, Movement, Attack Logic, Familiar Magic, Release, Back to Familiars.
 */
public class FamiliarControlScreen extends FamiliarScreenBase {
    private enum Page { MAIN, MOVEMENT, ATTACK, MAGIC }

    private final UUID id;
    private Page page = Page.MAIN;
    private boolean confirmRelease;

    public FamiliarControlScreen(UUID id) {
        super(Component.translatable("gui.mahou_familiars.control_panel"));
        this.id = id;
    }

    private void setPage(Page p) {
        page = p;
        confirmRelease = false;
        rebuildWidgets();
    }

    private void backToInventory() {
        minecraft.setScreen(new FamiliarInventoryScreen());
    }

    @Override
    public void tick() {
        super.tick();
        if (ClientFamiliarData.find(id) == null) backToInventory(); // released / gone
    }

    private static MutableComponent label(String key, boolean selected) {
        MutableComponent c = Component.translatable(key);
        return selected ? Component.literal("▶ ").append(c).withStyle(ChatFormatting.GREEN) : c;
    }

    @Override
    protected void buildWidgets() {
        FamiliarEntry e = ClientFamiliarData.find(id);
        int x = left + 18;
        int w = PANEL_W - 36;
        int half = (w - 4) / 2;
        int y = top + 82;
        int step = 24;

        if (e == null) {
            button(Component.translatable("gui.mahou_familiars.back_to_inventory"), x, y, w, b -> backToInventory());
            return;
        }

        switch (page) {
            case MAIN -> {
                button(Component.translatable(e.onField() ? "gui.mahou_familiars.dismiss"
                                : e.dead() ? "gui.mahou_familiars.summon_ghost" : "gui.mahou_familiars.summon"), x, y, w,
                        b -> send(e.onField() ? FamiliarAction.DISMISS : FamiliarAction.SUMMON, id));
                button(Component.translatable("gui.mahou_familiars.movement"), x, y + step, half, b -> setPage(Page.MOVEMENT));
                button(Component.translatable("gui.mahou_familiars.attack_logic"), x + half + 4, y + step, half, b -> setPage(Page.ATTACK));
                button(Component.translatable("gui.mahou_familiars.familiar_magic"), x, y + step * 2, w, b -> setPage(Page.MAGIC));
                Button release = button(Component.translatable(confirmRelease ? "gui.mahou_familiars.release_confirm" : "gui.mahou_familiars.release")
                                .withStyle(confirmRelease ? ChatFormatting.RED : ChatFormatting.WHITE), x, y + step * 3, half, b -> {
                            if (confirmRelease) {
                                send(FamiliarAction.RELEASE, id);
                                backToInventory();
                            } else {
                                confirmRelease = true;
                                rebuildWidgets();
                            }
                        });
                release.active = true;
                button(Component.translatable("gui.mahou_familiars.back_to_inventory"), x + half + 4, y + step * 3, half, b -> backToInventory());
            }
            case MOVEMENT -> {
                Button callBack = button(label("gui.mahou_familiars.movement.call_back", false), x, y, w, b -> send(FamiliarAction.CALL_BACK, id));
                callBack.active = e.onField();
                button(label("gui.mahou_familiars.movement.follow", e.movementMode() == MovementMode.FOLLOW), x, y + step, w, b -> send(FamiliarAction.FOLLOW, id));
                button(label("gui.mahou_familiars.movement.stay", e.movementMode() == MovementMode.STAY), x, y + step * 2, w, b -> send(FamiliarAction.STAY, id));
                button(Component.translatable("gui.mahou_familiars.back"), x, y + step * 3, w, b -> setPage(Page.MAIN));
            }
            case ATTACK -> {
                button(label("gui.mahou_familiars.attack.neutral", e.attackMode() == AttackMode.NEUTRAL), x, y, w, b -> send(FamiliarAction.NEUTRAL, id));
                button(label("gui.mahou_familiars.attack.defensive", e.attackMode() == AttackMode.DEFENSIVE), x, y + step, w, b -> send(FamiliarAction.DEFENSIVE, id));
                button(label("gui.mahou_familiars.attack.aggressive", e.attackMode() == AttackMode.AGGRESSIVE), x, y + step * 2, w, b -> send(FamiliarAction.AGGRESSIVE, id));
                button(Component.translatable("gui.mahou_familiars.back"), x, y + step * 3, w, b -> setPage(Page.MAIN));
            }
            case MAGIC -> {
                Button experience = button(Component.translatable("gui.mahou_familiars.magic.experience"), x, y, w, b -> {
                    send(FamiliarAction.EXPERIENCE, id);
                    onClose();
                });
                experience.active = e.onField() && !e.dead();
                button(Component.translatable("gui.mahou_familiars.back"), x, y + step * 3, w, b -> setPage(Page.MAIN));
            }
        }
    }

    @Override
    protected void drawForeground(GuiGraphics g, int mouseX, int mouseY) {
        centered(g, title, top + 6, GOLD);
        FamiliarEntry e = ClientFamiliarData.find(id);
        if (e == null) return;

        int x = left + 18;
        g.fill(x, top + 28, x + 26, top + 54, 0xFF6B4C8F);
        g.fill(x + 1, top + 29, x + 25, top + 53, 0xFF22162F);
        g.renderItem(new ItemStack(ModItems.FAMILIAR_PARCHMENT.get()), x + 5, top + 33);
        ItemStack egg = FamiliarInventoryScreen.eggFor(e);
        if (!egg.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(x + 13, top + 41, 100);
            g.pose().scale(0.5f, 0.5f, 1f);
            g.renderItem(egg, 0, 0);
            g.pose().popPose();
        }

        int tx = x + 34;
        g.drawString(font, Component.literal(e.name()).withStyle(ChatFormatting.LIGHT_PURPLE), tx, top + 28, TEXT, false);
        g.drawString(font, Component.translatable("entity." + e.entityType().replace(':', '.')), tx, top + 39, MUTED, false);
        g.drawString(font, FamiliarInventoryScreen.status(e), tx, top + 50, TEXT, false);
        Component hp = FamiliarInventoryScreen.health(e);
        if (hp != null) {
            g.drawString(font, hp, left + PANEL_W - 18 - font.width(hp), top + 28, TEXT, false);
        }
        Component lvl = FamiliarInventoryScreen.levelLine(e);
        g.drawString(font, lvl, left + PANEL_W - 18 - font.width(lvl), top + 39, TEXT, false);

        Component modes = Component.translatable("gui.mahou_familiars.current_movement", Component.translatable(e.movementMode().translationKey()))
                .append("   ")
                .append(Component.translatable("gui.mahou_familiars.current_attack", Component.translatable(e.attackMode().translationKey())));
        centered(g, modes, top + 64, TEXT);

        Component pageTitle = switch (page) {
            case MAIN -> null;
            case MOVEMENT -> Component.translatable("gui.mahou_familiars.movement");
            case ATTACK -> Component.translatable("gui.mahou_familiars.attack_logic");
            case MAGIC -> Component.translatable("gui.mahou_familiars.familiar_magic");
        };
        if (pageTitle != null) centered(g, pageTitle, top + 74, GOLD);

        if (page == Page.ATTACK) {
            centered(g, Component.translatable("gui.mahou_familiars.attack.hint." + e.attackMode().name().toLowerCase()), top + 82 + 24 * 3 + 26, MUTED);
        } else if (page == Page.MAGIC && e.dead()) {
            centered(g, Component.translatable("gui.mahou_familiars.magic.needs_alive"), top + 82 + 24 * 2 + 4, MUTED);
        } else if (page == Page.MAGIC && !e.onField()) {
            centered(g, Component.translatable("gui.mahou_familiars.magic.needs_field"), top + 82 + 24 * 2 + 4, MUTED);
        }
    }
}

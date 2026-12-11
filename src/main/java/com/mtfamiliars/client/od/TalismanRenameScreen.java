package com.mtfamiliars.client.od;

import com.mtfamiliars.od.OdProtocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Sneak + right-click an Od Talisman: rename it for free. */
public class TalismanRenameScreen extends Screen {
    private final InteractionHand hand;
    private EditBox box;

    public TalismanRenameScreen(InteractionHand hand) {
        super(Component.translatable("gui.mahou_familiars.rename_talisman"));
        this.hand = hand;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int cy = height / 2;
        box = new EditBox(font, cx - 100, cy - 10, 200, 20, title);
        box.setMaxLength(OdProtocol.MAX_NAME);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) box.setValue(stack.getHoverName().getString());
        }
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> done()).bounds(cx - 100, cy + 16, 98, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(cx + 2, cy + 16, 98, 20).build());
    }

    private void done() {
        OdClient.sendRename(hand, box.getValue());
        onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) { // Enter
            done();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, height / 2 - 26, 0xFFE9DDF7);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

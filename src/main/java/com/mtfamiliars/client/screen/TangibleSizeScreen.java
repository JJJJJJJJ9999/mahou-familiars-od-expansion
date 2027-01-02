package com.mtfamiliars.client.screen;

import com.mtfamiliars.network.Network;
import com.mtfamiliars.od.OdProtocol;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Size of a Mahou Tsukai Tangible Boundary (opened by crouching and right-clicking its circle). */
public class TangibleSizeScreen extends Screen {
    private final BlockPos pos;
    private final int min, max;
    private int radius;
    private int sent;

    public TangibleSizeScreen(BlockPos pos, int radius, int min, int max) {
        super(Component.translatable("gui.mahou_familiars.tangible_size"));
        this.pos = pos;
        this.min = min;
        this.max = Math.max(min + 1, max);
        this.radius = sent = radius;
    }

    private int valueRadius(double v) {
        return min + (int) Math.round(v * (max - min));
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        addRenderableWidget(new AbstractSliderButton(cx - 100, cy - 10, 200, 20, Component.empty(), (radius - min) / (double) (max - min)) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                int w = valueRadius(value) * 2 + 1;
                setMessage(Component.translatable("gui.mahou_familiars.tangible_size_value", w, w, w));
            }

            @Override
            protected void applyValue() {
                radius = valueRadius(value);
            }
        });
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(cx - 50, cy + 20, 100, 20).build());
    }

    @Override
    public void onClose() {
        if (radius != sent) {
            sent = radius;
            int r = radius;
            Network.sendOdToServer(OdProtocol.build(OdProtocol.C_TANGIBLE_SIZE, buf -> {
                buf.writeLong(pos.asLong());
                buf.writeVarInt(r);
            }));
        }
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, height / 2 - 40, 0xE0B0FF);
        g.drawCenteredString(font, Component.translatable("gui.mahou_familiars.tangible_size_hint"), width / 2, height / 2 - 26, 0xAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

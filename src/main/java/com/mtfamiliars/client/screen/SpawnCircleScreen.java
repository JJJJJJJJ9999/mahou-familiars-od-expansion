package com.mtfamiliars.client.screen;

import com.mtfamiliars.block.SpawnCircleBlockEntity;
import com.mtfamiliars.network.Network;
import com.mtfamiliars.od.OdProtocol;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Spawn circle control: how many creatures per second it brings to its chunk, from 0 to 3. */
public class SpawnCircleScreen extends Screen {
    private final BlockPos pos;
    private float rate;
    private float sent;

    public SpawnCircleScreen(BlockPos pos, float rate) {
        super(Component.translatable("gui.mahou_familiars.spawn_circle"));
        this.pos = pos;
        this.rate = rate;
        this.sent = rate;
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        addRenderableWidget(new AbstractSliderButton(cx - 100, cy - 10, 200, 20, Component.empty(), rate / SpawnCircleBlockEntity.MAX_RATE) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.translatable("gui.mahou_familiars.spawn_rate", String.format("%.2f", valueRate(value))));
            }

            @Override
            protected void applyValue() {
                rate = valueRate(value);
            }

            @Override
            public void onRelease(double mouseX, double mouseY) {
                super.onRelease(mouseX, mouseY);
                send();
            }
        });
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(cx - 50, cy + 20, 100, 20).build());
    }

    /** Slider position to spawns per second, in steps of 0.05. */
    private static float valueRate(double v) {
        return Math.round(v * SpawnCircleBlockEntity.MAX_RATE * 20.0) / 20f;
    }

    private void send() {
        if (rate == sent) return;
        sent = rate;
        float r = rate;
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SPAWN_RATE, buf -> {
            buf.writeLong(pos.asLong());
            buf.writeFloat(r);
        }));
    }

    @Override
    public void onClose() {
        send();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, height / 2 - 40, 0x7CFC7C);
        g.drawCenteredString(font, Component.translatable("gui.mahou_familiars.spawn_hint"), width / 2, height / 2 - 26, 0xAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

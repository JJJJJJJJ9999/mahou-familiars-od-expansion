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

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** Spawn circle control: creatures per second (0 to 3) and the size of its area (width and height). */
public class SpawnCircleScreen extends Screen {
    private final BlockPos pos;
    private float rate;
    private int half;
    private int tall;
    private float sentRate;
    private int sentHalf, sentHeight;

    public SpawnCircleScreen(BlockPos pos, float rate, int halfWidth, int height) {
        super(Component.translatable("gui.mahou_familiars.spawn_circle"));
        this.pos = pos;
        this.rate = sentRate = rate;
        this.half = sentHalf = halfWidth;
        this.tall = sentHeight = height;
    }

    private void slider(int x, int y, double start, DoubleFunction<Component> label, DoubleConsumer apply) {
        addRenderableWidget(new AbstractSliderButton(x, y, 200, 20, Component.empty(), start) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(label.apply(value));
            }

            @Override
            protected void applyValue() {
                apply.accept(value);
            }

            @Override
            public void onRelease(double mouseX, double mouseY) {
                super.onRelease(mouseX, mouseY);
                send();
            }
        });
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        slider(cx - 100, cy - 34, rate / SpawnCircleBlockEntity.MAX_RATE,
                v -> Component.translatable("gui.mahou_familiars.spawn_rate", String.format("%.2f", valueRate(v))),
                v -> rate = valueRate(v));
        int hRange = SpawnCircleBlockEntity.MAX_HALF - SpawnCircleBlockEntity.MIN_HALF;
        slider(cx - 100, cy - 10, (half - SpawnCircleBlockEntity.MIN_HALF) / (double) hRange,
                v -> {
                    int w = valueHalf(v) * 2;
                    return Component.translatable("gui.mahou_familiars.spawn_width", w, w);
                },
                v -> half = valueHalf(v));
        int tRange = SpawnCircleBlockEntity.MAX_HEIGHT - SpawnCircleBlockEntity.MIN_HEIGHT;
        slider(cx - 100, cy + 14, (tall - SpawnCircleBlockEntity.MIN_HEIGHT) / (double) tRange,
                v -> Component.translatable("gui.mahou_familiars.spawn_height", valueHeight(v)),
                v -> tall = valueHeight(v));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(cx - 50, cy + 42, 100, 20).build());
    }

    /** Slider position to spawns per second, in steps of 0.05. */
    private static float valueRate(double v) {
        return Math.round(v * SpawnCircleBlockEntity.MAX_RATE * 20.0) / 20f;
    }

    private static int valueHalf(double v) {
        return SpawnCircleBlockEntity.MIN_HALF + (int) Math.round(v * (SpawnCircleBlockEntity.MAX_HALF - SpawnCircleBlockEntity.MIN_HALF));
    }

    private static int valueHeight(double v) {
        return SpawnCircleBlockEntity.MIN_HEIGHT + (int) Math.round(v * (SpawnCircleBlockEntity.MAX_HEIGHT - SpawnCircleBlockEntity.MIN_HEIGHT));
    }

    private void send() {
        if (rate == sentRate && half == sentHalf && tall == sentHeight) return;
        sentRate = rate;
        sentHalf = half;
        sentHeight = tall;
        float r = rate;
        int hw = half, h = tall;
        Network.sendOdToServer(OdProtocol.build(OdProtocol.C_SPAWN_RATE, buf -> {
            buf.writeLong(pos.asLong());
            buf.writeFloat(r);
            buf.writeVarInt(hw);
            buf.writeVarInt(h);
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
        g.drawCenteredString(font, title, width / 2, height / 2 - 64, 0x7CFC7C);
        g.drawCenteredString(font, Component.translatable("gui.mahou_familiars.spawn_hint"), width / 2, height / 2 - 50, 0xAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

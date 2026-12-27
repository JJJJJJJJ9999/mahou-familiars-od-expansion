package com.mtfamiliars.block;

import com.mtfamiliars.compat.SpawnCircles;
import com.mtfamiliars.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/** Spawn circle state: its caster and how many spawns per second it brings to its chunk (0 to 3). */
public class SpawnCircleBlockEntity extends BlockEntity {
    public static final float MAX_RATE = 3.0f;
    public static final float DEFAULT_RATE = 1.0f;

    /** Area: half its width (20 = 40x40 blocks) and how many blocks tall (centred on the circle's level). */
    public static final int MIN_HALF = 4, MAX_HALF = 48, DEFAULT_HALF = SpawnCircles.HALF_WIDTH;
    public static final int MIN_HEIGHT = 1, MAX_HEIGHT = 16, DEFAULT_HEIGHT = 3;

    private UUID owner;
    private float rate = DEFAULT_RATE;
    private double progress;
    private int halfWidth = DEFAULT_HALF;
    private int height = DEFAULT_HEIGHT;
    /** Spots reachable from the circle without crossing walls or fences; rebuilt every few seconds. */
    public SpawnCircles.Reach reach;

    public SpawnCircleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.SPAWN_CIRCLE_ENTITY.get(), pos, state);
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
        setChanged();
    }

    public float rate() {
        return rate;
    }

    public int halfWidth() {
        return halfWidth;
    }

    public int height() {
        return height;
    }

    public void setSize(int half, int h) {
        halfWidth = Math.max(MIN_HALF, Math.min(MAX_HALF, half));
        height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, h));
        reach = null;
        setChanged();
    }

    public void setRate(float r) {
        rate = Math.max(0f, Math.min(MAX_RATE, Math.round(r * 20f) / 20f));
        setChanged();
    }

    /** Its caster (or anyone, if it has none), and operators in creative. */
    public boolean canControl(ServerPlayer p) {
        return owner == null || owner.equals(p.getUUID()) || (p.isCreative() && p.hasPermissions(2));
    }

    /** Mahou taken from the caster for every creature the circle spawns. */
    public static final int MAHOU_PER_SPAWN = 2;

    void serverTick() {
        if (!(level instanceof ServerLevel sl) || rate <= 0f) return;
        progress += rate / 20.0;
        int due = (int) progress;
        if (due <= 0) return;
        progress -= due;
        // The circle runs on its caster's mahou: it rests while they're offline or out of mahou.
        ServerPlayer caster = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (owner != null && caster == null) return;
        for (int i = 0; i < due; i++) {
            if (caster != null && !caster.getAbilities().instabuild) {
                int stored = com.mtfamiliars.compat.MahouCompat.getStoredMahou(caster); // -1: unknown
                if (stored >= 0 && stored < MAHOU_PER_SPAWN) return;
            }
            if (SpawnCircles.spawnOne(sl, this) && caster != null) {
                com.mtfamiliars.compat.MahouCompat.trySpend(caster, MAHOU_PER_SPAWN);
            }
        }
    }

    private void write(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putFloat("Rate", rate);
        tag.putInt("HalfWidth", halfWidth);
        tag.putInt("Height", height);
    }

    private void read(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        rate = tag.contains("Rate") ? Math.max(0f, Math.min(MAX_RATE, tag.getFloat("Rate"))) : DEFAULT_RATE;
        halfWidth = tag.contains("HalfWidth") ? Math.max(MIN_HALF, Math.min(MAX_HALF, tag.getInt("HalfWidth"))) : DEFAULT_HALF;
        height = tag.contains("Height") ? Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, tag.getInt("Height"))) : DEFAULT_HEIGHT;
        reach = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        read(tag);
    }
}

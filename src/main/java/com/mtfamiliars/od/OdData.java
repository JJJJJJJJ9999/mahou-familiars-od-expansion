package com.mtfamiliars.od;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/**
 * A player's Od flow settings. Saved in the player's persisted data, so they survive death and relogging.
 * Runtime-only values (regen remainders, leak growth...) live here too but aren't saved.
 */
public final class OdData {
    private static final String TAG = "mahou_familiars_od";

    public boolean flow;
    public LeakMode mode = LeakMode.CONTAINED;
    public OdAllocation alloc = OdAllocation.BALANCED;
    /** True while our base attribute values are applied, so they can be put back to vanilla afterwards. */
    public boolean applied;

    // runtime only
    public double mahouCarry;
    public double healCarry;
    public float lastExhaustion = -1;
    public int leakTicks;
    public int lastMaxMahou = -1;
    public int lastGlowHash;

    public static OdData load(Player p) {
        OdData d = new OdData();
        CompoundTag root = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (root.contains(TAG)) {
            CompoundTag t = root.getCompound(TAG);
            d.flow = t.getBoolean("Flow");
            d.mode = LeakMode.byId(t.getInt("Mode"));
            if (t.contains("Alloc")) d.alloc = OdAllocation.of(t.getIntArray("Alloc"));
            d.applied = t.getBoolean("Applied");
        }
        return d;
    }

    public void save(Player p) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag t = new CompoundTag();
        t.putBoolean("Flow", flow);
        t.putInt("Mode", mode.ordinal());
        t.putIntArray("Alloc", alloc.toArray());
        t.putBoolean("Applied", applied);
        persisted.put(TAG, t);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /** Whether the Od aura (mana armour) shows on the body. */
    public boolean visible() {
        return flow && mode != LeakMode.NONE;
    }
}

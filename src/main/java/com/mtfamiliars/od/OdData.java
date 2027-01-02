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
    /** Aura colour (RGB), shown on the Od armour shell and the Od Leak film. */
    public int colour = DEFAULT_COLOUR;
    public static final int DEFAULT_COLOUR = 0x8C40FF;
    /** Aura opacity, 26 (90% see-through) to 255 (solid). */
    public int alpha = 255;
    public static final int MIN_ALPHA = 26;
    /** Breaking a block bare-handed makes a crater (switch in the Od Flow menu). */
    public boolean fistCraters = true;
    /** Landing craters from long falls (Od Flow menu switch). */
    public boolean fallCraters = true;
    /** True while our base attribute values are applied, so they can be put back to vanilla afterwards. */
    public boolean applied;

    // runtime only
    public double mahouCarry;
    /** Scaled passive regen (/odregenscale): fraction of a mahou carried to the next second. */
    public double scaleCarry;
    public double healCarry;
    public float lastExhaustion = -1;
    public int leakTicks;
    /** Od Leak: the mahou pool may only go down while leaking; this is its lowest value so far (-1 = not leaking). */
    public int leakPool = -1;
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
            if (t.contains("Colour")) d.colour = t.getInt("Colour") & 0xFFFFFF;
            if (t.contains("Alpha")) d.alpha = Math.max(MIN_ALPHA, Math.min(255, t.getInt("Alpha")));
            if (t.contains("FistCraters")) d.fistCraters = t.getBoolean("FistCraters");
            if (t.contains("FallCraters")) d.fallCraters = t.getBoolean("FallCraters");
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
        t.putInt("Colour", colour);
        t.putInt("Alpha", alpha);
        t.putBoolean("FistCraters", fistCraters);
        t.putBoolean("FallCraters", fallCraters);
        persisted.put(TAG, t);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /** Od flow buffs apply: flow is on and the Od isn't fully held in ("No Leakage" turns the buffs off). */
    public boolean active() {
        return flow && mode != LeakMode.NONE;
    }

    /** Whether the Od aura (mana armour) shows on the body. */
    public boolean visible() {
        return flow && mode != LeakMode.NONE;
    }
}

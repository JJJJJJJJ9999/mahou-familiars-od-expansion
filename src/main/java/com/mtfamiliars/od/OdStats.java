package com.mtfamiliars.od;

/**
 * Every Od flow bonus. The CAP_ values are what <b>25%</b> of your Od in a body part gives at 20,000 max mahou.
 * Each further 25% adds the same boost again, so 100% gives 4x the boost over vanilla. Hardcoded, not configurable.
 * <ul>
 *   <li>The boost grows linearly with max mahou from vanilla (0) to full strength (20,000) and stops there.
 *       Step height is the exception and is fully unlocked at 2,000 max mahou.</li>
 *   <li>Percentage resistances are limited to 90% and fall damage can't go below 0.</li>
 * </ul>
 * Attribute values are the player's new <b>base</b> value; vanilla's default is the starting point.
 */
public final class OdStats {
    public static final int CAP_MAHOU = 20_000;
    public static final int STEP_CAP_MAHOU = 2_000;

    // ---- vanilla player defaults
    public static final double DEF_ATTACK_DAMAGE = 1.0;
    public static final double DEF_BREAK_SPEED = 1.0;
    public static final double DEF_KNOCKBACK = 0.0;
    public static final double DEF_ATTACK_SPEED = 4.0;
    public static final double DEF_JUMP_HEIGHT = 1.25;     // blocks
    public static final double DEF_SAFE_FALL = 3.0;        // blocks
    public static final double DEF_FALL_MULT = 1.0;
    public static final double DEF_MOVE_SPEED = 0.1;       // ~4.3 blocks/s walking
    public static final double DEF_SWIM_SPEED = 1.0;       // multiplier
    public static final double DEF_STEP = 0.6;             // blocks
    public static final double DEF_MAX_HEALTH = 20.0;
    public static final double DEF_ARMOR = 0.0;
    public static final double DEF_TOUGHNESS = 0.0;

    // ---- hardcoded values at 25% in the part and 20,000 max mahou (100% gives 4x the boost)
    // Arms
    public static final double CAP_ATTACK_DAMAGE = 50.0;
    public static final double CAP_BREAK_SPEED = 150.0;    // mining speed multiplier
    public static final double CAP_KNOCKBACK = 50.0;
    public static final double CAP_ATTACK_SPEED = 10.0;    // attacks per second
    // Legs
    public static final double CAP_JUMP_HEIGHT = 10.0;     // blocks
    public static final double CAP_SAFE_FALL = 100.0;      // blocks
    public static final double CAP_FALL_MULT = 0.1;
    // walking / swimming are defined by their 100% values instead
    public static final double FULL_MOVE_SPEED = 17.0 / 43.17; // 17 blocks/s walking at 100%
    public static final double FULL_SWIM_SPEED = 17.0 / 2.2; // ~17 blocks/s swimming at 100%
    public static final double CAP_STEP = 2.0;             // blocks
    // Torso
    // torso is defined by its 100% values
    public static final double FULL_MAX_HEALTH = 60.0;
    public static final double FULL_ARMOR = 60.0;
    public static final double FULL_TOUGHNESS = 48.0;
    // Head
    public static final double CAP_POISON_RESIST = 0.80;   // less poison / wither damage
    public static final double CAP_FROST_RESIST = 0.90;    // less freezing damage
    public static final double CAP_AILMENT_RESIST = 0.50;  // chance to shrug off a harmful effect
    public static final double CAP_HUNGER_REDUCTION = 0.60; // less hunger used (sprinting, getting hurt...)
    public static final double CAP_HEALTH_REGEN = 1.0;     // extra HP per second (needs 7+ food)
    public static final double CAP_MAHOU_REGEN = 100.0;    // mahou per second
    // Arms: base width of the bare-fist pyramid crater at 100% Arms (blocks)
    public static final double FULL_CRATER = 10.0;

    private final double t;
    private final double stepT;
    private final OdAllocation alloc;

    public OdStats(int maxMahou, OdAllocation alloc) {
        this.t = clamp01(maxMahou / (double) CAP_MAHOU);
        this.stepT = clamp01(maxMahou / (double) STEP_CAP_MAHOU);
        this.alloc = alloc;
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    /** Allocation share as a multiple of 25%: 25% = 1, 100% = 4. */
    public static final double SHARE_UNIT = 0.25;

    private double share(OdPart part) {
        return alloc.fraction(part) / SHARE_UNIT;
    }

    private double lerp(OdPart part, double def, double cap) {
        return def + (cap - def) * t * share(part);
    }

    /** For stats defined by their value at 100% in the part (walk / swim speed, torso). */
    private double lerpFull(OdPart part, double def, double full) {
        return def + (full - def) * t * alloc.fraction(part);
    }

    private static final double MAX_RESIST = 0.90;

    private double resist(OdPart part, double cap) {
        return Math.min(MAX_RESIST, lerp(part, 0, cap));
    }

    /** 0..1: how much of the Od flow power this max mahou unlocks. */
    public double progress() {
        return t;
    }

    // Arms
    public double attackDamage() { return lerp(OdPart.ARMS, DEF_ATTACK_DAMAGE, CAP_ATTACK_DAMAGE); }
    public double breakSpeed() { return lerp(OdPart.ARMS, DEF_BREAK_SPEED, CAP_BREAK_SPEED); }
    public double knockback() { return lerp(OdPart.ARMS, DEF_KNOCKBACK, CAP_KNOCKBACK); }
    public double attackSpeed() { return lerp(OdPart.ARMS, DEF_ATTACK_SPEED, CAP_ATTACK_SPEED); }
    /** Base width of the pyramid crater a bare-fist hit makes (0 or 1 = no crater). 10 at 100% Arms, 20k. */
    public int craterSize() { return (int) Math.round(lerpFull(OdPart.ARMS, 0, FULL_CRATER)); }

    // Legs
    public double jumpHeight() { return lerp(OdPart.LEGS, DEF_JUMP_HEIGHT, CAP_JUMP_HEIGHT); }
    public double jumpVelocity() { return jumpVelocityFor(jumpHeight()); }
    public double safeFall() { return lerp(OdPart.LEGS, DEF_SAFE_FALL, CAP_SAFE_FALL); }
    public double fallMultiplier() { return Math.max(0.0, lerp(OdPart.LEGS, DEF_FALL_MULT, CAP_FALL_MULT)); }
    public double moveSpeed() { return lerpFull(OdPart.LEGS, DEF_MOVE_SPEED, FULL_MOVE_SPEED); }
    public double swimSpeed() { return lerpFull(OdPart.LEGS, DEF_SWIM_SPEED, FULL_SWIM_SPEED); }
    public double stepHeight() { return DEF_STEP + (CAP_STEP - DEF_STEP) * stepT * share(OdPart.LEGS); }

    // Torso
    public double maxHealth() { return lerpFull(OdPart.TORSO, DEF_MAX_HEALTH, FULL_MAX_HEALTH); }
    public double armor() { return lerpFull(OdPart.TORSO, DEF_ARMOR, FULL_ARMOR); }
    public double toughness() { return lerpFull(OdPart.TORSO, DEF_TOUGHNESS, FULL_TOUGHNESS); }

    // Head
    public double poisonResist() { return resist(OdPart.HEAD, CAP_POISON_RESIST); }
    public double frostResist() { return resist(OdPart.HEAD, CAP_FROST_RESIST); }
    public double ailmentResist() { return resist(OdPart.HEAD, CAP_AILMENT_RESIST); }
    public double hungerReduction() { return resist(OdPart.HEAD, CAP_HUNGER_REDUCTION); }
    public double healthRegen() { return lerp(OdPart.HEAD, 0, CAP_HEALTH_REGEN); }
    public double mahouRegen() { return lerp(OdPart.HEAD, 0, CAP_MAHOU_REGEN); }

    // ---------------------------------------------------------------- jump physics

    private static final double[] JUMP_CACHE_H = new double[64];
    private static final double[] JUMP_CACHE_V = new double[64];

    /** Peak height (blocks) of a jump with this initial upward speed, using vanilla player gravity and drag. */
    public static double heightFor(double v) {
        double y = 0;
        for (int i = 0; i < 400 && v > 0; i++) {
            y += v;
            v = (v - 0.08) * 0.98;
        }
        return y;
    }

    /** Initial upward speed needed to jump {@code height} blocks. Vanilla's 0.42 gives ~1.25 blocks. */
    public static double jumpVelocityFor(double height) {
        if (height <= DEF_JUMP_HEIGHT) return 0.42;
        int slot = (int) (height * 4) & 63;
        if (JUMP_CACHE_H[slot] == height) return JUMP_CACHE_V[slot];
        double lo = 0.42, hi = 8.0;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (heightFor(mid) < height) lo = mid;
            else hi = mid;
        }
        JUMP_CACHE_H[slot] = height;
        JUMP_CACHE_V[slot] = hi;
        return hi;
    }

    // ---------------------------------------------------------------- mana leak range

    /** Mana Leak reach: 30 blocks per 1,000 max mahou, at most 300 blocks (10,000 max mahou). */
    public static double leakRadius(int maxMahou) {
        return Math.max(4.0, Math.min(300.0, maxMahou * 0.03));
    }

    // ---------------------------------------------------------------- armour beyond 20

    /**
     * Damage fraction blocked by armour, like vanilla below 20 effective armour, but without vanilla's hard 80% cap:
     * above 20 it keeps rising with diminishing returns (32 armour blocks ~86%, 60 blocks ~92%) and never hits 100%.
     */
    public static double armorReduction(double damage, double armor, double toughness, boolean capped) {
        double f = 2.0 + toughness / 4.0;
        double eff = Math.max(armor - damage / f, armor * 0.2);
        if (capped) eff = Math.min(eff, 20.0);
        if (eff <= 20.0) return eff / 25.0;
        return 1.0 - 5.0 / (eff + 5.0);
    }
}

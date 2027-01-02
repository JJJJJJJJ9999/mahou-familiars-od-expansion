package com.mtfamiliars.od;

/**
 * Every Od flow bonus, all hardcoded (not configurable).
 * <ul>
 *   <li>Arms, Legs and Torso: exact values at 50,000 max mahou for 25% (V25_) and 100% (V100_) in the part.</li>
 *   <li>Head: the CAP_ values are what 25% gives at 50,000 max mahou; each further 25% adds the same again.</li>
 *   <li>Everything grows linearly with max mahou from vanilla (0) to full strength (50,000) and stops there.
 *       Step height has its own schedule (2 blocks from 2,000 max mahou).</li>
 *   <li>Percentage resistances are limited to 90%.</li>
 * </ul>
 * Attribute values are the player's new <b>base</b> value; vanilla's default is the starting point.
 */
public final class OdStats {
    /** Max mahou where every Od bonus reaches its full value. */
    public static final int CAP_MAHOU = 50_000;
    /** Mining speed only starts rising above this max mahou. */
    public static final int MINING_START_MAHOU = 1_000;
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

    // ---- Arms, Legs and Torso: hardcoded values at 50,000 max mahou with 25% (V25_) and 100% (V100_) in the part.
    // In between they're interpolated in a straight line; below 25% they fade to vanilla at 0%.
    // Arms
    public static final double V25_ATTACK_DAMAGE = 40.0, V100_ATTACK_DAMAGE = 50.0;
    public static final double V25_BREAK_SPEED = 25.0, V100_BREAK_SPEED = 40.0;     // mining speed multiplier
    public static final double V25_CRATER = 3.0, V100_CRATER = 5.0;               // pyramid crater base width
    public static final double V25_KNOCKBACK = 15.0, V100_KNOCKBACK = 30.0;
    public static final double V25_ATTACK_SPEED = 2.0, V100_ATTACK_SPEED = 5.0;     // never below vanilla's 4
    // Legs
    public static final double V25_JUMP_HEIGHT = 2.0, V100_JUMP_HEIGHT = 4.0;       // blocks
    public static final double V25_SAFE_FALL = 25.0, V100_SAFE_FALL = 45.0;         // blocks
    public static final double V25_FALL_MULT = 0.7, V100_FALL_MULT = 0.5;
    public static final double V25_MOVE_SPEED = 5.0 / 43.17, V100_MOVE_SPEED = 6.0 / 43.17; // walking blocks/s; never below vanilla
    public static final double V25_SWIM_SPEED = 4.0 / 2.2, V100_SWIM_SPEED = 8.0 / 2.2;     // ~blocks/s swimming
    /** Step height never goes above this. */
    public static final double MAX_STEP = 2.0;
    // Torso (armour toughness is never changed by Od; only real armour adds it)
    public static final double V25_MAX_HEALTH = 40.0, V100_MAX_HEALTH = 60.0;        // 2x at 25%, 3x at 100%
    public static final double V25_ARMOR = 74.11, V100_ARMOR = 74.64;
    // Head
    public static final double CAP_POISON_RESIST = 0.80;   // less poison / wither damage
    public static final double CAP_FROST_RESIST = 0.90;    // less freezing damage
    public static final double CAP_AILMENT_RESIST = 0.50;  // chance to shrug off a harmful effect
    public static final double CAP_HUNGER_REDUCTION = 0.60; // less hunger used (sprinting, getting hurt...)
    public static final double CAP_HEALTH_REGEN = 1.0;     // extra HP per second (needs 7+ food)
    public static final double V25_MAHOU_REGEN = 10_000.0, V100_MAHOU_REGEN = 40_000.0; // mahou per second

    private final double t;
    private final int maxMahou;
    private final OdAllocation alloc;
    /** Od Leak: every stat x1.6, but no mahou regeneration at all. */
    private final boolean leak;
    public static final double LEAK_BOOST = 1.6;

    public OdStats(int maxMahou, OdAllocation alloc) {
        this(maxMahou, alloc, false);
    }

    public OdStats(int maxMahou, OdAllocation alloc, boolean leak) {
        this.t = clamp01(maxMahou / (double) CAP_MAHOU);
        this.maxMahou = maxMahou;
        this.alloc = alloc;
        this.leak = leak;
    }

    public boolean leaking() {
        return leak;
    }

    /** Od Leak multiplies the stat by 1.6. */
    private double x2(double v) {
        return leak ? v * LEAK_BOOST : v;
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

    /**
     * Arms / Legs / Torso: the value at 50,000 max mahou for this share (vanilla at 0%, v25 at 25%, v100 at 100%,
     * straight lines in between), then scaled down towards vanilla with less max mahou.
     */
    private double lerp2(OdPart part, double def, double v25, double v100) {
        return lerp2(part, def, v25, v100, t);
    }

    private double lerp2(OdPart part, double def, double v25, double v100, double progress) {
        double f = alloc.fraction(part);
        double atCap = f <= SHARE_UNIT
                ? def + (v25 - def) * (f / SHARE_UNIT)
                : v25 + (v100 - v25) * ((f - SHARE_UNIT) / (1.0 - SHARE_UNIT));
        return def + (atCap - def) * progress;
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
    public double attackDamage() { return x2(lerp2(OdPart.ARMS, DEF_ATTACK_DAMAGE, V25_ATTACK_DAMAGE, V100_ATTACK_DAMAGE)); }
    public double breakSpeed() {
        double mt = clamp01((maxMahou - MINING_START_MAHOU) / (double) (CAP_MAHOU - MINING_START_MAHOU));
        return x2(lerp2(OdPart.ARMS, DEF_BREAK_SPEED, V25_BREAK_SPEED, V100_BREAK_SPEED, mt));
    }
    public double knockback() { return x2(lerp2(OdPart.ARMS, DEF_KNOCKBACK, V25_KNOCKBACK, V100_KNOCKBACK)); }
    public double attackSpeed() { return x2(Math.max(DEF_ATTACK_SPEED, lerp2(OdPart.ARMS, DEF_ATTACK_SPEED, V25_ATTACK_SPEED, V100_ATTACK_SPEED))); }
    /** Width of the half-sphere crater a bare-fist hit makes (0 or 1 = no crater): 3 at 25% Arms, 5 at 100%. */
    public int craterSize() { return (int) Math.round(x2(lerp2(OdPart.ARMS, 0, V25_CRATER, V100_CRATER))); }

    // Legs
    public double jumpHeight() { return x2(lerp2(OdPart.LEGS, DEF_JUMP_HEIGHT, V25_JUMP_HEIGHT, V100_JUMP_HEIGHT)); }
    public double jumpVelocity() { return jumpVelocityFor(jumpHeight()); }
    public double safeFall() { return x2(lerp2(OdPart.LEGS, DEF_SAFE_FALL, V25_SAFE_FALL, V100_SAFE_FALL)); }
    /** Fall damage taken: Od Leak divides it by 1.6 again. */
    public double fallMultiplier() {
        double m = Math.max(0.0, lerp2(OdPart.LEGS, DEF_FALL_MULT, V25_FALL_MULT, V100_FALL_MULT));
        return leak ? m / LEAK_BOOST : m;
    }
    public double moveSpeed() { return x2(Math.max(DEF_MOVE_SPEED, lerp2(OdPart.LEGS, DEF_MOVE_SPEED, V25_MOVE_SPEED, V100_MOVE_SPEED))); }
    public double swimSpeed() { return x2(lerp2(OdPart.LEGS, DEF_SWIM_SPEED, V25_SWIM_SPEED, V100_SWIM_SPEED)); }

    /**
     * Step height follows max mahou on its own schedule: 1 block at 1,500 max mahou and 2 blocks at 2,000 with 25% or
     * more in the Legs, and never above 2 after that. Less than 25% in the Legs gives proportionally less.
     */
    public double stepHeight() {
        double sched;
        if (maxMahou <= 1500) sched = DEF_STEP + (1.0 - DEF_STEP) * Math.max(0, maxMahou) / 1500.0;
        else if (maxMahou < STEP_CAP_MAHOU) sched = 1.0 + (MAX_STEP - 1.0) * (maxMahou - 1500) / 500.0;
        else sched = MAX_STEP;
        double share = Math.min(1.0, alloc.fraction(OdPart.LEGS) / SHARE_UNIT);
        return x2(Math.min(MAX_STEP, DEF_STEP + (sched - DEF_STEP) * share));
    }

    // Torso
    public double maxHealth() { return x2(lerp2(OdPart.TORSO, DEF_MAX_HEALTH, V25_MAX_HEALTH, V100_MAX_HEALTH)); }
    public double armor() { return x2(lerp2(OdPart.TORSO, DEF_ARMOR, V25_ARMOR, V100_ARMOR)); }
    /** Od never adds armour toughness; only real armour does. */
    public double toughness() { return DEF_TOUGHNESS; }

    // Head
    public double poisonResist() { return Math.min(MAX_RESIST, x2(resist(OdPart.HEAD, CAP_POISON_RESIST))); }
    public double frostResist() { return Math.min(MAX_RESIST, x2(resist(OdPart.HEAD, CAP_FROST_RESIST))); }
    public double ailmentResist() { return Math.min(MAX_RESIST, x2(resist(OdPart.HEAD, CAP_AILMENT_RESIST))); }
    public double hungerReduction() { return Math.min(MAX_RESIST, x2(resist(OdPart.HEAD, CAP_HUNGER_REDUCTION))); }
    public double healthRegen() { return x2(lerp(OdPart.HEAD, 0, CAP_HEALTH_REGEN)); }
    /** Od Leak pours the Od out instead of cycling it back: no mahou regeneration while leaking. */
    /**
     * Mahou regen: 10,000/s at 50,000 max mahou with 25% in the Head (40,000 at 100%). One of the few stats that keeps
     * growing past the 50,000 cap: it scales on with your max mahou (twice as much at 100,000, and so on).
     */
    public double mahouRegen() {
        if (leak) return 0.0;
        double beyond = maxMahou > CAP_MAHOU ? maxMahou / (double) CAP_MAHOU : 1.0;
        return lerp2(OdPart.HEAD, 0, V25_MAHOU_REGEN, V100_MAHOU_REGEN) * beyond;
    }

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
    /** Fire and lava protection while Od flow is active: none at 1,000 max mahou, full immunity at 10,000. */
    public static final double FIRE_START_MAHOU = 1_000, FIRE_IMMUNE_MAHOU = 10_000;

    /** 0..1: share of fire and lava damage blocked (1 = immune). Follows max mahou only, not the allocation. */
    public static double fireResist(int maxMahou) {
        return clamp01((maxMahou - FIRE_START_MAHOU) / (FIRE_IMMUNE_MAHOU - FIRE_START_MAHOU));
    }

    /** Od Leak's sensing range: 20 blocks at 100 max mahou, rising evenly to 75 blocks at 50,000. */
    public static final double ESP_MIN = 20.0, ESP_MAX = 75.0, ESP_MIN_MAHOU = 100.0;

    public static double espRange(int maxMahou) {
        double t = (maxMahou - ESP_MIN_MAHOU) / (CAP_MAHOU - ESP_MIN_MAHOU);
        return ESP_MIN + (ESP_MAX - ESP_MIN) * Math.max(0.0, Math.min(1.0, t));
    }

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

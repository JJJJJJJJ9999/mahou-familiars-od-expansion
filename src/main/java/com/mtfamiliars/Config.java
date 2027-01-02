package com.mtfamiliars;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.IntValue BASE_SLOTS;
    public static final ForgeConfigSpec.IntValue MAX_SLOTS;
    public static final ForgeConfigSpec.IntValue MAHOU_PER_SLOT;
    public static final ForgeConfigSpec.IntValue FOLLOW_TELEPORT_DISTANCE;
    public static final ForgeConfigSpec.BooleanValue SUMMONS_DROP_LOOT;
    public static final ForgeConfigSpec.IntValue REVIVE_COST;
    public static final ForgeConfigSpec.DoubleValue PASSIVE_HEAL_AMOUNT;
    public static final ForgeConfigSpec.IntValue PASSIVE_HEAL_INTERVAL;
    public static final ForgeConfigSpec.BooleanValue PASSIVE_HEAL_OVERWORLD_ONLY;
    public static final ForgeConfigSpec.BooleanValue SPECIAL_ATTACKS;
    public static final ForgeConfigSpec.BooleanValue CREEPER_SURVIVES;
    public static final ForgeConfigSpec.BooleanValue ORDERS_OVERRIDE_ATTACK_LOGIC;
    public static final ForgeConfigSpec.DoubleValue EXPERIENCE_FLY_SPEED;
    public static final ForgeConfigSpec.BooleanValue SUN_CAPS;
    public static final ForgeConfigSpec.BooleanValue MODDED_NATIVE_AI;
    public static final ForgeConfigSpec.BooleanValue GANDR_CRATERS;
    public static final ForgeConfigSpec.IntValue SPAWN_CIRCLE_MOB_CAP;
    public static final ForgeConfigSpec.IntValue MAX_MAHOU_RATE;
    public static final ForgeConfigSpec.BooleanValue OD_FLOW_ENABLED;
    public static final ForgeConfigSpec.BooleanValue OD_REGEN_SCALE;
    public static final ForgeConfigSpec.DoubleValue FAMILIAR_XP_MULTIPLIER;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("familiars");
        BASE_SLOTS = b.comment("Familiar inventory slots every player starts with.")
                .defineInRange("baseSlots", 6, 1, 15);
        MAX_SLOTS = b.comment("Maximum familiar inventory slots (the GUI shows at most 15).")
                .defineInRange("maxSlots", 15, 1, 15);
        MAHOU_PER_SLOT = b.comment("One extra familiar slot is unlocked for every this much maximum mahou (Mahou Tsukai mana).")
                .defineInRange("mahouPerSlot", 3000, 1, Integer.MAX_VALUE);
        FOLLOW_TELEPORT_DISTANCE = b.comment("A following familiar further than this many blocks from its owner teleports to a safe spot next to them.")
                .defineInRange("followTeleportDistance", 32, 8, 256);
        SUMMONS_DROP_LOOT = b.comment("If true, summoned familiars drop loot and experience when they die (exploitable).")
                .define("summonsDropLoot", false);
        REVIVE_COST = b.comment("Mahou it costs to revive one fallen familiar (shift + right-click its ghost, or Revive All).")
                .defineInRange("reviveMahouCost", 50, 0, Integer.MAX_VALUE);
        PASSIVE_HEAL_AMOUNT = b.comment("HP a summoned familiar regains each heal tick while out of combat (0 disables passive healing).")
                .defineInRange("passiveHealAmount", 1.0, 0.0, 1000.0);
        PASSIVE_HEAL_INTERVAL = b.comment("Ticks between passive heals (20 ticks = 1 second).")
                .defineInRange("passiveHealIntervalTicks", 40, 1, 72000);
        PASSIVE_HEAL_OVERWORLD_ONLY = b.comment("If true, familiars only heal passively in the Overworld.")
                .define("passiveHealOverworldOnly", true);
        SPECIAL_ATTACKS = b.comment("Familiars use their mob's signature attack: Warden sonic boom, Creeper explosion,",
                        "Ghast fireball, Blaze fireballs, Shulker bullets, Evoker fangs. Their attacks never hurt the owner or the owner's familiars.")
                .define("specialAttacks", true);
        CREEPER_SURVIVES = b.comment("If true, a familiar Creeper survives its own explosion (with a cooldown). If false it dies and becomes a ghost.")
                .define("creeperSurvivesExplosion", true);
        ORDERS_OVERRIDE_ATTACK_LOGIC = b.comment("If true, the attack signal key commands every familiar on the field (an order beats Defensive/Aggressive).",
                        "If false, only familiars set to Neutral obey attack orders.")
                .define("ordersOverrideAttackLogic", true);
        EXPERIENCE_FLY_SPEED = b.comment("Flying speed (blocks per tick) when experiencing a flying familiar (ghast, blaze, phantom, bee, ...).")
                .defineInRange("experienceFlySpeed", 0.45, 0.05, 2.0);
        SUN_CAPS = b.comment("Summoned zombies, drowned, skeletons and strays without a helmet get an unbreakable leather cap",
                        "so they don't burn in daylight. The cap never drops.")
                .define("sunCaps", true);
        MODDED_NATIVE_AI = b.comment("Familiars from other mods keep their own attacks (spells, special abilities, projectiles...):",
                        "the familiar system only tells them whom to fight. Turn off to give them the familiar's built-in",
                        "melee / ranged attacks instead (try this if a particular modded mob misbehaves as a familiar).")
                .define("moddedFamiliarsUseOwnAI", true);
        GANDR_CRATERS = b.comment("Mahou Tsukai's Gandr blasts a half-sphere crater where it hits: 1 block at low max mahou, up to 10 across at",
                        "10,000 max mahou. Containers, mahoujin circles, boundary blocks, obsidian and bedrock are spared; claims are respected.")
                .define("gandrCraters", true);
        SPAWN_CIRCLE_MOB_CAP = b.comment("Spawn circles stop spawning while their 40x40 area already holds this many creatures in total",
                        "(keeps a fast circle from filling the area until the server lags).")
                .defineInRange("spawnCircleMobCap", 40, 1, 500);
        MAX_MAHOU_RATE = b.comment("Mahou you need to spend to gain 1 max mahou. 0 keeps Mahou Tsukai's own growth rules.",
                        "Set in game with /maxmahourate <amount> (operators); /maxmahourate default goes back to Mahou Tsukai's.")
                .defineInRange("maxMahouRate", 0, 0, 1_000_000_000);
        OD_FLOW_ENABLED = b.comment("Od flow (the Od buffs, aura, Od Leak, craters and fire protection) can be used on this server.",
                        "false turns it off for every player and nobody can switch it on. Set in game with /odflowenabled true|false (operators).")
                .define("odFlowEnabled", true);
        OD_REGEN_SCALE = b.comment("Passive mahou regen that scales with max mahou (200/s at 1,000, 4,000/s at 10,000, rising past that).",
                        "It only applies while Od flow is off for the whole server. Set in game with /odregenscale true|false (operators).")
                .define("odRegenScale", false);
        FAMILIAR_XP_MULTIPLIER = b.comment("Multiplier for the XP familiars earn per kill (a kill is worth half the victim's max health).",
                        "Familiars level from 1 to 15; level 15 gives +40 max HP, +70% damage and +28% speed.")
                .defineInRange("familiarXpMultiplier", 1.0, 0.0, 100.0);
        b.pop();
        SPEC = b.build();
    }

    private Config() {}
}

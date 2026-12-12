package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.Config;
import com.mtfamiliars.compat.ItemCompat;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.SwellGoal;

/** Installs familiar behaviour on a summoned mob (called every time it joins a level). */
public final class FamiliarAI {
    private FamiliarAI() {}

    public static void apply(Mob mob) {
        boolean already = mob.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof FamiliarGoal);
        if (already) return;

        // Before touching goals: equipping a skeleton re-adds its bow / melee goal, which is removed below.
        equipSunCap(mob);

        // Forget the mob's own targeting (so hostile mobs stop hunting players) and use ours.
        mob.targetSelector.removeAllGoals(g -> true);
        FamiliarCombat.setTarget(mob, null);

        if (!usesNativeAI(mob)) {
            // Brain-based mobs (Warden, piglins, goats, ...): drop all brain behaviours so the familiar goals
            // below drive movement and combat instead (otherwise they wander, sniff, dig, roar on their own).
            mob.getBrain().removeAllBehaviors();

            // The mob's own attack goals would fight ours (and creepers would blow themselves up), so remove them;
            // FamiliarCombat reimplements their attacks.
            mob.goalSelector.removeAllGoals(FamiliarAI::isNativeAttackGoal);
        }
        // Modded mobs (by default) keep their own attack goals and brain: spells, special abilities and so on.
        // The familiar system only supplies the target (see FamiliarUpkeepGoal).

        mob.goalSelector.addGoal(-2, new PossessedGoal(mob));
        mob.goalSelector.addGoal(-1, new StayGoal(mob));
        mob.goalSelector.addGoal(1, new FamiliarAttackGoal(mob));
        mob.goalSelector.addGoal(2, new FollowOwnerFamiliarGoal(mob));
        mob.goalSelector.addGoal(0, new FamiliarRegenGoal(mob));
        mob.goalSelector.addGoal(0, new FamiliarUpkeepGoal(mob));
        mob.targetSelector.addGoal(1, new FamiliarTargetGoal(mob));

        // Wither / Ender Dragon: vanilla AI switched off, BossController drives them.
        if (BossController.isBoss(mob)) BossController.setup(mob);
    }

    /**
     * Zombies, drowned, skeletons and strays burn in daylight unless they wear a helmet, and vanilla wears that
     * helmet down until it breaks. Familiars without a helmet get an unbreakable leather cap that never drops.
     */
    private static void equipSunCap(Mob mob) {
        if (!Config.SUN_CAPS.get()) return;
        boolean burnsInSun = (mob instanceof Zombie && !(mob instanceof Husk))
                || (mob instanceof AbstractSkeleton && !(mob instanceof WitherSkeleton));
        if (!burnsInSun || !mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) return;
        mob.setItemSlot(EquipmentSlot.HEAD, ItemCompat.unbreakable(new ItemStack(Items.LEATHER_HELMET)));
        mob.setDropChance(EquipmentSlot.HEAD, 0.0f);
    }

    /**
     * True for familiars from other mods while {@code moddedFamiliarsUseOwnAI} is on: they keep their own attack
     * and spell AI. Vanilla mobs (whose attacks FamiliarCombat rebuilds by hand) and bosses never do.
     */
    public static boolean usesNativeAI(Mob mob) {
        if (!Config.MODDED_NATIVE_AI.get() || BossController.isBoss(mob)) return false;
        net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        return key != null && !key.getNamespace().equals("minecraft") && !key.getNamespace().equals("mahou_familiars");
    }

    private static boolean isNativeAttackGoal(Goal goal) {
        if (goal instanceof FamiliarGoal) return false;
        if (goal instanceof SwellGoal || goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal
                || goal instanceof RangedBowAttackGoal<?> || goal instanceof RangedCrossbowAttackGoal<?>) return true;
        // Mob-specific attack goals are nested classes, e.g. Ghast$GhastShootFireballGoal, Blaze$BlazeAttackGoal,
        // Shulker$ShulkerAttackGoal, Evoker$EvokerAttackSpellGoal.
        Class<?> c = goal.getClass();
        if (c.getEnclosingClass() == null) return false;
        String name = c.getSimpleName();
        return name.contains("Attack") || name.contains("Shoot") || name.contains("Spell");
    }
}

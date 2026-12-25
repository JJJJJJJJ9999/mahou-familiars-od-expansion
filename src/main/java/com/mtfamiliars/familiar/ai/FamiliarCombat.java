package com.mtfamiliars.familiar.ai;

import com.mtfamiliars.Config;
import com.mtfamiliars.compat.Projectiles;
import com.mtfamiliars.familiar.FamiliarManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * How familiars fight. Every mob can melee; standard ranged mobs shoot; and several mobs use their
 * signature attacks: Warden sonic boom, Creeper explosion, Ghast fireball, Blaze fireball burst,
 * Shulker bullet and Evoker fangs. Friendly fire on the owner / their familiars is blocked in FamiliarEvents.
 */
public final class FamiliarCombat {
    private FamiliarCombat() {}

    public enum Kind { MELEE, RANGED, WARDEN, CREEPER, GHAST, BLAZE, SHULKER, EVOKER, DRAGON }

    /** Per-familiar cooldowns and charged attacks in progress. */
    private static final class State {
        int meleeCooldown;
        int specialCooldown;
        int charge;
        @Nullable LivingEntity chargeTarget;
        /** The target the familiar logic chose; kept even if vanilla/other mods clear Mob#target. */
        @Nullable LivingEntity intended;
    }

    private static final Map<Mob, State> STATES = new WeakHashMap<>();

    private static State state(Mob mob) {
        return STATES.computeIfAbsent(mob, k -> new State());
    }

    public static Kind kind(Mob mob) {
        if (mob instanceof EnderDragon) return Kind.DRAGON;
        if (Config.SPECIAL_ATTACKS.get()) {
            if (mob instanceof Warden) return Kind.WARDEN;
            if (mob instanceof Creeper) return Kind.CREEPER;
            if (mob instanceof Ghast) return Kind.GHAST;
            if (mob instanceof Blaze) return Kind.BLAZE;
            if (mob instanceof Shulker) return Kind.SHULKER;
            if (mob instanceof Evoker) return Kind.EVOKER;
        }
        return mob instanceof RangedAttackMob ? Kind.RANGED : Kind.MELEE;
    }

    // ------------------------------------------------------------------ targeting

    public static boolean isValidTarget(Mob mob, @Nullable LivingEntity t, UUID owner) {
        if (t == null || !t.isAlive() || t == mob || t.level() != mob.level()) return false;
        if (t.getUUID().equals(owner)) return false;
        if (FamiliarManager.isFamiliarOf(t, owner) || FamiliarManager.isGhost(t)) return false;
        if (t instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;
        return mob.distanceToSqr(t) < 72 * 72;
    }

    /**
     * Sets the target both the classic way and in the brain, because brain-based mobs (e.g. the Warden)
     * read their target from the ATTACK_TARGET memory instead of the normal field.
     */
    public static void setTarget(Mob mob, @Nullable LivingEntity target) {
        state(mob).intended = target;
        mob.setTarget(target);
        if (target == null) mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        else mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        // Neutral mobs (iron golems, wolves, endermen, bees, ...) drop their target when their own anger timer
        // runs out; keep that anger pointed at the familiar's target instead.
        if (mob instanceof NeutralMob neutral) {
            if (target != null) {
                neutral.setPersistentAngerTarget(target.getUUID());
                neutral.startPersistentAngerTimer();
            } else {
                neutral.setPersistentAngerTarget(null);
                neutral.setRemainingPersistentAngerTime(0);
            }
        }
    }

    /**
     * The familiar's current target. Uses the target chosen by the familiar logic, so anger timeouts
     * (iron golems, wolves...) or other mods cancelling Mob#setTarget cannot make it forget an order.
     */
    @Nullable
    public static LivingEntity getTarget(Mob mob) {
        State s = STATES.get(mob);
        if (s != null && s.intended != null) {
            if (s.intended.isAlive() && !s.intended.isRemoved()) return s.intended;
            s.intended = null;
        }
        return mob.getTarget();
    }

    /** Re-applies the familiar's target to the mob if something cleared or changed it. */
    public static void reassertTarget(Mob mob) {
        LivingEntity t = getTarget(mob);
        if (t != null && mob.getTarget() != t) {
            mob.setTarget(t);
            mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, t);
        }
        keepAngry(mob);
    }

    /** Keeps a neutral mob angry for as long as it has a familiar target. */
    public static void keepAngry(Mob mob) {
        LivingEntity t = getTarget(mob);
        if (mob instanceof NeutralMob neutral && t != null && neutral.getRemainingPersistentAngerTime() < 200) {
            neutral.setPersistentAngerTarget(t.getUUID());
            neutral.startPersistentAngerTimer();
        }
    }

    /** Mobs that can fly freely while being experienced. */
    /**
     * Four-legged (and similar) familiars you can ride on the ground, for free (no saddle, no taming): ravagers,
     * horses, donkeys, mules, llamas, camels, cows, mooshrooms, pigs, sheep, goats, spiders, wolves, cats, ocelots,
     * foxes, polar bears, pandas, hoglins, zoglins, striders and sniffers. Creatures from other mods count if they're
     * animals or monsters built wide and low, like a four-legged animal (at least 0.9 blocks wide, no taller than
     * 1.6 times their width).
     */
    public static boolean canRideOnGround(Mob mob) {
        if (canFly(mob)) return false;
        if (mob instanceof net.minecraft.world.entity.monster.Ravager
                || mob instanceof net.minecraft.world.entity.animal.horse.AbstractHorse
                || mob instanceof net.minecraft.world.entity.animal.Cow
                || mob instanceof net.minecraft.world.entity.animal.Pig
                || mob instanceof net.minecraft.world.entity.animal.Sheep
                || mob instanceof net.minecraft.world.entity.animal.goat.Goat
                || mob instanceof net.minecraft.world.entity.monster.Spider
                || mob instanceof net.minecraft.world.entity.animal.Wolf
                || mob instanceof net.minecraft.world.entity.animal.Cat
                || mob instanceof net.minecraft.world.entity.animal.Ocelot
                || mob instanceof net.minecraft.world.entity.animal.Fox
                || mob instanceof net.minecraft.world.entity.animal.PolarBear
                || mob instanceof net.minecraft.world.entity.animal.Panda
                || mob instanceof net.minecraft.world.entity.monster.hoglin.Hoglin
                || mob instanceof net.minecraft.world.entity.monster.Zoglin
                || mob instanceof net.minecraft.world.entity.monster.Strider
                || mob instanceof net.minecraft.world.entity.animal.sniffer.Sniffer) return true;
        net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        if (key == null || key.getNamespace().equals("minecraft")) return false;
        boolean kind = mob instanceof net.minecraft.world.entity.animal.Animal || mob instanceof net.minecraft.world.entity.monster.Monster;
        return kind && mob.getBbWidth() >= 0.9f && mob.getBbHeight() <= mob.getBbWidth() * 1.6f;
    }

    public static boolean canFly(Mob mob) {
        return mob instanceof FlyingMob || mob instanceof FlyingAnimal || mob instanceof Blaze || mob instanceof Bat
                || mob instanceof WitherBoss || mob instanceof EnderDragon
                || mob instanceof Vex || mob.getNavigation() instanceof FlyingPathNavigation
                || mob.getMoveControl() instanceof FlyingMoveControl;
    }

    /**
     * The attack this familiar should actually use against this target. Falls back to melee where its normal
     * attack can never hurt the target (endermen dodge projectiles, fire-immune mobs ignore blaze fireballs,
     * witch potions heal undead and raiders, snowballs only hurt blazes, evoker fangs spare fellow illagers).
     */
    public static Kind effectiveKind(Mob mob, @Nullable LivingEntity t) {
        Kind k = kind(mob);
        if (t == null) return k;
        boolean projectile = k == Kind.BLAZE || k == Kind.SHULKER || k == Kind.RANGED;
        if (projectile && t instanceof EnderMan) return Kind.MELEE;
        if (k == Kind.BLAZE && t.fireImmune()) return Kind.MELEE;
        if (k == Kind.EVOKER && mob.isAlliedTo(t)) return Kind.MELEE;
        if (k == Kind.RANGED) {
            // Crossbow users (pillagers, piglins) without a crossbow in hand fight in melee, like a sword piglin.
            if (mob instanceof CrossbowAttackMob && crossbowHand(mob) == null) return Kind.MELEE;
            if (mob instanceof Witch && (t instanceof Raider || Projectiles.isUndead(t))) return Kind.MELEE;
            if (mob instanceof SnowGolem && !(t instanceof Blaze)) return Kind.MELEE;
        }
        return k;
    }

    // ------------------------------------------------------------------ movement helpers

    /** Distance the familiar tries to keep from its target. 0 = walk into melee. */
    public static double keepDistance(Mob mob, @Nullable LivingEntity target) {
        return switch (effectiveKind(mob, target)) {
            case GHAST -> 20.0;
            case BLAZE, SHULKER, RANGED -> 10.0;
            case EVOKER -> 8.0;
            default -> 0.0;
        };
    }

    /**
     * Steered straight by its move control rather than by pathfinding: ghasts and phantoms (no path navigation), and
     * vexes, which fly through walls (pathfinding would route them around, or fail inside a wall).
     */
    private static boolean steersDirectly(Mob mob) {
        return mob instanceof Vex || (mob instanceof FlyingMob && !(mob.getNavigation() instanceof FlyingPathNavigation));
    }

    public static void moveTowards(Mob mob, Entity target, double speed) {
        if (steersDirectly(mob)) {
            // Ghasts / phantoms have no path navigation; steer their move control directly.
            mob.getMoveControl().setWantedPosition(target.getX(), target.getY() + (mob instanceof Ghast ? 4.0 : 1.5), target.getZ(), speed);
        } else {
            mob.getNavigation().moveTo(target, speed);
        }
    }

    public static void stopMoving(Mob mob) {
        mob.getNavigation().stop();
        if (steersDirectly(mob)) {
            mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0.0);
        }
    }

    public static double meleeReachSqr(Mob mob, LivingEntity t) {
        double w = mob.getBbWidth() * 2.0;
        return w * w + t.getBbWidth();
    }

    // ------------------------------------------------------------------ attacking

    /**
     * Attacks the target if it is in range of one of the familiar's attacks and that attack is off cooldown.
     * Safe to call every tick.
     */
    public static boolean tryAttack(Mob mob, LivingEntity t) {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        State s = state(mob);
        if (s.charge > 0) return false; // busy charging a special attack
        double distSqr = mob.distanceToSqr(t);
        double dist = Math.sqrt(distSqr);
        boolean see = mob.hasLineOfSight(t);

        switch (effectiveKind(mob, t)) {
            case WARDEN -> {
                if (distSqr <= meleeReachSqr(mob, t) && s.meleeCooldown <= 0) {
                    melee(mob, t);
                    s.meleeCooldown = 20;
                    return true;
                }
                if (dist > 3.0 && dist <= 15.0 && see && s.specialCooldown <= 0) {
                    // Sonic boom: charge up (animation + sound), fire 34 ticks later like the vanilla behaviour.
                    level.broadcastEntityEvent(mob, (byte) 62);
                    mob.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3.0f, 1.0f);
                    startCharge(s, t, 34);
                    s.specialCooldown = 60;
                    return true;
                }
            }
            case CREEPER -> {
                if (dist <= 3.0 && s.specialCooldown <= 0) {
                    ((Creeper) mob).setSwellDir(1);
                    mob.playSound(SoundEvents.CREEPER_PRIMED, 1.0f, 0.5f);
                    startCharge(s, t, 40);
                    s.specialCooldown = 80;
                    return true;
                }
            }
            case GHAST -> {
                if (dist <= 40.0 && see && s.specialCooldown <= 0) {
                    ((Ghast) mob).setCharging(true);
                    level.levelEvent(null, 1015, mob.blockPosition(), 0); // ghast warning sound
                    startCharge(s, t, 10);
                    s.specialCooldown = 40;
                    return true;
                }
            }
            case BLAZE -> {
                if (dist <= 20.0 && see && s.specialCooldown <= 0) {
                    blazeBurst(level, mob, t);
                    s.specialCooldown = 60;
                    return true;
                }
            }
            case SHULKER -> {
                if (dist <= 16.0 && s.specialCooldown <= 0) {
                    level.addFreshEntity(new ShulkerBullet(level, mob, t, mob.getDirection().getAxis()));
                    mob.playSound(SoundEvents.SHULKER_SHOOT, 2.0f, (mob.getRandom().nextFloat() - mob.getRandom().nextFloat()) * 0.2f + 1.0f);
                    s.specialCooldown = 30 + mob.getRandom().nextInt(10);
                    return true;
                }
            }
            case EVOKER -> {
                if (dist <= 12.0 && s.specialCooldown <= 0) {
                    mob.playSound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.0f, 1.0f);
                    evokerFangs(level, mob, t);
                    s.specialCooldown = 60;
                    return true;
                }
            }
            case DRAGON -> {
                EnderDragon dragon = (EnderDragon) mob;
                // Bite anything near its head; otherwise breathe a dragon fireball from range.
                if (dragon.head.distanceTo(t) <= 6.0 && s.meleeCooldown <= 0) {
                    t.hurt(level.damageSources().mobAttack(dragon), 10.0f);
                    Vec3 push = t.position().subtract(dragon.position()).multiply(1, 0, 1).normalize();
                    t.push(push.x * 1.5, 0.4, push.z * 1.5);
                    dragon.playSound(SoundEvents.ENDER_DRAGON_GROWL, 2.0f, 1.2f);
                    s.meleeCooldown = 20;
                    return true;
                }
                if (dist <= 64.0 && s.specialCooldown <= 0) {
                    // Breathed from just in front of the head, so it clears the dragon's own body.
                    Vec3 head = dragon.head.position();
                    Vec3 aim = new Vec3(t.getX() - head.x, t.getY(0.5) - head.y, t.getZ() - head.z);
                    Vec3 h = head.add(aim.normalize().scale(3.0));
                    level.levelEvent(null, 1017, dragon.blockPosition(), 0); // dragon shoot sound
                    Projectiles.dragonFireball(level, dragon, t.getX() - h.x, t.getY(0.5) - h.y, t.getZ() - h.z, h.x, h.y, h.z);
                    s.specialCooldown = 60;
                    return true;
                }
                return false; // its huge hitbox would make the generic melee reach far too long
            }
            case RANGED -> {
                if (dist <= 16.0 && see && s.specialCooldown <= 0) {
                    // A crossbow only fires when it is already loaded. Vanilla loads it in the pillager's own crossbow
                    // goal, which familiars don't run, so load it here first.
                    if (mob instanceof CrossbowAttackMob) loadCrossbow(level, mob);
                    ((RangedAttackMob) mob).performRangedAttack(t, 1.0f);
                    if (mob instanceof CrossbowAttackMob) unchargeCrossbow(mob);
                    s.specialCooldown = 40;
                    return true;
                }
            }
            case MELEE -> {}
        }
        // Everyone can fall back to melee when close.
        if (distSqr <= meleeReachSqr(mob, t) && see && s.meleeCooldown <= 0) {
            melee(mob, t);
            s.meleeCooldown = 20;
            return true;
        }
        return false;
    }

    /** The hand holding a crossbow (vanilla or modded), or null if the mob holds none. */
    @Nullable
    private static InteractionHand crossbowHand(Mob mob) {
        if (mob.getMainHandItem().getItem() instanceof CrossbowItem) return InteractionHand.MAIN_HAND;
        if (mob.getOffhandItem().getItem() instanceof CrossbowItem) return InteractionHand.OFF_HAND;
        return null;
    }

    /**
     * Loads the mob's crossbow the way a fully drawn crossbow is loaded on release. Mobs get their ammo for free,
     * like vanilla pillagers. Does nothing if it is already loaded.
     */
    private static void loadCrossbow(ServerLevel level, Mob mob) {
        InteractionHand hand = crossbowHand(mob);
        if (hand == null) return;
        ItemStack bow = mob.getItemInHand(hand);
        // In 1.20.1, firing empties the crossbow but leaves it flagged as charged (vanilla's crossbow goal clears the
        // flag itself). Only trust the flag when there really is ammo in it; otherwise clear it and reload.
        net.minecraft.nbt.CompoundTag tag = bow.getTag();
        boolean hasAmmo = tag != null && !tag.getList("ChargedProjectiles", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty();
        if (CrossbowItem.isCharged(bow) && hasAmmo) return;
        CrossbowItem.setCharged(bow, false);
        bow.releaseUsing(level, mob, 0); // 0 ticks left = held for the full charge time
    }

    /** After a shot, mark the crossbow as empty again, as vanilla's crossbow goal does. */
    private static void unchargeCrossbow(Mob mob) {
        InteractionHand hand = crossbowHand(mob);
        if (hand != null) CrossbowItem.setCharged(mob.getItemInHand(hand), false);
    }

    /** Called every tick for each summoned familiar: cooldowns and charged attacks. */
    public static void tick(Mob mob) {
        State s = STATES.get(mob);
        if (s == null || !(mob.level() instanceof ServerLevel level)) return;
        if (s.meleeCooldown > 0) s.meleeCooldown--;
        if (s.specialCooldown > 0) s.specialCooldown--;
        if (s.charge <= 0) return;
        s.charge--;
        LivingEntity t = s.chargeTarget;
        boolean targetOk = t != null && t.isAlive() && t.level() == mob.level();

        switch (kind(mob)) {
            case CREEPER -> {
                Creeper creeper = (Creeper) mob;
                if (!targetOk || mob.distanceToSqr(t) > 7 * 7) { // target escaped: defuse
                    creeper.setSwellDir(-1);
                    s.charge = 0;
                    return;
                }
                // Detonate before vanilla's own fuse would (which would kill the creeper).
                if (creeper.getSwelling(1.0f) >= 0.8f || s.charge == 0) {
                    s.charge = 0;
                    creeperBlast(level, creeper);
                }
            }
            case WARDEN -> {
                if (s.charge == 0 && targetOk && mob.distanceTo(t) <= 20.0 && mob.hasLineOfSight(t)) sonicBoom(level, mob, t);
            }
            case GHAST -> {
                if (s.charge == 0) {
                    ((Ghast) mob).setCharging(false);
                    if (targetOk) ghastFireball(level, (Ghast) mob, t);
                }
            }
            default -> s.charge = 0;
        }
    }

    /** Aborts a special attack that is charging (creeper fuse, warden sonic boom, ghast fireball). */
    public static void cancelCharge(Mob mob) {
        State s = STATES.get(mob);
        if (s == null || s.charge <= 0) return;
        s.charge = 0;
        s.chargeTarget = null;
        if (mob instanceof Creeper creeper) creeper.setSwellDir(-1);
        if (mob instanceof Ghast ghast) ghast.setCharging(false);
    }

    private static void startCharge(State s, LivingEntity t, int ticks) {
        s.charge = ticks;
        s.chargeTarget = t;
    }

    private static void melee(Mob mob, LivingEntity t) {
        mob.swing(InteractionHand.MAIN_HAND);
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            mob.doHurtTarget(t);
        } else {
            // Mobs without an attack attribute (passive animals) still deal a little damage.
            t.hurt(mob.damageSources().mobAttack(mob), 2.0f);
        }
    }

    // ------------------------------------------------------------------ special attacks

    private static void sonicBoom(ServerLevel level, Mob warden, LivingEntity t) {
        Vec3 from = warden.position().add(0.0, 1.6, 0.0);
        Vec3 diff = t.getEyePosition().subtract(from);
        Vec3 dir = diff.normalize();
        for (int i = 1; i < Mth.floor(diff.length()) + 7; i++) {
            Vec3 p = from.add(dir.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        warden.playSound(SoundEvents.WARDEN_SONIC_BOOM, 3.0f, 1.0f);
        t.hurt(level.damageSources().sonicBoom(warden), 10.0f);
        double resist = t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        double vertical = 0.5 * (1.0 - resist);
        double horizontal = 2.5 * (1.0 - resist);
        t.push(dir.x * horizontal, dir.y * vertical, dir.z * horizontal);
    }

    private static void creeperBlast(ServerLevel level, Creeper creeper) {
        creeper.setSwellDir(-1);
        float radius = creeper.isPowered() ? 6.0f : 3.0f;
        level.explode(creeper, creeper.getX(), creeper.getY(), creeper.getZ(), radius, Level.ExplosionInteraction.MOB);
        if (!Config.CREEPER_SURVIVES.get()) creeper.kill(); // becomes a fallen familiar (ghost)
    }

    private static void ghastFireball(ServerLevel level, Ghast ghast, LivingEntity t) {
        Vec3 view = ghast.getViewVector(1.0f);
        double x = ghast.getX() + view.x * 4.0;
        double y = ghast.getY(0.5) + 0.5;
        double z = ghast.getZ() + view.z * 4.0;
        level.levelEvent(null, 1016, ghast.blockPosition(), 0); // ghast shoot sound
        Projectiles.largeFireball(level, ghast, t.getX() - x, t.getY(0.5) - y, t.getZ() - z, ghast.getExplosionPower(), x, y, z);
    }

    private static void blazeBurst(ServerLevel level, Mob blaze, LivingEntity t) {
        double dx = t.getX() - blaze.getX();
        double dy = t.getY(0.5) - blaze.getY(0.5);
        double dz = t.getZ() - blaze.getZ();
        double spread = Math.sqrt(Math.sqrt(blaze.distanceTo(t))) * 0.5;
        if (!blaze.isSilent()) level.levelEvent(null, 1018, blaze.blockPosition(), 0);
        for (int i = 0; i < 3; i++) {
            Projectiles.smallFireball(level, blaze,
                    blaze.getRandom().triangle(dx, 2.297 * spread), dy, blaze.getRandom().triangle(dz, 2.297 * spread),
                    blaze.getX(), blaze.getY(0.5) + 0.5, blaze.getZ());
        }
    }

    private static void evokerFangs(ServerLevel level, Mob evoker, LivingEntity t) {
        double minY = Math.min(t.getY(), evoker.getY());
        double maxY = Math.max(t.getY(), evoker.getY()) + 1.0;
        float angle = (float) Mth.atan2(t.getZ() - evoker.getZ(), t.getX() - evoker.getX());
        for (int i = 0; i < 16; i++) {
            double d = 1.25 * (i + 1);
            spawnFang(level, evoker, evoker.getX() + Mth.cos(angle) * d, evoker.getZ() + Mth.sin(angle) * d, minY, maxY, angle, i);
        }
    }

    private static void spawnFang(ServerLevel level, Mob evoker, double x, double z, double minY, double maxY, float angle, int delay) {
        BlockPos pos = BlockPos.containing(x, maxY, z);
        int floor = Mth.floor(minY) - 1;
        while (pos.getY() >= floor) {
            BlockPos below = pos.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)
                    && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                level.addFreshEntity(new EvokerFangs(level, x, pos.getY(), z, angle, delay, evoker));
                return;
            }
            pos = below;
        }
    }
}

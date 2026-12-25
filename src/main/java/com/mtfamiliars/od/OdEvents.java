package com.mtfamiliars.od;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * NeoForge 1.21.1 hooks for Od flow. Jump height, safe fall, fall damage, step height and mining speed are real
 * attributes in 1.21.1 (see OdAttributes), so only the head effects and the armour cap need events here.
 */
public final class OdEvents {
    private OdEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.NORMAL, false, PlayerTickEvent.Post.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) {
                OdManager.tick(sp);
                com.mtfamiliars.compat.CaliburnCompat.tick(sp);
                // Clean up leftover Tangible Boundary blocks whose boundary no longer exists (every 5 s, staggered).
                if ((sp.tickCount + sp.getId()) % 100 == 0) com.mtfamiliars.compat.TangibleWall.sweepOrphans(sp.serverLevel(), sp);
            }
        });
        // Caliburn damage cap: clamp after Mahou Tsukai's own attack handling and before the beam fires.
        bus.addListener(EventPriority.LOWEST, false, net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class, e -> {
            if (!e.getEntity().level().isClientSide)
                com.mtfamiliars.compat.CaliburnCompat.clamp(e.getEntity().getMainHandItem(), e.getEntity(), net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        });
        bus.addListener(EventPriority.HIGHEST, false, net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Stop.class, e -> {
            if (!e.getEntity().level().isClientSide) com.mtfamiliars.compat.CaliburnCompat.clamp(e.getItem(), null, null);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdManager.onLogin(sp);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdManager.onLogout(sp);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerRespawnEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdManager.onRespawn(sp);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdManager.onRespawn(sp);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.StartTracking.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdManager.onStartTracking(sp, e.getTarget());
        });
        bus.addListener(EventPriority.NORMAL, false, ServerStoppedEvent.class, e -> {
            OdManager.clearRuntime();
            OdCrater.clear();
            com.mtfamiliars.compat.TangibleWall.clear();
            com.mtfamiliars.compat.StaffProjectiles.clear();
        });
        // Tangible boundary = true wall (see TangibleWall).
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.tick.LevelTickEvent.Post.class, e -> {
            if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
                com.mtfamiliars.compat.TangibleWall.tickLevel(sl);
                com.mtfamiliars.compat.StaffProjectiles.tickLevel(sl);
            }
        });
        // Staff of Explosive Od Condensation: AOE projectiles detonate after 50 blocks / when frozen (StaffProjectiles).
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, e ->
                com.mtfamiliars.compat.StaffProjectiles.onJoin(e.getEntity()));
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.EntityTeleportEvent.class, e -> {
            if (e instanceof net.neoforged.neoforge.event.entity.EntityTeleportEvent.TeleportCommand
                    || e instanceof net.neoforged.neoforge.event.entity.EntityTeleportEvent.SpreadPlayersCommand) return;
            if (!e.getEntity().level().isClientSide
                    && com.mtfamiliars.compat.TangibleWall.blocksTeleport(e.getEntity(), e.getTargetX(), e.getTargetY(), e.getTargetZ()))
                e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.level.BlockEvent.BreakEvent.class, e -> {
            if (e.getLevel() instanceof net.minecraft.world.level.Level lvl && com.mtfamiliars.compat.TangibleWall.isBorderBlock(lvl, e.getPos())
                    && (e.getPlayer() == null || !e.getPlayer().isCreative())) e.setCanceled(true);
        });
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.level.ExplosionEvent.Detonate.class, e ->
                e.getAffectedBlocks().removeIf(pos -> com.mtfamiliars.compat.TangibleWall.isBorderBlock(e.getLevel(), pos)));
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent.class, e -> {
            if (com.mtfamiliars.compat.TangibleWall.isBorderBlock(e.getEntity().level(), e.getPos())) e.setCanceled(true);
        });
        // Arms: bare-fist craters. Permission check for every crater block = the normal block break event.
        OdCrater.canBreak = (player, pos) -> !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(player.level(), pos, player.level().getBlockState(pos), player)).isCanceled();
        bus.addListener(EventPriority.LOWEST, false, net.neoforged.neoforge.event.level.BlockEvent.BreakEvent.class, e -> {
            if (!OdCrater.carving() && e.getPlayer() instanceof ServerPlayer sp) OdCrater.onBreak(sp, e.getPos());
        });
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class, e -> OdCrater.tick());

        // Hard landing crater.
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.living.LivingFallEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdImpact.onLand(sp, e.getDistance());
        });
        // Bare-fist punch shockwave.
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) OdImpact.onPunch(sp, e.getTarget());
        });
        // Head resistances + armour past vanilla's 20-point cap (this event runs before armour is applied).
        bus.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, e -> {
            if (!(e.getEntity() instanceof Player p) || p.level().isClientSide) return;
            DamageSource src = e.getSource();
            // Od fire protection: less fire / lava damage from 1,000 max mahou, none at all from 25,000.
            if (src.is(DamageTypeTags.IS_FIRE)) {
                double fire = OdManager.fireResist(p);
                if (fire >= 1.0) {
                    e.setCanceled(true);
                    return;
                }
                if (fire > 0) e.setAmount((float) (e.getAmount() * (1.0 - fire)));
            }
            boolean poison = (src.is(DamageTypes.MAGIC) && p.hasEffect(MobEffects.POISON)) || src.is(DamageTypes.WITHER);
            boolean frost = src.is(DamageTypes.FREEZE);
            e.setAmount(OdManager.adjustIncomingDamage(p, e.getAmount(), src.is(DamageTypeTags.BYPASSES_ARMOR), poison, frost));
        });
        // Gandr: at least min(10, its damage) to targets tough enough to survive its 100 cap.
        bus.addListener(EventPriority.LOWEST, false, net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre.class, e -> {
            float floor = com.mtfamiliars.compat.GandrCrater.damageFloor(e.getEntity(), e.getNewDamage());
            if (floor > e.getNewDamage()) e.setNewDamage(floor);
        });
        // Head: chance to shrug off harmful effects.
        bus.addListener(EventPriority.LOW, false, MobEffectEvent.Applicable.class, e -> {
            if (!(e.getEntity() instanceof Player p) || p.level().isClientSide) return;
            MobEffectInstance inst = e.getEffectInstance();
            if (inst == null || inst.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) return;
            if (OdManager.resistsAilment(p)) e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
    }
}

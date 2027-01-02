package com.mtfamiliars.familiar;

import com.mtfamiliars.Config;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import com.mtfamiliars.network.Network;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.UUID;

public final class FamiliarEvents {
    private FamiliarEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGH, false, PlayerInteractEvent.EntityInteract.class, FamiliarEvents::onEntityInteract);
        bus.addListener(EventPriority.HIGH, false, PlayerInteractEvent.RightClickBlock.class, FamiliarEvents::onRightClickBlock);
        bus.addListener(EventPriority.LOWEST, false, net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class,
                e -> com.mtfamiliars.compat.CaliburnFix.onAttack(e.getEntity(), e.getTarget()));
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.tick.ServerTickEvent.Post.class,
                e -> com.mtfamiliars.compat.CaliburnFix.afterTick());
        bus.addListener(EventPriority.NORMAL, false, net.neoforged.neoforge.event.RegisterCommandsEvent.class,
                e -> { com.mtfamiliars.compat.MaxMahouRate.registerCommand(e.getDispatcher()); com.mtfamiliars.od.OdFlowSwitch.registerCommand(e.getDispatcher()); com.mtfamiliars.od.OdRegenScale.registerCommand(e.getDispatcher()); });
        // Familiarise scroll slotted in a Mahou Tsukai Mystic Code: cast it when the Mystic Code is released.
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Stop.class, e -> {
            if (com.mtfamiliars.compat.MysticCodeCompat.onRelease(e.getEntity(), e.getItem())) e.setCanceled(true);
        });
        bus.addListener(EventPriority.LOWEST, false, LivingDeathEvent.class, FamiliarEvents::onDeath);
        bus.addListener(EventPriority.NORMAL, false, LivingDropsEvent.class, FamiliarEvents::onDrops);
        bus.addListener(EventPriority.NORMAL, false, LivingExperienceDropEvent.class, FamiliarEvents::onXp);
        bus.addListener(EventPriority.NORMAL, false, EntityJoinLevelEvent.class, FamiliarEvents::onJoin);
        bus.addListener(EventPriority.NORMAL, false, EntityLeaveLevelEvent.class, FamiliarEvents::onLeave);
        bus.addListener(EventPriority.NORMAL, false, LivingChangeTargetEvent.class, FamiliarEvents::onChangeTarget);
        bus.addListener(EventPriority.NORMAL, false, LivingChangeTargetEvent.class, FamiliarEvents::onTargetGhost);
        bus.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, FamiliarEvents::onAttacked);
        bus.addListener(EventPriority.HIGH, false, LivingIncomingDamageEvent.class, FamiliarEvents::onFriendlyFire);
        // Familiar levels: every hit a familiar deals (melee, projectile, explosion, fangs...) scales with its level.
        bus.addListener(EventPriority.NORMAL, false, LivingIncomingDamageEvent.class, e -> {
            float mult = FamiliarManager.levelDamageMultiplier(e.getSource());
            if (mult != 1.0f) e.setAmount(e.getAmount() * mult);
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerTickEvent.Post.class, FamiliarEvents::onPlayerTick);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, FamiliarEvents::onLogin);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedOutEvent.class, FamiliarEvents::onLogout);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerRespawnEvent.class, FamiliarEvents::onRespawn);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerChangedDimensionEvent.class, FamiliarEvents::onChangedDimension);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.StartTracking.class, FamiliarEvents::onStartTracking);
        bus.addListener(EventPriority.NORMAL, false, EntityTickEvent.Pre.class, e -> {
            FamiliarManager.sunProof(e.getEntity());
            if (com.mtfamiliars.familiar.ai.BossController.onEntityTick(e.getEntity())) e.setCanceled(true);
        });
        bus.addListener(EventPriority.NORMAL, false, ServerStoppedEvent.class, e -> FamiliarManager.clearRuntime());
        // Ender Dragon familiar fireballs: fly through the dragon and friends, splash damage where they land.
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.ProjectileImpactEvent.class, e -> {
            if (com.mtfamiliars.familiar.ai.DragonBreath.onImpact(e.getProjectile(), e.getRayTraceResult())) e.setCanceled(true);
        });
        // While projected, the invisible player hovering over the familiar must not vacuum up items / XP.
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre.class, e -> {
            if (FamiliarManager.isProjecting(e.getPlayer().getUUID())) e.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE);
        });
        bus.addListener(EventPriority.HIGH, false, net.neoforged.neoforge.event.entity.player.PlayerXpEvent.PickupXp.class, e -> {
            if (FamiliarManager.isProjecting(e.getEntity().getUUID())) e.setCanceled(true);
        });
    }

    private static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        // Ghosts of fallen familiars: shift + right-click to revive (server knows via tag, client via GhostMark packet).
        boolean ghost = event.getLevel().isClientSide
                ? com.mtfamiliars.client.ClientGhosts.isGhost(event.getTarget().getId())
                : FamiliarManager.isGhost(event.getTarget());
        if (ghost && event.getTarget() instanceof Mob ghostMob) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer sp) {
                FamiliarManager.onGhostInteract(sp, ghostMob);
            }
            return;
        }
        ItemStack stack = event.getItemStack();
        // Empty hand on your own flying familiar: ride it.
        if (stack.isEmpty() && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && event.getEntity() instanceof ServerPlayer rider && mountTarget(event.getTarget()) instanceof Mob mount
                && FamiliarManager.tryMount(rider, mount)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (!stack.is(ModItems.FAMILIARISE_SCROLL.get())) return;
        if (!(event.getTarget() instanceof Mob mob)) return;
        // Stop the mob's own interaction (trading, mounting...) on both sides.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getEntity() instanceof ServerPlayer sp) {
            FamiliarManager.tryFamiliarise(sp, mob, stack);
        }
    }

    /** Mahou Tsukai blood circle with Spell Cloth + 2 Powdered Gold + 1 Powdered Eye -> Familiarise scroll. */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        // Crouch + right-click a Tangible Boundary or Spawn circle (anything in hand): change its size / settings.
        if (com.mtfamiliars.compat.TangibleSize.onRightClick(event.getEntity(), event.getLevel(), event.getPos(), event.getHand())
                || com.mtfamiliars.block.SpawnCircleBlock.onCrouchClick(event.getEntity(), event.getLevel(), event.getPos(), event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (com.mtfamiliars.compat.ScrollRitual.onRightClickBlock(event.getEntity(), event.getLevel(), event.getPos(), event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide) FamiliarManager.onDeath(event.getEntity(), event.getSource());
    }

    private static void onDrops(LivingDropsEvent event) {
        if (!Config.SUMMONS_DROP_LOOT.get() && FamiliarManager.isSummonedFamiliar(event.getEntity())) event.setCanceled(true);
    }

    private static void onXp(LivingExperienceDropEvent event) {
        if (!Config.SUMMONS_DROP_LOOT.get() && FamiliarManager.isSummonedFamiliar(event.getEntity())) event.setCanceled(true);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!FamiliarManager.onJoin(event.getEntity())) event.setCanceled(true);
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        FamiliarManager.onLeave(event.getEntity());
    }

    /** Familiars never turn on their owner or on the owner's other familiars. */
    private static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null) return;
        // A player projected into a familiar is invisible and untouchable: nothing targets them.
        if (target instanceof ServerPlayer sp && FamiliarManager.isProjecting(sp.getUUID())) {
            event.setCanceled(true);
            return;
        }
        UUID owner = FamiliarManager.getOwner(event.getEntity());
        if (owner == null) return;
        if (target.getUUID().equals(owner) || FamiliarManager.isFamiliarOf(target, owner)) event.setCanceled(true);
    }

    /** Nobody targets a ghost. */
    private static void onTargetGhost(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target != null && FamiliarManager.isGhost(target)) event.setCanceled(true);
    }

    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer sp && FamiliarManager.isGhost(event.getTarget())) {
            Network.sendGhost(sp, event.getTarget().getId());
        }
    }

    /** Familiar explosions, fireballs, fangs etc. never hurt the owner or the owner's familiars. */
    private static void onFriendlyFire(LivingIncomingDamageEvent event) {
        if (FamiliarManager.isFriendlyFire(event.getEntity(), event.getSource())) event.setCanceled(true);
    }

    /** Remembers who attacked the owner (even if a shield blocked it) for DEFENSIVE / AGGRESSIVE familiars. */
    private static void onAttacked(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            FamiliarManager.recordAttacker(p, event.getSource().getEntity());
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            FamiliarManager.tickPlayer(sp);
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            FamiliarManager.recoverProjection(sp);
            FamiliarManager.sync(sp);
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) FamiliarManager.forgetPlayer(sp);
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) FamiliarManager.sync(sp);
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) FamiliarManager.onOwnerChangedDimension(sp);
    }

    /** Right-clicking any part of the Ender Dragon (head, neck, wings...) counts as clicking the dragon itself. */
    private static net.minecraft.world.entity.Entity mountTarget(net.minecraft.world.entity.Entity target) {
        if (target instanceof net.minecraft.world.entity.boss.EnderDragonPart part) return part.parentMob;
        return target;
    }
}

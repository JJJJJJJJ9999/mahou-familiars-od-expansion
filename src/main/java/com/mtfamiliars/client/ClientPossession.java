package com.mtfamiliars.client;

import com.mtfamiliars.familiar.FamiliarAction;
import com.mtfamiliars.network.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Client half of "Experience": the camera moves into the familiar, the player's own movement keys are
 * captured (and blocked) and forwarded to the server, which drives the familiar.
 */
public final class ClientPossession {
    private static int entityId = -1;
    private static float forward;
    private static float strafe;
    private static boolean jump;
    private static boolean sneak;
    private static int ticks;
    /** Ticks the familiar has been missing on the client (it may still be loading after the projection jump). */
    private static int missing;

    private ClientPossession() {}

    public static boolean active() {
        return entityId >= 0;
    }

    public static void start(int id) {
        Minecraft mc = Minecraft.getInstance();
        entityId = id;
        ticks = 0;
        missing = 0;
        if (mc.screen != null) mc.setScreen(null);
        if (mc.level != null) {
            Entity e = mc.level.getEntity(id);
            if (e != null) mc.setCameraEntity(e);
        }
    }

    public static void stopLocal() {
        Minecraft mc = Minecraft.getInstance();
        entityId = -1;
        forward = strafe = 0;
        jump = sneak = false;
        if (mc.player != null && mc.getCameraEntity() != mc.player) mc.setCameraEntity(mc.player);
    }

    @Nullable
    public static Entity entity() {
        Minecraft mc = Minecraft.getInstance();
        return active() && mc.level != null ? mc.level.getEntity(entityId) : null;
    }

    /** Called from the movement-input event: remember the keys, then zero them so the body stays still. */
    public static void captureInput(Input input) {
        forward = input.forwardImpulse;
        strafe = input.leftImpulse;
        jump = input.jumping;
        sneak = input.shiftKeyDown;
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    public static void tick(Minecraft mc) {
        if (!active()) return;
        if (mc.player == null || mc.level == null) {
            entityId = -1;
            return;
        }
        Entity e = mc.level.getEntity(entityId);
        if (e == null && mc.player.isAlive() && ++missing < 100) return; // wait for its chunk to arrive
        if (e == null || !e.isAlive() || !mc.player.isAlive()) {
            Network.sendAction(FamiliarAction.STOP_EXPERIENCE, null);
            stopLocal();
            return;
        }
        missing = 0;
        if (mc.getCameraEntity() != e) mc.setCameraEntity(e);
        // Keep the client copy facing where the player looks (server sends the same, this just removes lag).
        e.setYRot(mc.player.getYRot());
        e.setXRot(mc.player.getXRot());
        if (e instanceof LivingEntity le) le.setYHeadRot(mc.player.getYRot());

        Network.sendInput(forward, strafe, jump, sneak, mc.player.getYRot(), mc.player.getXRot());

        if (ticks++ % 20 == 0) {
            mc.gui.setOverlayMessage(Component.translatable("msg.mahou_familiars.experiencing",
                    e.getDisplayName(), Keybinds.EXIT_EXPERIENCE.getTranslatedKeyMessage()), false);
        }
    }

    /** Left click while experiencing: the familiar attacks what it is looking at. */
    public static void attack() {
        Minecraft mc = Minecraft.getInstance();
        Entity self = entity();
        if (self == null || mc.player == null) return;
        Vec3 eye = self.getEyePosition();
        Vec3 look = mc.player.getViewVector(1.0f);
        Entity hit = pick(self, eye, look, 24.0, e -> e != mc.player && !ClientGhosts.isGhost(e.getId()));
        if (hit != null) Network.sendPossessAttack(hit.getId());
    }

    /** Ray-cast for the first entity along a line, stopping at blocks. */
    @Nullable
    public static Entity pick(Entity from, Vec3 eye, Vec3 look, double range, Predicate<Entity> filter) {
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = from.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
        double maxSqr = block.getType() != HitResult.Type.MISS ? block.getLocation().distanceToSqr(eye) : range * range;
        AABB box = from.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(from, eye, end, box,
                e -> !e.isSpectator() && e.isPickable() && e != from && filter.test(e), maxSqr);
        return hit == null ? null : hit.getEntity();
    }
}

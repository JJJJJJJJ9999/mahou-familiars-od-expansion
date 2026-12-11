package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Makes Mahou Tsukai's Tangible Boundary a true wall.
 * <ul>
 *   <li>Its border blocks can't be broken by anyone in survival, by explosions or by mobs (vanilla or modded). If
 *       something deletes one anyway (some modded mobs remove blocks directly), it's put back within a tick.</li>
 *   <li>Mobs walking or flying into the border from outside are frozen in place (speed wiped, pathfinding stopped)
 *       and pushed back away from it. Anything trapped inside is frozen and pushed back inwards whenever it
 *       reaches the border, so it can't push or clip its way out.</li>
 *   <li>Teleporting across the border (enderman blinks, ender pearls, chorus fruit), in or out, is cancelled.</li>
 * </ul>
 * The boundary's caster and everyone on its whitelist (contracted players and the caster's familiars, exactly as
 * Mahou Tsukai lets through), plus spectators, are left alone. Reflective: does nothing without Mahou Tsukai.
 */
public final class TangibleWall {
    /** How close to the border (blocks) something gets frozen and pushed. */
    private static final double BUFFER = 1.5;
    /** Push speed away from the border (blocks per tick). */
    private static final double PUSH = 0.35;
    /** A boundary not seen ticking for this long (unloaded, removed, switched off) stops counting. */
    private static final long STALE_TICKS = 40;

    private static final class Wall {
        final Level level;
        final BlockPos pos;
        final double cx, cy, cz;
        int radius;
        @Nullable UUID caster;
        Set<UUID> whitelist = new HashSet<>();
        Object tile;
        long seen;

        Wall(Level level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
            this.cx = pos.getX() + 0.5;
            this.cy = pos.getY() + 0.5;
            this.cz = pos.getZ() + 0.5;
        }

        /** Chebyshev distance from the centre in blocks; the border blocks sit at exactly {@code radius}. */
        double cheb(double x, double y, double z) {
            return Math.max(Math.abs(x - cx), Math.max(Math.abs(y - cy), Math.abs(z - cz)));
        }

        boolean inside(double x, double y, double z) {
            return cheb(x, y, z) < radius - 0.5;
        }
    }

    private static final Map<Level, Map<BlockPos, Wall>> WALLS = new HashMap<>();

    private static boolean tried;
    private static Class<?> tangibleClass;
    private static Block barrierBlock;
    private static Method shouldPerform;
    private static Method getRadius;
    private static Method getCasterUUID;
    private static Method getWhitelist;
    private static Method placeAllBarriers;

    private TangibleWall() {}

    private static boolean init() {
        if (tried) return tangibleClass != null;
        tried = true;
        try {
            Class<?> c = Class.forName("stepsword.mahoutsukai.tile.boundary.TangibleBoundaryMahoujinTileEntity");
            shouldPerform = c.getMethod("shouldIPerformBarrier");
            getRadius = c.getMethod("getBarrierRadius");
            getCasterUUID = c.getMethod("getCasterUUID");
            getWhitelist = c.getMethod("getWhitelist");
            placeAllBarriers = c.getMethod("placeAllBarriers", List.class);
            tangibleClass = c;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.info("Mahou Tsukai tangible boundary not found; its hard-wall upgrade is off");
        }
        return tangibleClass != null;
    }

    private static boolean isBarrierBlock(Block b) {
        if (barrierBlock != null) return b == barrierBlock;
        if (b.getClass().getName().equals("stepsword.mahoutsukai.block.spells.boundary.InvisibleBarrierBlock")) {
            barrierBlock = b;
            return true;
        }
        return false;
    }

    /** Called from the boundary tile entity's tick (see TangibleBoundaryTickMixin). */
    @SuppressWarnings("unchecked")
    public static void track(Object tile) {
        if (!(tile instanceof BlockEntity be) || !init() || !tangibleClass.isInstance(tile)) return;
        Level level = be.getLevel();
        if (level == null || level.isClientSide) return;
        BlockPos pos = be.getBlockPos().immutable();
        Map<BlockPos, Wall> walls = WALLS.computeIfAbsent(level, l -> new HashMap<>());
        try {
            if (!(Boolean) shouldPerform.invoke(tile)) {
                walls.remove(pos);
                return;
            }
            Wall w = walls.computeIfAbsent(pos, p -> new Wall(level, p));
            w.tile = tile;
            w.radius = (Integer) getRadius.invoke(tile);
            w.caster = (UUID) getCasterUUID.invoke(tile);
            if (w.seen == 0 || level.getGameTime() % 20 == 0) {
                Object wl = getWhitelist.invoke(tile); // includes contracts and the caster's familiars
                w.whitelist = wl instanceof Collection<?> c ? new HashSet<>((Collection<UUID>) c) : new HashSet<>();
            }
            w.seen = level.getGameTime();
        } catch (Throwable ignored) {
        }
    }

    private static boolean exempt(Wall w, Entity e) {
        if (e.isSpectator() || e instanceof ArmorStand) return true;
        UUID id = e.getUUID();
        // The stand-in body left during Familiar Magic: Experience counts as its owner, so it stays where it was
        // for the caster and anyone contracted with them.
        if (e instanceof com.mtfamiliars.entity.FamiliarBodyEntity body && body.getOwnerId() != null) id = body.getOwnerId();
        return id.equals(w.caster) || w.whitelist.contains(id);
    }

    // ------------------------------------------------------------------ every tick

    public static void tickLevel(ServerLevel level) {
        Map<BlockPos, Wall> walls = WALLS.get(level);
        if (walls == null || walls.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Wall> it = walls.values().iterator();
        while (it.hasNext()) {
            Wall w = it.next();
            if (now - w.seen > STALE_TICKS || w.radius <= 0) {
                it.remove();
                continue;
            }
            restoreBorder(level, w);
            double reach = w.radius + 0.5 + BUFFER + 2;
            AABB box = new AABB(w.cx - reach, w.cy - reach, w.cz - reach, w.cx + reach, w.cy + reach, w.cz + reach);
            for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof LivingEntity && x.isAlive())) {
                if (!exempt(w, e)) hold(w, e);
            }
        }
    }

    /** Puts back any border block that was deleted since the last tick. */
    private static void restoreBorder(ServerLevel level, Wall w) {
        int r = w.radius;
        List<BlockPos> missing = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = w.pos.getX(), y0 = w.pos.getY(), z0 = w.pos.getZ();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                boolean edgeXY = Math.abs(dx) == r || Math.abs(dy) == r;
                for (int dz = -r; dz <= r; dz += (edgeXY ? 1 : 2 * r)) {
                    m.set(x0 + dx, y0 + dy, z0 + dz);
                    if (!level.isLoaded(m)) continue;
                    if (level.getBlockState(m).isAir()) missing.add(m.immutable());
                }
            }
        }
        if (missing.isEmpty()) return;
        try {
            placeAllBarriers.invoke(w.tile, missing); // Mahou Tsukai's own placement (sets caster and whitelist)
        } catch (Throwable ignored) {
        }
    }

    /** Freezes something at the border and pushes it back: outwards if it's outside, inwards if it's inside. */
    private static void hold(Wall w, Entity e) {
        double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.5, z = e.getZ();
        double half = Math.max(e.getBbWidth(), e.getBbHeight()) * 0.5;
        double c = w.cheb(x, y, z);
        boolean inside = w.inside(x, y, z);
        double inner = w.radius - 0.5;
        double outer = w.radius + 0.5;

        boolean near;
        if (inside) near = c + half >= inner - BUFFER;
        else near = c - half <= outer + BUFFER;
        if (!near) return;

        // Which face of the cube it's at: the axis furthest from the centre.
        double dx = x - w.cx, dy = y - w.cy, dz = z - w.cz;
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        double nx = 0, ny = 0, nz = 0;
        if (ax >= ay && ax >= az) nx = Math.signum(dx);
        else if (az >= ay) nz = Math.signum(dz);
        else ny = Math.signum(dy);
        if (inside) {
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }

        // From outside, only mobs actually heading in are stopped; anything inside is always held in.
        if (!inside) {
            Vec3 v = e.getDeltaMovement();
            double towards = -(v.x * nx + v.y * ny + v.z * nz);
            boolean pathing = e instanceof Mob mob && mob.getNavigation().isInProgress();
            if (towards <= 0.003 && !pathing) return;
        }

        if (e instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setJumping(false);
        }
        e.setDeltaMovement(nx * PUSH, ny * PUSH + (ny == 0 ? 0.05 : 0), nz * PUSH);
        e.hurtMarked = true;
        e.fallDistance = 0;
    }

    // ------------------------------------------------------------------ teleports and the border blocks

    /** True if this teleport would carry a non-exempt entity across an active tangible boundary. */
    public static boolean blocksTeleport(Entity e, double tx, double ty, double tz) {
        Map<BlockPos, Wall> walls = WALLS.get(e.level());
        if (walls == null || walls.isEmpty()) return false;
        long now = e.level().getGameTime();
        double fy = e.getY() + e.getBbHeight() * 0.5;
        double ty2 = ty + e.getBbHeight() * 0.5;
        for (Wall w : walls.values()) {
            if (now - w.seen > STALE_TICKS || exempt(w, e)) continue;
            if (w.inside(e.getX(), fy, e.getZ()) != w.inside(tx, ty2, tz)) return true;
        }
        return false;
    }

    /** True if this is one of the Tangible Boundary's border blocks. */
    public static boolean isBorderBlock(Level level, BlockPos pos) {
        return init() && isBarrierBlock(level.getBlockState(pos).getBlock());
    }

    public static void clear() {
        WALLS.clear();
    }
}

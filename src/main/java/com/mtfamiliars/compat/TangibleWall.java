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
 *   <li>Position guard: every tick, after all entities have moved, anything that crossed the border anyway (mobs
 *       that move by setting their position and ignore collisions, like Don't Go Out's Dweller, noclipping or
 *       teleporting mobs) is put straight back where it was. Anything that suddenly appears inside an established
 *       boundary is thrown back out through the nearest wall.</li>
 *   <li>When the boundary's circle is broken, all its border blocks are removed, and leftover border blocks from
 *       boundaries that no longer exist are cleaned up around players.</li>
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
    /** Entities are tracked this far outside the border, so a jump straight inside from out here is caught. */
    private static final double TRACK_MARGIN = 32.0;
    /** A boundary younger than this treats whatever is inside it as trapped there, not as an intruder. */
    private static final long SETTLE_TICKS = 40;

    private static final class Wall {
        final Level level;
        final BlockPos pos;
        final double cx, cy, cz;
        int radius;
        @Nullable UUID caster;
        Set<UUID> whitelist = new HashSet<>();
        Object tile;
        long seen;
        long created = -1;
        /** Last known safe position of each nearby non-exempt entity: x, y, z, inside (1/0), last tick seen. */
        final Map<Integer, double[]> tracks = new HashMap<>();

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
    private static Method removeAllBarriers;
    private static java.lang.reflect.Field boundaryCircle;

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
            try {
                removeAllBarriers = c.getMethod("removeAllBarriers", BlockPos.class, int.class, Level.class);
            } catch (NoSuchMethodException e) {
                removeAllBarriers = c.getMethod("removeOwnedBarriers", BlockPos.class, int.class, Level.class); // 1.21.1
            }
            try {
                boundaryCircle = Class.forName("stepsword.mahoutsukai.tile.boundary.InvisibleBarrierBlockTileEntity").getField("boundaryCircle");
            } catch (Throwable ignored) {
                boundaryCircle = null;
            }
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
            if (w.created < 0) w.created = w.seen;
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
            // The circle was broken (its chunk is loaded but the boundary is gone): take the whole border down.
            if (level.isLoaded(w.pos) && !tangibleClass.isInstance(level.getBlockEntity(w.pos))) {
                tearDown(level, w);
                it.remove();
                continue;
            }
            if (now - w.seen > STALE_TICKS || w.radius <= 0) {
                it.remove();
                continue;
            }
            restoreBorder(level, w, now);
            double reach = w.radius + 0.5 + BUFFER + TRACK_MARGIN;
            AABB box = new AABB(w.cx - reach, w.cy - reach, w.cz - reach, w.cx + reach, w.cy + reach, w.cz + reach);
            for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof LivingEntity && x.isAlive())) {
                if (exempt(w, e)) continue;
                guard(w, e, now);
                hold(w, e);
            }
            w.tracks.values().removeIf(t -> now - (long) t[4] > 20);
        }
    }

    /**
     * Puts back deleted border blocks. Each tick checks a quarter of the wall (every slice is re-checked 5 times a
     * second), instead of every block of a big wall every tick. Nothing can slip through a gap meanwhile: the
     * border position guard stops anything crossing regardless of the blocks.
     */
    private static void restoreBorder(ServerLevel level, Wall w, long now) {
        int slice = (int) (now & 3);
        int r = w.radius;
        List<BlockPos> missing = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = w.pos.getX(), y0 = w.pos.getY(), z0 = w.pos.getZ();
        for (int dx = -r; dx <= r; dx++) {
            if (((dx + r) & 3) != slice) continue;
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

    /**
     * Position guard (runs after every entity has moved this tick): undo any crossing of the border, however it was
     * done, and throw out anything that appeared inside an established boundary without crossing.
     */
    private static void guard(Wall w, Entity e, long now) {
        double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.5, z = e.getZ();
        boolean inside = w.inside(x, y, z);
        double[] t = w.tracks.get(e.getId());
        if (t == null) {
            if (inside && now - w.created > SETTLE_TICKS && intruder(w, e)) {
                expel(w, e);
                inside = false;
            }
            w.tracks.put(e.getId(), new double[]{e.getX(), e.getY(), e.getZ(), inside ? 1 : 0, now});
            return;
        }
        boolean wasInside = t[3] > 0.5;
        if (inside != wasInside) {
            // Crossed the border since last tick (noclip, set its own position, teleported...): put it back.
            e.setPos(t[0], t[1], t[2]);
            freeze(e);
            t[4] = now;
            return;
        }
        t[0] = e.getX();
        t[1] = e.getY();
        t[2] = e.getZ();
        t[4] = now;
    }

    /**
     * Something new inside an established boundary is thrown out, unless it plausibly belongs there: animals and
     * villagers (bred or born inside), golems (built inside) and pets of the caster or someone on the whitelist.
     */
    private static boolean intruder(Wall w, Entity e) {
        if (e instanceof net.minecraft.world.entity.AgeableMob) return false;
        if (e instanceof net.minecraft.world.entity.animal.AbstractGolem) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity own) {
            UUID owner = own.getOwnerUUID();
            if (owner != null && (owner.equals(w.caster) || w.whitelist.contains(owner))) return false;
        }
        return true;
    }

    /** Moves an entity that is inside the boundary out through the nearest wall. */
    private static void expel(Wall w, Entity e) {
        double dx = e.getX() - w.cx, dy = e.getY() + e.getBbHeight() * 0.5 - w.cy, dz = e.getZ() - w.cz;
        double out = w.radius + 1.0 + Math.max(e.getBbWidth(), e.getBbHeight()) * 0.5;
        double nx = e.getX(), ny = e.getY(), nz = e.getZ();
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        if (ax >= ay && ax >= az) nx = w.cx + Math.signum(dx == 0 ? 1 : dx) * out;
        else if (az >= ay) nz = w.cz + Math.signum(dz == 0 ? 1 : dz) * out;
        else ny = w.cy + Math.signum(dy == 0 ? 1 : dy) * out - e.getBbHeight() * 0.5;
        e.setPos(nx, ny, nz);
        freeze(e);
    }

    private static void freeze(Entity e) {
        if (e instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setJumping(false);
        }
        e.setDeltaMovement(Vec3.ZERO);
        e.hurtMarked = true;
        e.fallDistance = 0;
    }

    /** Removes every border block of a boundary whose circle is gone. */
    private static void tearDown(ServerLevel level, Wall w) {
        try {
            removeAllBarriers.invoke(null, w.pos, w.radius, level);
        } catch (Throwable ignored) {
        }
        // Belt and braces: clear any border block still standing on the shell.
        int r = w.radius;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                boolean edgeXY = Math.abs(dx) == r || Math.abs(dy) == r;
                for (int dz = -r; dz <= r; dz += (edgeXY ? 1 : 2 * r)) {
                    m.set(w.pos.getX() + dx, w.pos.getY() + dy, w.pos.getZ() + dz);
                    if (level.isLoaded(m) && isBarrierBlock(level.getBlockState(m).getBlock())) {
                        level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        }
    }

    /**
     * Removes leftover border blocks near a player whose boundary circle no longer exists (from boundaries that were
     * broken before this fix). Only looks inside chunk sections that contain border blocks at all, so it's cheap.
     */
    public static void sweepOrphans(ServerLevel level, net.minecraft.server.level.ServerPlayer p) {
        if (!init() || boundaryCircle == null) return;
        int pcx = p.getBlockX() >> 4, pcz = p.getBlockZ() >> 4;
        int psy = p.getBlockY() >> 4;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = pcx - 2; cx <= pcx + 2; cx++) {
            for (int cz = pcz - 2; cz <= pcz + 2; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(cx, cz);
                net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    int sy = chunk.getSectionYFromSectionIndex(i);
                    if (Math.abs(sy - psy) > 2) continue;
                    net.minecraft.world.level.chunk.LevelChunkSection sec = sections[i];
                    if (sec.hasOnlyAir() || !sec.maybeHas(st -> isBarrierBlock(st.getBlock()))) continue;
                    for (int lx = 0; lx < 16; lx++) {
                        for (int ly = 0; ly < 16; ly++) {
                            for (int lz = 0; lz < 16; lz++) {
                                if (!isBarrierBlock(sec.getBlockState(lx, ly, lz).getBlock())) continue;
                                m.set((cx << 4) + lx, (sy << 4) + ly, (cz << 4) + lz);
                                if (isOrphan(level, m)) {
                                    level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean isOrphan(Level level, BlockPos pos) {
        try {
            BlockEntity be = level.getBlockEntity(pos);
            Object circle = be == null ? null : boundaryCircle.get(be);
            if (!(circle instanceof BlockPos c)) return true;
            if (!level.isLoaded(c)) return false; // can't tell yet
            return !tangibleClass.isInstance(level.getBlockEntity(c));
        } catch (Throwable t) {
            return false;
        }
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

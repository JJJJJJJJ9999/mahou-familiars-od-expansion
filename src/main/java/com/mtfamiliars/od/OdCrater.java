package com.mtfamiliars.od;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * Craters. Arms: breaking a block bare-handed (not sneaking) punches a cube-shaped dent into the surface. Landing
 * from a long fall with Od flow on leaves a bowl-shaped crater. The crater is
 * carved a slice at a time over the next ticks so even the biggest one (40 blocks across) doesn't freeze the
 * server. Unbreakable blocks, liquids and blocks with contents (chests, furnaces...) are left alone, every block
 * goes through the normal block-break permission check (claims, spawn protection), and crater blocks drop nothing.
 */
public final class OdCrater {
    /** Blocks examined per tick across all craters. */
    private static final int CHECKS_PER_TICK = 6000;
    /** Blocks removed per tick across all craters (lighting updates are the expensive part). */
    private static final int REMOVALS_PER_TICK = 900;

    /** A crater only takes blocks you could mine bare-handed in this many ticks (20 = 1 second). */
    private static final float MAX_BREAK_TICKS = 20.0f;

    /** Set per version: fires the loader's block break event; false if something (a claim mod...) cancelled it. */
    public static BiPredicate<ServerPlayer, BlockPos> canBreak = (p, pos) -> true;

    private static final List<Job> JOBS = new ArrayList<>();
    private static boolean carving;

    private OdCrater() {}

    /** True while craters are being carved, so the break hook doesn't start new craters from crater blocks. */
    public static boolean carving() {
        return carving;
    }

    /** Called when a player breaks a block. */
    public static void onBreak(ServerPlayer p, BlockPos pos) {
        if (carving || p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return;
        OdStats s = OdManager.activeStats(p);
        if (s == null) return;
        int size = s.craterSize();
        if (size < 2) return;
        Vec3 look = p.getViewVector(1.0f);
        Direction into = Direction.getNearest(look.x, look.y, look.z);
        JOBS.add(new CubeJob(p, p.serverLevel(), pos, into, size, true));
        p.serverLevel().playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.6f + size * 0.02f, 1.3f);
    }

    /** Punching a creature bare-handed: the same crater as breaking a block, starting where the creature is. */
    public static void onPunchEntity(ServerPlayer p, Entity target) {
        if (carving || p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return;
        OdStats s = OdManager.activeStats(p);
        if (s == null) return;
        int size = s.craterSize();
        if (size < 2) return;
        Vec3 look = p.getViewVector(1.0f);
        Direction into = Direction.getNearest(look.x, look.y, look.z);
        BlockPos origin = BlockPos.containing(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ());
        JOBS.add(new CubeJob(p, p.serverLevel(), origin, into, size, false));
    }

    /** Landing: a bowl-shaped crater under the player, {@code radius} blocks wide on each side, half as deep. */
    public static void landing(ServerPlayer p, double radius) {
        if (radius < 1.5) return;
        BlockPos centre = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        JOBS.add(new BowlJob(p, p.serverLevel(), centre, radius));
    }

    public static void tick() {
        if (JOBS.isEmpty()) return;
        int checks = CHECKS_PER_TICK;
        int removals = REMOVALS_PER_TICK;
        carving = true;
        try {
            Iterator<Job> it = JOBS.iterator();
            while (it.hasNext() && checks > 0 && removals > 0) {
                Job job = it.next();
                if (job.player.isRemoved() || job.player.level() != job.level) {
                    it.remove();
                    continue;
                }
                while (checks > 0 && removals > 0 && job.hasNext()) {
                    checks--;
                    BlockPos pos = job.next();
                    if (pos == null || pos.equals(job.skip)) continue;
                    if (!job.level.isLoaded(pos)) continue;
                    BlockState state = job.level.getBlockState(pos);
                    if (state.isAir() || state.getBlock() instanceof LiquidBlock) continue;
                    if (state.getDestroySpeed(job.level, pos) < 0) continue; // bedrock, barriers...
                    // Only blocks you could break bare-handed within about a second at your current mining speed
                    // (so obsidian only once your Arms make you fast enough).
                    if (state.getDestroyProgress(job.player, job.level, pos) * MAX_BREAK_TICKS < 1.0f) continue;
                    if (job.level.getBlockEntity(pos) != null) continue; // never wipe chests and machines
                    if (!canBreak.test(job.player, pos)) continue;
                    job.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                    removals--;
                }
                if (!job.hasNext()) it.remove();
            }
        } finally {
            carving = false;
        }
    }

    public static void clear() {
        JOBS.clear();
    }

    private abstract static class Job {
        final ServerPlayer player;
        final ServerLevel level;
        /** A block not to touch (the block the player broke themselves), or null. */
        final BlockPos skip;
        int i;
        int total;

        Job(ServerPlayer player, ServerLevel level, BlockPos skip) {
            this.player = player;
            this.level = level;
            this.skip = skip;
        }

        boolean hasNext() {
            return i < total;
        }

        /** Next position to clear, or null if this step of the walk is outside the shape. */
        abstract BlockPos next();
    }

    /** A size x size x size cube that starts at the broken block and goes into the surface. */
    private static final class CubeJob extends Job {
        final BlockPos origin;
        final Direction into;
        final Direction a;
        final Direction b;
        final int size;

        CubeJob(ServerPlayer player, ServerLevel level, BlockPos origin, Direction into, int size, boolean skipOrigin) {
            super(player, level, skipOrigin ? origin : null);
            this.origin = origin;
            this.into = into;
            Direction.Axis ax = into.getAxis();
            this.a = ax == Direction.Axis.X ? Direction.UP : Direction.EAST;
            this.b = ax == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
            this.size = size;
            this.total = size * size * size;
        }

        @Override
        BlockPos next() {
            int depth = i / (size * size);
            int rest = i % (size * size);
            int u = rest / size - size / 2;
            int v = rest % size - size / 2;
            i++;
            return origin.relative(into, depth).relative(a, u).relative(b, v);
        }
    }

    /** A bowl (half ellipsoid) under the landing point. */
    private static final class BowlJob extends Job {
        final BlockPos centre;
        final double r;
        final double depth;
        final int w;
        final int h;

        BowlJob(ServerPlayer player, ServerLevel level, BlockPos centre, double radius) {
            super(player, level, null);
            this.centre = centre;
            this.r = radius;
            this.depth = Math.max(1.0, radius * 0.5);
            this.w = (int) Math.ceil(radius) * 2 + 1;
            this.h = (int) Math.ceil(depth) + 1;
            this.total = w * w * h;
        }

        @Override
        BlockPos next() {
            int y = -(i / (w * w));
            int rest = i % (w * w);
            int x = rest / w - w / 2;
            int z = rest % w - w / 2;
            i++;
            double k = (x * x + z * z) / (r * r) + (y * y) / (depth * depth);
            return k <= 1.0 ? centre.offset(x, y, z) : null;
        }
    }
}

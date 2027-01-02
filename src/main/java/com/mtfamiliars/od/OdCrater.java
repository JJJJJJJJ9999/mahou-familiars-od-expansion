package com.mtfamiliars.od;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Craters. Arms: breaking a block (or hitting a creature), with or without a tool or block in hand, punches a half-sphere dent into the surface.
 * Landing from a long fall with Od flow on leaves a bowl-shaped crater. Gandr blasts a half-sphere too. The crater is
 * carved a slice at a time over the next ticks so even the biggest one doesn't freeze the server. Unbreakable
 * blocks, liquids and blocks with contents (chests, furnaces...) are left alone, and every block goes through the
 * normal block-break permission check (claims, spawn protection). Fist and landing craters give back every block
 * they remove as its item (so it can be placed again), gathered into stacks at the crater; Gandr's drop nothing.
 */
public final class OdCrater {
    /** Blocks examined per tick across all craters. */
    private static final int CHECKS_PER_TICK = 3000;
    /** Blocks removed per tick across all craters (lighting updates are the expensive part). */
    private static final int REMOVALS_PER_TICK = 300; // keeps block-change traffic to nearby players small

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
        if (carving || p.isShiftKeyDown()) return; // any item in hand works too; sneak to mine normally
        if (!OdManager.get(p).fistCraters) return; // switched off in the Od Flow menu
        OdStats s = OdManager.activeStats(p);
        if (s == null) return;
        int size = s.craterSize();
        if (size < 2) return;
        Vec3 look = p.getViewVector(1.0f);
        Direction into = Direction.getNearest(look.x, look.y, look.z);
        Job job = new DomeJob(p, p.serverLevel(), pos, into, size, true);
        job.drops = true;
        JOBS.add(job);
    }

    /** Punching a creature bare-handed: the same crater as breaking a block, starting where the creature is. */
    public static void onPunchEntity(ServerPlayer p, Entity target) {
        if (carving || p.isShiftKeyDown()) return; // any item in hand works too; sneak to mine normally
        if (!OdManager.get(p).fistCraters) return; // the Od Flow menu switch covers hits on creatures too
        OdStats s = OdManager.activeStats(p);
        if (s == null) return;
        int size = s.craterSize();
        if (size < 2) return;
        Vec3 look = p.getViewVector(1.0f);
        Direction into = Direction.getNearest(look.x, look.y, look.z);
        BlockPos origin = BlockPos.containing(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ());
        Job job = new DomeJob(p, p.serverLevel(), origin, into, size, false);
        job.drops = true;
        JOBS.add(job);
    }

    /**
     * Gandr: a half-sphere crater pointing along the shot, {@code size} blocks across at the impact (1 = just the block
     * hit). {@code caster} is who the claim / protection checks are made for.
     */
    public static void gandr(ServerPlayer caster, ServerLevel level, BlockPos origin, Direction into, int size) {
        if (size < 1) return;
        Job job = new DomeJob(caster, level, origin, into, size, false);
        job.gandr = true;
        JOBS.add(job);
    }

    /** Landing: a bowl-shaped crater under the player, {@code radius} blocks wide on each side, half as deep. */
    public static void landing(ServerPlayer p, double radius) {
        if (radius < 1.5) return;
        if (!OdManager.get(p).fallCraters) return; // switched off in the Od Flow menu
        BlockPos centre = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        Job job = new BowlJob(p, p.serverLevel(), centre, radius);
        job.drops = true;
        JOBS.add(job);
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
                    job.giveDrops();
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
                    if (job.gandr) {
                        // Gandr: everything except obsidian (and the block entity / liquid / unbreakable rules above)
                        if (state.is(net.minecraft.world.level.block.Blocks.OBSIDIAN)
                                || state.is(net.minecraft.world.level.block.Blocks.CRYING_OBSIDIAN)) continue;
                        if (com.mtfamiliars.compat.TangibleWall.isBorderBlock(job.level, pos)) continue;
                    } else if (state.getDestroyProgress(job.player, job.level, pos) * MAX_BREAK_TICKS < 1.0f) {
                        // Fists: only blocks you could break bare-handed within about a second at your current
                        // mining speed (so obsidian only once your Arms make you fast enough).
                        continue;
                    }
                    if (job.level.getBlockEntity(pos) != null) continue; // never wipe chests and machines
                    if (!canBreak.test(job.player, pos)) continue;
                    if (job.drops) job.collect(state);
                    job.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                    removals--;
                }
                if (!job.hasNext()) {
                    job.giveDrops();
                    it.remove();
                }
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
        /** Gandr's rules instead of the fist's (no mining-speed limit; obsidian spared). */
        boolean gandr;
        /** Give the removed blocks back as items (fists and landing). */
        boolean drops;
        final Map<Item, Integer> collected = new LinkedHashMap<>();
        int i;
        int total;

        Job(ServerPlayer player, ServerLevel level, BlockPos skip) {
            this.player = player;
            this.level = level;
            this.skip = skip;
        }

        /** Where the gathered items appear. */
        abstract BlockPos dropAt();

        /** The block itself, as its item (so it can be placed again); a door or tall plant counts once. */
        void collect(BlockState state) {
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return;
            Item item = state.getBlock().asItem();
            if (item == Items.AIR) return;
            collected.merge(item, 1, Integer::sum);
        }

        /** Drops everything collected as full stacks at the crater (a few item entities, not thousands). */
        void giveDrops() {
            if (collected.isEmpty()) return;
            BlockPos at = dropAt();
            for (Map.Entry<Item, Integer> en : collected.entrySet()) {
                int left = en.getValue();
                int max = Math.max(1, new ItemStack(en.getKey()).getMaxStackSize());
                while (left > 0) {
                    int n = Math.min(max, left);
                    left -= n;
                    ItemEntity drop = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, new ItemStack(en.getKey(), n));
                    drop.setDefaultPickUpDelay();
                    level.addFreshEntity(drop);
                }
            }
            collected.clear();
        }

        boolean hasNext() {
            return i < total;
        }

        /** Next position to clear, or null if this step of the walk is outside the shape. */
        abstract BlockPos next();
    }

    /**
     * A half-sphere dent pointing away from you: {@code size} blocks across at the block you hit, rounding off to a
     * point about half as deep.
     */
    private static final class DomeJob extends Job {
        final BlockPos origin;
        final Direction into;
        final Direction a;
        final Direction b;
        final double r2;
        final int reach;
        final int span;

        DomeJob(ServerPlayer player, ServerLevel level, BlockPos origin, Direction into, int size, boolean skipOrigin) {
            super(player, level, skipOrigin ? origin : null);
            this.origin = origin;
            this.into = into;
            Direction.Axis ax = into.getAxis();
            this.a = ax == Direction.Axis.X ? Direction.UP : Direction.EAST;
            this.b = ax == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
            double r = Math.max(0.5, size / 2.0);
            this.r2 = r * r;
            this.reach = (int) Math.floor(r);
            this.span = reach * 2 + 1;
            this.total = span * span * (reach + 1);
        }

        @Override
        BlockPos dropAt() {
            return origin;
        }

        @Override
        BlockPos next() {
            int layer = i / (span * span);
            int rest = i % (span * span);
            int u = rest / span - reach;
            int v = rest % span - reach;
            i++;
            if (u * u + v * v + layer * layer > r2) return null;
            return origin.relative(into, layer).relative(a, u).relative(b, v);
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
        BlockPos dropAt() {
            return centre;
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

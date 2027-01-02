package com.mtfamiliars.compat;

import com.mtfamiliars.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Spawn circle spawning, in a 40x40 block area around the circle, 3 blocks tall (the circle's level, one below and
 * one above). Each spawn picks a random spot there, lists every kind of creature that spot's biome (or structure)
 * can naturally have, modded creatures included, that suits the light there right now (monsters and bats in the
 * dark, animals in the light, water creatures in water), and spawns one of them, each kind equally likely. Up to
 * 16 spots are tried per spawn.
 */
public final class SpawnCircles {
    private static final int TRIES = 16;

    private SpawnCircles() {}

    public static final int HALF_WIDTH = 20;   // 40x40 blocks around the circle
    public static final int DARK = 7;          // light level at or below which it counts as dark

    /** How often the reachable area is re-checked (ticks), so new walls and opened gates are picked up. */
    private static final int REACH_REFRESH = 100;

    /**
     * Every spot in the circle's area a creature could walk, swim or fall to from the circle without passing through
     * blocks: walls, fences, fence gates, glass panes and closed doors all shut parts of the area off.
     */
    public static final class Reach {
        final long built;
        final int x0, y0, z0, w, h;
        final java.util.BitSet open;
        final int[] cells;

        Reach(long built, int x0, int y0, int z0, int w, int h, java.util.BitSet open, int[] cells) {
            this.built = built;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.w = w;
            this.h = h;
            this.open = open;
            this.cells = cells;
        }

        BlockPos pos(int idx) {
            int x = idx % w, rest = idx / w, z = rest % w, y = rest / w;
            return new BlockPos(x0 + x, y0 + y, z0 + z);
        }
    }

    /** Blocks a creature can be in: nothing solid there, and not standing on top of a fence or wall (1.5 tall). */
    private static boolean passable(ServerLevel level, BlockPos.MutableBlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        boolean openDoor = st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                && st.getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
        if (!openDoor && !st.getCollisionShape(level, pos).isEmpty()) return false;
        pos.move(0, -1, 0);
        boolean ok = true;
        if (level.isLoaded(pos)) {
            net.minecraft.world.level.block.state.BlockState below = level.getBlockState(pos);
            net.minecraft.world.phys.shapes.VoxelShape shape = below.getCollisionShape(level, pos);
            ok = shape.isEmpty() || shape.max(net.minecraft.core.Direction.Axis.Y) <= 1.0;
        }
        pos.move(0, 1, 0);
        return ok;
    }

    /** Flood fill from the circle through open blocks, staying inside the area. */
    private static Reach buildReach(ServerLevel level, BlockPos circle, int half, int height) {
        int w = half * 2;
        int lowOff = (height - 1) / 2;
        int x0 = circle.getX() - half, z0 = circle.getZ() - half, y0 = circle.getY() - lowOff;
        int size = w * w * height;
        java.util.BitSet seen = new java.util.BitSet(size);
        java.util.BitSet open = new java.util.BitSet(size);
        int[] queue = new int[size];
        int head = 0, tail = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int sx = circle.getX() - x0, sy = circle.getY() - y0, sz = circle.getZ() - z0;
        int start = sx + w * (sz + w * sy);
        seen.set(start);
        open.set(start); // the circle itself is walkable (it has no collision)
        queue[tail++] = start;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};
        while (head < tail) {
            int idx = queue[head++];
            int x = idx % w, rest = idx / w, z = rest % w, y = rest / w;
            for (int[] d : dirs) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (nx < 0 || nz < 0 || ny < 0 || nx >= w || nz >= w || ny >= height) continue;
                int n = nx + w * (nz + w * ny);
                if (seen.get(n)) continue;
                seen.set(n);
                m.set(x0 + nx, y0 + ny, z0 + nz);
                if (!passable(level, m)) continue;
                open.set(n);
                queue[tail++] = n;
            }
        }
        int[] cells = open.stream().toArray();
        return new Reach(level.getGameTime(), x0, y0, z0, w, height, open, cells);
    }

    /** @return true if a creature was spawned */
    public static boolean spawnOne(ServerLevel level, com.mtfamiliars.block.SpawnCircleBlockEntity be) {
        BlockPos circle = be.getBlockPos();
        int half = be.halfWidth();
        int height = be.height();
        // The creature cap counts everything around the circle's area.
        AABB area = new AABB(circle.getX() - half, circle.getY() - 16, circle.getZ() - half,
                circle.getX() + half, circle.getY() + 16, circle.getZ() + half);
        if (level.getEntitiesOfClass(Mob.class, area).size() >= Config.SPAWN_CIRCLE_MOB_CAP.get()) return false;
        Reach reach = be.reach;
        if (reach == null || level.getGameTime() - reach.built >= REACH_REFRESH) be.reach = reach = buildReach(level, circle, half, height);
        if (reach.cells.length == 0) return false;
        RandomSource random = level.random;
        for (int i = 0; i < TRIES; i++) {
            // A random spot creatures could get to from the circle: never behind a wall or fence.
            {
                BlockPos pos = reach.pos(reach.cells[random.nextInt(reach.cells.length)]);
                if (!level.isPositionEntityTicking(pos)) continue; // only where the server is simulating
                // Every kind of creature this spot's biome (or structure) has, that suits how light it is right
                // now and fits physically; then one of them, each kind equally likely.
                List<EntityType<?>> valid = spawnable(level, pos);
                while (!valid.isEmpty()) {
                    EntityType<?> type = valid.remove(random.nextInt(valid.size()));
                    if (spawnAt(level, type, pos, random)) return true;
                }
            }
        }
        return false;
    }

    /**
     * Every distinct creature type the biome or structure at {@code pos} can naturally have, in every category, that
     * suits the light there right now (sunlight follows the time of day; torches and lava count too):
     * monsters and bats only in the dark, animals only in the light, water creatures (fish, squid, axolotls, ...)
     * in water whatever the light. No difficulty-peaceful monsters.
     */
    private static List<EntityType<?>> spawnable(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        boolean dark = level.getMaxLocalRawBrightness(pos) <= DARK;
        boolean peaceful = level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL;
        List<EntityType<?>> out = new ArrayList<>();
        java.util.Set<EntityType<?>> seen = new java.util.HashSet<>();
        for (MobCategory cat : MobCategory.values()) {
            switch (cat) {
                case MISC -> { continue; }
                case MONSTER -> { if (!dark || peaceful) continue; }
                case AMBIENT -> { if (!dark) continue; }
                case CREATURE -> { if (dark) continue; }
                default -> { } // water creatures: placement below makes sure they're in water
            }
            for (MobSpawnSettings.SpawnerData d : level.getChunkSource().getGenerator()
                    .getMobsAt(biome, level.structureManager(), cat, pos).unwrap()) {
                EntityType<?> type = d.type;
                if (d.getWeight().asInt() <= 0 || !seen.add(type)) continue;
                if (fits(level, type, pos)) out.add(type);
            }
        }
        return out;
    }

    /**
     * Physically fits here: the right kind of spot for it (ground creatures on solid ground and not in liquid,
     * water creatures in water, ...) and room for its body. Its own picky rules (only on grass, only on sand, ...)
     * are not required, so creatures turn up on stone, ice and in caves too.
     */
    private static boolean fits(ServerLevel level, EntityType<?> type, BlockPos pos) {
        if (!type.canSummon()) return false;
        var placement = SpawnPlacements.getPlacementType(type);
        if (placement == SpawnPlacements.Type.ON_GROUND) {
            // Solid ground below (ice and packed ice included: vanilla only lets polar bears stand there),
            // not inside liquid.
            BlockPos below = pos.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) return false;
            if (!level.getFluidState(pos).isEmpty()) return false;
        } else if (placement == SpawnPlacements.Type.IN_WATER) {
            if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) return false;
        } else if (!NaturalSpawner.isSpawnPositionOk(SpawnPlacements.getPlacementType(type), level, pos, type)) {
            return false;
        }
        return level.noCollision(type.getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    private static boolean spawnAt(ServerLevel level, EntityType<?> type, BlockPos pos, RandomSource random) {
        Entity e = type.create(level);
        if (!(e instanceof Mob mob)) {
            if (e != null) e.discard();
            return false;
        }
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
        if (!mob.checkSpawnObstruction(level)) {
            mob.discard();
            return false;
        }
        net.minecraftforge.event.ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        return level.addFreshEntity(mob);
    }
}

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

    /** @return true if a creature was spawned */
    public static boolean spawnOne(ServerLevel level, BlockPos circle) {
        // The creature cap counts everything around the circle's area.
        AABB area = new AABB(circle.getX() - HALF_WIDTH, circle.getY() - 16, circle.getZ() - HALF_WIDTH,
                circle.getX() + HALF_WIDTH, circle.getY() + 16, circle.getZ() + HALF_WIDTH);
        if (level.getEntitiesOfClass(Mob.class, area).size() >= Config.SPAWN_CIRCLE_MOB_CAP.get()) return false;
        RandomSource random = level.random;
        for (int i = 0; i < TRIES; i++) {
            int x = circle.getX() - HALF_WIDTH + random.nextInt(HALF_WIDTH * 2);
            int z = circle.getZ() - HALF_WIDTH + random.nextInt(HALF_WIDTH * 2);
            // The 3-block-tall layer the circle sits in: its own level, one below and one above.
            int dy = random.nextInt(3) - 1;
            for (int k = 0; k < 3; k++) {
                BlockPos pos = new BlockPos(x, circle.getY() + (dy + k + 1) % 3 - 1, z);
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

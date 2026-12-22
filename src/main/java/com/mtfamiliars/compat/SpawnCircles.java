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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Spawn circle spawning, over the circle's chunk and the 8 chunks around it. Each spawn picks a random spot in that
 * area (on the surface, or anywhere underground, like natural spawning does), works out every kind of creature that
 * could naturally spawn there right now (everything the biome and any structure there allow, modded creatures
 * included, in every category: monsters, animals, bats, fish, squid, axolotls...) whose own spawn rules pass at that
 * spot (monsters need darkness, fish need water, ...), and spawns one of them, each kind equally likely. Up to 16
 * spots are tried per spawn.
 */
public final class SpawnCircles {
    private static final int TRIES = 16;

    private SpawnCircles() {}

    public static void spawnOne(ServerLevel level, BlockPos circle) {
        // The circle's own chunk and the 8 around it (a 3x3 chunk area, 48x48 blocks).
        ChunkPos centre = new ChunkPos(circle);
        AABB area = new AABB((centre.x - 1) * 16, level.getMinBuildHeight(), (centre.z - 1) * 16,
                (centre.x + 2) * 16, level.getMaxBuildHeight(), (centre.z + 2) * 16);
        // The creature cap counts the whole 9-chunk area.
        if (level.getEntitiesOfClass(Mob.class, area).size() >= Config.SPAWN_CIRCLE_MOB_CAP.get()) return;
        RandomSource random = level.random;
        for (int i = 0; i < TRIES; i++) {
            ChunkPos chunk = new ChunkPos(centre.x + random.nextInt(3) - 1, centre.z + random.nextInt(3) - 1);
            int x = chunk.getMinBlockX() + random.nextInt(16);
            int z = chunk.getMinBlockZ() + random.nextInt(16);
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            int y = random.nextBoolean() ? top : level.getMinBuildHeight() + random.nextInt(Math.max(1, top + 1 - level.getMinBuildHeight()));
            BlockPos pos = new BlockPos(x, y, z);
            if (!level.isPositionEntityTicking(pos)) continue; // only chunks the server is simulating
            // Every kind of creature that is allowed here AND whose spawn rules pass at this exact spot; then one of
            // them, each kind equally likely, so rare and modded creatures turn up as often as common ones.
            List<EntityType<?>> valid = spawnable(level, pos, random);
            while (!valid.isEmpty()) {
                EntityType<?> type = valid.remove(random.nextInt(valid.size()));
                if (spawnAt(level, type, pos, random)) return;
            }
        }
    }

    /** Every distinct creature type that may naturally spawn at {@code pos} right now, across all categories. */
    private static List<EntityType<?>> spawnable(ServerLevel level, BlockPos pos, RandomSource random) {
        Holder<Biome> biome = level.getBiome(pos);
        List<EntityType<?>> out = new ArrayList<>();
        java.util.Set<EntityType<?>> seen = new java.util.HashSet<>();
        for (MobCategory cat : MobCategory.values()) {
            if (cat == MobCategory.MISC) continue;
            for (MobSpawnSettings.SpawnerData d : level.getChunkSource().getGenerator()
                    .getMobsAt(biome, level.structureManager(), cat, pos).unwrap()) {
                EntityType<?> type = d.type;
                if (d.getWeight().asInt() <= 0 || !seen.add(type)) continue;
                if (canPlace(level, type, pos, random)) out.add(type);
            }
        }
        return out;
    }

    private static boolean canPlace(ServerLevel level, EntityType<?> type, BlockPos pos, RandomSource random) {
        if (!type.canSummon() || !NaturalSpawner.isSpawnPositionOk(SpawnPlacements.getPlacementType(type), level, pos, type)) return false;
        if (!SpawnPlacements.checkSpawnRules(type, level, MobSpawnType.NATURAL, pos, random)) return false;
        return level.noCollision(type.getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    private static boolean spawnAt(ServerLevel level, EntityType<?> type, BlockPos pos, RandomSource random) {
        Entity e = type.create(level);
        if (!(e instanceof Mob mob)) {
            if (e != null) e.discard();
            return false;
        }
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
        if (!mob.checkSpawnRules(level, MobSpawnType.NATURAL) || !mob.checkSpawnObstruction(level)) {
            mob.discard();
            return false;
        }
        net.minecraftforge.event.ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        return level.addFreshEntity(mob);
    }
}

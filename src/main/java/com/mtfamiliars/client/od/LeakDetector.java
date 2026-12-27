package com.mtfamiliars.client.od;

import com.mtfamiliars.od.LeakMode;
import com.mtfamiliars.od.OdManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Finds the creatures your Od Leak senses on your own game: every creature your game has loaded, invisible ones
 * included, plus any invisible creature the server reports that your game was never told about (InvisibleSense).
 * <ul>
 *   <li>On the game thread, every few ticks, it only copies down nearby creatures' ids, distances and colours
 *       (a quick pass, no allocation per creature).</li>
 *   <li>Sorting them nearest first and applying your limit happens on a background thread.</li>
 *   <li>The interval follows the automatic slowdown (OdPerf): every 2 ticks normally, up to every 12 when your
 *       frame rate is struggling.</li>
 * </ul>
 */
public final class LeakDetector {
    /** A finished pass: entity ids nearest first, with their colours. */
    /** {@code pos} holds x, y, z per entry for creatures your game doesn't have (from the server), else NaN. */
    private record Result(int[] ids, int[] colours, double[] pos, int count) {}

    private static final Result EMPTY = new Result(new int[0], new int[0], new double[0], 0);
    private static volatile Result result = EMPTY;
    private static float radius;
    private static int countdown;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Mahou Familiars Od Leak detector");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    // Snapshot buffers, reused (only touched on the game thread until handed to the worker).
    private static int[] snapIds = new int[64];
    private static int[] snapColours = new int[64];
    private static double[] snapDist = new double[64];

    private LeakDetector() {}

    public static float radius() {
        return radius;
    }

    public static int count() {
        return result.count;
    }

    public static int[] ids() {
        return result.ids;
    }

    public static int[] colours() {
        return result.colours;
    }

    /** x, y, z (feet) of entry {@code i} if your game doesn't have that creature, else NaN. */
    public static double[] positions() {
        return result.pos;
    }

    public static void clear() {
        result = EMPTY;
        radius = 0;
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || !OdClient.leaking()) {
            if (result != EMPTY || radius != 0) clear();
            return;
        }
        OdClient.Visual me = OdClient.visuals().get(mc.player.getId());
        long now = mc.level.getGameTime();
        float max = me != null ? me.leakRadius() : 0f;
        long start = me != null && me.leaking() ? me.leakStart() : now;
        // Grows ~20 blocks a second with the leak, up to your sensing range (20 blocks at 100 max mahou, 75 at 50,000).
        float range = (float) com.mtfamiliars.od.OdStats.espRange(OdClient.maxMahou);
        if (OdClientSettings.espRange > 0) range = Math.min(range, OdClientSettings.espRange); // your own shorter range (Od Flow menu)
        radius = Math.min(Math.min(max, range), 2f + (now - start));
        if (--countdown > 0) return;
        countdown = 2 + (int) Math.round((1.0 - OdPerf.quality()) * 12.5);
        if (BUSY.get()) return; // previous pass still sorting: skip this one

        double r2 = (double) radius * radius;
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        int n = 0;
        int[] ids = snapIds;
        int[] cols = snapColours;
        double[] dist = snapDist;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity) || e == mc.player || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand) continue;
            double dx = e.getX() - px, dy = e.getY() - py, dz = e.getZ() - pz;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > r2) continue;
            int c = colour(e);
            if (c < 0) continue;
            if (n == ids.length) {
                ids = Arrays.copyOf(ids, n * 2);
                cols = Arrays.copyOf(cols, n * 2);
                dist = Arrays.copyOf(dist, n * 2);
            }
            ids[n] = e.getId();
            cols[n] = c;
            dist[n] = d2;
            n++;
        }
        // Invisible creatures the server found that your game doesn't have at all (true invisibility).
        int live = n;
        List<OdClient.Marker> hidden = OdClient.markers();
        double[] ghost = new double[0];
        int g = 0;
        if (!hidden.isEmpty()) {
            ghost = new double[hidden.size() * 3];
            for (OdClient.Marker m : hidden) {
                if (mc.level.getEntity(m.id()) != null) continue; // already counted above
                double dx = m.x() - px, dy = m.y() - py, dz = m.z() - pz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > r2) continue;
                if (n == ids.length) {
                    ids = Arrays.copyOf(ids, n * 2);
                    cols = Arrays.copyOf(cols, n * 2);
                    dist = Arrays.copyOf(dist, n * 2);
                }
                ids[n] = m.id();
                cols[n] = m.colour();
                dist[n] = d2;
                ghost[g * 3] = m.x();
                ghost[g * 3 + 1] = m.y() + m.height() * 0.5;
                ghost[g * 3 + 2] = m.z();
                g++;
                n++;
            }
        }
        snapIds = ids;
        snapColours = cols;
        snapDist = dist;
        if (n == 0) {
            result = EMPTY;
            return;
        }
        final int count = n;
        final int[] fIds = Arrays.copyOf(ids, n);
        final int[] fCols = Arrays.copyOf(cols, n);
        final double[] fDist = Arrays.copyOf(dist, n);
        final double[] fPos = new double[n * 3];
        Arrays.fill(fPos, 0, live * 3, Double.NaN);
        System.arraycopy(ghost, 0, fPos, live * 3, g * 3);
        final int cap = OdClientSettings.espCap;
        BUSY.set(true);
        WORKER.execute(() -> {
            try {
                result = sort(fIds, fCols, fPos, fDist, count, cap);
            } catch (Throwable ignored) {
            } finally {
                BUSY.set(false);
            }
        });
    }

    /** Nearest first, then cut to your limit. Runs on the background thread. */
    private static Result sort(int[] ids, int[] cols, double[] pos, double[] dist, int n, int cap) {
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(dist[a], dist[b]));
        int keep = cap > 0 ? Math.min(cap, n) : n;
        int[] outIds = new int[keep];
        int[] outCols = new int[keep];
        double[] outPos = new double[keep * 3];
        for (int i = 0; i < keep; i++) {
            int o = order[i];
            outIds[i] = ids[o];
            outCols[i] = cols[o];
            System.arraycopy(pos, o * 3, outPos, i * 3, 3);
        }
        return new Result(outIds, outCols, outPos, keep);
    }

    /** Colour Od Leak shows this creature in, or -1 to leave it out. */
    private static int colour(Entity e) {
        if (e instanceof Player other) {
            OdClient.Visual v = OdClient.visuals().get(other.getId());
            if (v != null && v.flow() && v.mode() == LeakMode.NONE) return -1; // hiding their Od
            return OdManager.COLOR_PLAYER;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (key != null && key.getNamespace().equals("mahou_familiars")) return -1; // body stand-ins
        if (key != null && !key.getNamespace().equals("minecraft")) return OdManager.COLOR_MODDED;
        if (e instanceof NeutralMob) return e instanceof Mob m && m.isAggressive() ? OdManager.COLOR_ENEMY : OdManager.COLOR_NEUTRAL;
        if (e instanceof Enemy) return OdManager.COLOR_ENEMY;
        return OdManager.COLOR_PEACEFUL;
    }
}

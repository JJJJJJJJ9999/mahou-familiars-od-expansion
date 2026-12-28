package com.mtfamiliars.familiar;

import com.mtfamiliars.Config;
import com.mtfamiliars.compat.MahouCompat;
import com.mtfamiliars.familiar.ai.BossController;
import com.mtfamiliars.familiar.ai.FamiliarAI;
import com.mtfamiliars.familiar.ai.FamiliarCombat;
import com.mtfamiliars.network.Network;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import com.mtfamiliars.entity.FamiliarBodyEntity;
import com.mtfamiliars.registry.ModEntities;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.GameType;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.*;

/**
 * All server-side familiar logic: binding with the scroll, turning deaths into parchments, summoning,
 * control-panel actions, attack orders and "experience" (remote control).
 */
public final class FamiliarManager {
    /** On a wild mob hit by the Familiarise scroll: uuid of the player who bound it. */
    public static final String TAG_BIND = "mtf_bind";
    /** On a summoned familiar: uuid of its owner. */
    public static final String TAG_OWNER = "mtf_owner";
    /** On a summoned familiar: id of its parchment (FamiliarRecord). */
    public static final String TAG_RECORD = "mtf_record";
    /** On the ghost of a fallen familiar (no AI, invulnerable, shown translucent to clients). */
    public static final String TAG_GHOST = "mtf_ghost";
    /** Original NoAI / NoGravity flags of a familiar that is being flown in Experience. */
    public static final String TAG_FLIGHT = "mtf_flight";

    private static final long ATTACKER_MEMORY_TICKS = 20 * 60;

    /** entity uuid -> input, for familiars currently being experienced. */
    private static final Map<UUID, PossessionInput> POSSESSED = new HashMap<>();
    /** player uuid -> entity uuid being experienced. */
    private static final Map<UUID, UUID> POSSESSING = new HashMap<>();
    /** owner uuid -> entity uuid signalled with the attack keybind (used by NEUTRAL familiars). */
    private static final Map<UUID, UUID> ORDERS = new HashMap<>();
    /** owner uuid -> (attacker uuid -> game time of last hit), used by DEFENSIVE / AGGRESSIVE familiars. */
    private static final Map<UUID, Map<UUID, Long>> ATTACKERS = new HashMap<>();

    private FamiliarManager() {}

    /** player uuid -> where their body was left while they experience a familiar. */
    private static final Map<UUID, Projection> PROJECTIONS = new HashMap<>();
    /** Keeps the chunks around a left-behind body loaded (and its guarding familiars ticking) while projected. */
    private static final TicketType<ChunkPos> BODY_TICKET =
            TicketType.create("mahou_familiars_body", Comparator.comparingLong(ChunkPos::toLong));
    private static final int BODY_TICKET_RADIUS = 3;

    /** Player tag remembering the body position, so a crash / disconnect mid-Experience still returns them. */
    public static final String TAG_PROJECTION = "mtf_projection";

    private static final class Projection {
        final ResourceKey<Level> dimension;
        final Vec3 pos;
        final float yaw;
        final float pitch;
        final boolean wasInvulnerable;
        final boolean wasMayfly;
        final boolean wasFlying;
        final GameType gameMode;
        @Nullable UUID body;

        Projection(ResourceKey<Level> dimension, Vec3 pos, float yaw, float pitch, boolean wasInvulnerable, boolean wasMayfly,
                   boolean wasFlying, GameType gameMode) {
            this.gameMode = gameMode;
            this.dimension = dimension;
            this.pos = pos;
            this.yaw = yaw;
            this.pitch = pitch;
            this.wasInvulnerable = wasInvulnerable;
            this.wasMayfly = wasMayfly;
            this.wasFlying = wasFlying;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Dim", dimension.location().toString());
            t.putDouble("X", pos.x);
            t.putDouble("Y", pos.y);
            t.putDouble("Z", pos.z);
            t.putFloat("Yaw", yaw);
            t.putFloat("Pitch", pitch);
            t.putBoolean("WasInvulnerable", wasInvulnerable);
            t.putBoolean("WasMayfly", wasMayfly);
            t.putBoolean("WasFlying", wasFlying);
            t.putString("GameMode", gameMode.getName());
            return t;
        }
    }

    /** owner uuid -> entity uuids of their familiars currently loaded in the world (used for MT boundary whitelists). */
    private static final Map<UUID, Set<UUID>> LOADED_FAMILIARS = new HashMap<>();

    /** Entity uuids of the owner's familiars currently in the world. */
    public static Set<UUID> familiarEntityIds(UUID owner) {
        Set<UUID> set = LOADED_FAMILIARS.get(owner);
        return set == null ? Set.of() : Set.copyOf(set);
    }

    private static void indexFamiliar(UUID owner, UUID entity, boolean present) {
        if (present) {
            LOADED_FAMILIARS.computeIfAbsent(owner, k -> new HashSet<>()).add(entity);
        } else {
            Set<UUID> set = LOADED_FAMILIARS.get(owner);
            if (set != null && set.remove(entity) && set.isEmpty()) LOADED_FAMILIARS.remove(owner);
        }
    }

    /** player uuid -> flying familiar they are riding. */
    private static final Map<UUID, UUID> MOUNTED = new HashMap<>();
    /** player uuid -> latest input while riding a flying familiar. */
    private static final Map<UUID, PossessionInput> MOUNT_INPUT = new HashMap<>();
    /** owner uuid -> (entity uuid -> game time it was stood down with the signal key on empty air). */
    private static final Map<UUID, Map<UUID, Long>> STOOD_DOWN = new HashMap<>();

    public static void clearRuntime() {
        PROJECTIONS.clear();
        LOADED_FAMILIARS.clear();
        MOUNTED.clear();
        MOUNT_INPUT.clear();
        STOOD_DOWN.clear();
        POSSESSED.clear();
        POSSESSING.clear();
        ORDERS.clear();
        ATTACKERS.clear();
    }

    public static FamiliarSavedData data(MinecraftServer server) {
        return FamiliarSavedData.get(server);
    }

    // ------------------------------------------------------------------ tags

    @Nullable
    private static UUID uuidTag(Entity e, String key) {
        CompoundTag t = e.getPersistentData();
        return t.hasUUID(key) ? t.getUUID(key) : null;
    }

    @Nullable public static UUID getOwner(Entity e) { return uuidTag(e, TAG_OWNER); }
    @Nullable public static UUID getRecordId(Entity e) { return uuidTag(e, TAG_RECORD); }
    @Nullable public static UUID getBinder(Entity e) { return uuidTag(e, TAG_BIND); }

    public static boolean isSummonedFamiliar(Entity e) {
        return getOwner(e) != null;
    }

    public static boolean isGhost(Entity e) {
        return e.getPersistentData().getBoolean(TAG_GHOST);
    }

    public static boolean isFamiliarOf(Entity e, UUID owner) {
        return owner.equals(getOwner(e));
    }

    public static boolean isBoss(Entity e) {
        return e instanceof EnderDragon || e instanceof WitherBoss || e.getType().is(Tags.EntityTypes.BOSSES);
    }

    // ------------------------------------------------------------------ capacity

    /** 6 slots + 1 per 3000 max mahou, capped at 15 (all configurable). */
    public static int capacity(ServerPlayer p) {
        int base = Config.BASE_SLOTS.get();
        int max = Config.MAX_SLOTS.get();
        int per = Config.MAHOU_PER_SLOT.get();
        long mahou = Math.max(0, MahouCompat.getMaxMahou(p));
        long cap = base + mahou / Math.max(1, per);
        return (int) Mth.clamp(cap, 1, max);
    }

    public static int usedSlots(FamiliarSavedData d, UUID player) {
        return d.records(player).size() + d.pendingCount(player);
    }

    // ------------------------------------------------------------------ binding

    /** Called when a player right-clicks a mob with the Familiarise scroll (server side). */
    public static void tryFamiliarise(ServerPlayer p, Mob target, ItemStack stack) {
        if (tryFamiliarise(p, target) && !p.getAbilities().instabuild) stack.shrink(1);
    }

    /**
     * Binds {@code target} to {@code p}. Returns true only when a creature was bound, which is the only case in which
     * a scroll should be used up. Consuming the scroll is left to the caller (held scroll, mystic code slot...).
     */
    public static boolean tryFamiliarise(ServerPlayer p, Mob target) {
        if (!target.isAlive()) return false;
        FamiliarSavedData d = data(p.server);
        // A binding that was cancelled while this creature was out of range: clear its leftover mark.
        if (getBinder(target) != null && !d.isPending(target.getUUID())) target.getPersistentData().remove(TAG_BIND);
        if (getOwner(target) != null || getBinder(target) != null) {
            msg(p, "already_bound", target.getDisplayName());
            return false;
        }
        int cap = capacity(p);
        if (usedSlots(d, p.getUUID()) >= cap) {
            // Inventory full: the scroll does nothing and is NOT consumed.
            msg(p, "inventory_full", cap);
            return false;
        }

        target.getPersistentData().putUUID(TAG_BIND, p.getUUID());
        target.setPersistenceRequired();
        d.addPending(target.getUUID(), p.getUUID(), target.getDisplayName().getString(),
                EntityType.getKey(target.getType()).toString());

        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.ENCHANT, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
                60, target.getBbWidth() * 0.6, target.getBbHeight() * 0.5, target.getBbWidth() * 0.6, 0.6);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1.0f, 0.8f);
        msg(p, "bound", target.getDisplayName());
        sync(p);
        return true;
    }

    /**
     * Familiarise cast from a Mahou Tsukai Mystic Code: binds the creature the player is looking at (up to 24 blocks,
     * through the parts of multi-part mobs). Returns true when a creature was bound.
     */
    public static boolean familiariseLookedAt(ServerPlayer p) {
        double range = 24.0;
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        double maxSqr = block.getType() != HitResult.Type.MISS ? block.getLocation().distanceToSqr(eye) : range * range;
        AABB box = p.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, end, box,
                x -> (x instanceof LivingEntity || x instanceof PartEntity<?>) && !x.isSpectator() && x.isPickable() && !isGhost(x),
                maxSqr);
        Entity e = hit == null ? null : hit.getEntity();
        if (e instanceof PartEntity<?> part) e = part.getParent();
        if (!(e instanceof Mob mob)) {
            msg(p, "mystic_code_no_target");
            return false;
        }
        return tryFamiliarise(p, mob);
    }

    // ------------------------------------------------------------------ lifecycle events

    public static void onDeath(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
        MinecraftServer server = entity.getServer();
        if (server == null || entity.level().isClientSide) return;
        FamiliarSavedData d = data(server);
        awardKill(d, entity, source);

        UUID binder = getBinder(entity);
        if (binder != null) {
            // A familiarised mob died (to anyone / anything): its parchment goes to the binder.
            entity.getPersistentData().remove(TAG_BIND);
            if (d.removePending(entity.getUUID()) == null) return; // its binding was cancelled
            FamiliarRecord r = FamiliarRecord.fromDeath(entity);
            d.records(binder).add(r);
            d.setDirty();
            ServerPlayer owner = server.getPlayerList().getPlayer(binder);
            if (owner != null) {
                owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 1.0f);
                msg(owner, "parchment_gained", r.name);
                sync(owner);
            }
            return;
        }

        UUID ownerId = getOwner(entity);
        UUID recordId = getRecordId(entity);
        if (ownerId != null && recordId != null) {
            stopPossessionOfEntity(server, entity.getUUID());
            boolean wasGhost = isGhost(entity);
            FamiliarRecord r = d.find(ownerId, recordId);
            if (r != null && entity.getUUID().equals(r.activeEntity)) {
                r.onField = false;
                r.activeEntity = null;
                r.stash = null;
                r.dead = true;
                r.health = 0f;
                d.setDirty();
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            if (owner != null) {
                if (!wasGhost) msg(owner, "familiar_fallen", entity.getDisplayName());
                sync(owner);
            }
        }
    }

    /** @return false if the entity is a stale copy of a familiar and must not be added to the world. */
    public static boolean onJoin(Entity entity) {
        UUID ownerId = getOwner(entity);
        UUID recordId = getRecordId(entity);
        if (ownerId == null || recordId == null || !(entity instanceof Mob mob)) return true;
        MinecraftServer server = entity.getServer();
        if (server == null) return true;
        FamiliarSavedData d = data(server);
        FamiliarRecord r = d.find(ownerId, recordId);
        if (r == null || !r.onField || !entity.getUUID().equals(r.activeEntity)) {
            return false; // dismissed, released or re-summoned elsewhere
        }
        if (r.stash != null) {
            r.stash = null;
            d.setDirty();
        }
        indexFamiliar(ownerId, mob.getUUID(), true);
        if (!isGhost(mob) && FamiliarLevels.levelOf(mob) != r.level) FamiliarLevels.apply(mob, r.level);
        restoreFlight(mob); // saved while being flown (e.g. chunk unloaded / server stopped)
        if (isGhost(mob)) makeGhost(mob);
        else FamiliarAI.apply(mob);
        return true;
    }

    public static void onLeave(Entity entity) {
        Entity.RemovalReason reason = entity.getRemovalReason();
        MinecraftServer server = entity.getServer();
        if (reason == null || server == null) return;
        FamiliarSavedData d = data(server);

        if (reason == Entity.RemovalReason.DISCARDED && getBinder(entity) != null) {
            UUID binder = d.removePending(entity.getUUID());
            ServerPlayer p = binder == null ? null : server.getPlayerList().getPlayer(binder);
            if (p != null) sync(p);
        }

        UUID ownerId = getOwner(entity);
        UUID recordId = getRecordId(entity);
        if (ownerId == null || recordId == null) return;
        if (reason != Entity.RemovalReason.CHANGED_DIMENSION) indexFamiliar(ownerId, entity.getUUID(), false);
        FamiliarRecord r = d.find(ownerId, recordId);
        if (r == null || !entity.getUUID().equals(r.activeEntity)) return;

        switch (reason) {
            case UNLOADED_TO_CHUNK, UNLOADED_WITH_PLAYER -> {
                r.stash = FamiliarRecord.snapshot(entity);
                d.setDirty();
                stopPossessionOfEntity(server, entity.getUUID());
            }
            case DISCARDED -> {
                // e.g. despawned by peaceful difficulty or removed by a command
                rememberHealth(r, entity);
                r.onField = false;
                r.activeEntity = null;
                r.stash = null;
                d.setDirty();
                stopPossessionOfEntity(server, entity.getUUID());
                ServerPlayer p = server.getPlayerList().getPlayer(ownerId);
                if (p != null) sync(p);
            }
            default -> {
                // KILLED is handled by onDeath; CHANGED_DIMENSION keeps the same uuid in the new level.
            }
        }
    }

    // ------------------------------------------------------------------ sync

    public static void sync(ServerPlayer p) {
        FamiliarSavedData d = data(p.server);
        List<FamiliarEntry> list = new ArrayList<>();
        for (FamiliarRecord r : d.records(p.getUUID())) {
            FamiliarEntry e = r.toEntry();
            if (r.onField && !r.dead) {
                Mob mob = findActive(p.server, r);
                if (mob != null) {
                    e = new FamiliarEntry(e.id(), e.entityType(), e.name(), e.onField(), e.movement(), e.attack(), false,
                            mob.getHealth(), mob.getMaxHealth(), r.level, r.xp);
                }
            }
            list.add(e);
        }
        Network.sendSync(p, capacity(p), d.pendingCount(p.getUUID()), Config.REVIVE_COST.get(),
                MahouCompat.getStoredMahou(p), list);
        // The creatures you've familiarised but not yet defeated, by name, so you can cancel one.
        List<FamiliarSavedData.Pending> pend = d.pendingOf(p.getUUID());
        Network.sendOd(p, com.mtfamiliars.od.OdProtocol.build(com.mtfamiliars.od.OdProtocol.S_PENDING, buf -> {
            buf.writeVarInt(pend.size());
            for (FamiliarSavedData.Pending pe : pend) {
                buf.writeUUID(pe.entity());
                buf.writeUtf(pe.name(), 128);
                buf.writeUtf(pe.type(), 256);
            }
        }));
    }

    /** Cancels a familiarise binding you made: the creature is no longer marked, and its slot is free again. */
    public static void cancelPending(ServerPlayer p, UUID entity) {
        FamiliarSavedData d = data(p.server);
        FamiliarSavedData.Pending pe = d.pendingInfo(entity);
        if (pe == null || !p.getUUID().equals(d.pendingPlayer(entity))) return;
        d.removePending(entity);
        for (ServerLevel level : p.server.getAllLevels()) {
            Entity e = level.getEntity(entity);
            if (e != null) {
                e.getPersistentData().remove(TAG_BIND);
                level.sendParticles(ParticleTypes.SMOKE, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 20,
                        e.getBbWidth() * 0.4, e.getBbHeight() * 0.3, e.getBbWidth() * 0.4, 0.02);
                break;
            }
        }
        msg(p, "bind_cancelled", pe.name());
        sync(p);
    }

    // ------------------------------------------------------------------ actions

    public static void handleAction(ServerPlayer p, FamiliarAction action, @Nullable UUID recordId) {
        if (action == FamiliarAction.STOP_EXPERIENCE) {
            stopExperience(p, true);
            return;
        }
        FamiliarSavedData d = data(p.server);
        if (action.global()) {
            switch (action) {
                case SUMMON_ALL -> summonAll(p, d);
                case DISMISS_ALL -> dismissAll(p, d);
                case REVIVE_ALL -> reviveAll(p, d);
                default -> {}
            }
        } else if (recordId == null) {
            if (!action.bulk) return;
            List<FamiliarRecord> onField = new ArrayList<>();
            for (FamiliarRecord r : d.records(p.getUUID())) if (r.onField) onField.add(r);
            if (onField.isEmpty()) {
                msg(p, "none_on_field");
                return;
            }
            for (FamiliarRecord r : onField) apply(p, d, r, action, true);
            msg(p, "bulk." + action.name().toLowerCase(Locale.ROOT), onField.size());
        } else {
            FamiliarRecord r = d.find(p.getUUID(), recordId);
            if (r == null) return;
            apply(p, d, r, action, false);
        }
        d.setDirty();
        sync(p);
    }

    private static void apply(ServerPlayer p, FamiliarSavedData d, FamiliarRecord r, FamiliarAction a, boolean quiet) {
        switch (a) {
            case SUMMON -> summon(p, r);
            case DISMISS -> dismiss(p, r, true);
            case CALL_BACK -> callBack(p, r, quiet);
            case FOLLOW -> setMovement(p, r, MovementMode.FOLLOW, quiet);
            case STAY -> setMovement(p, r, MovementMode.STAY, quiet);
            case NEUTRAL -> setAttack(p, r, AttackMode.NEUTRAL, quiet);
            case DEFENSIVE -> setAttack(p, r, AttackMode.DEFENSIVE, quiet);
            case AGGRESSIVE -> setAttack(p, r, AttackMode.AGGRESSIVE, quiet);
            // EXCHANGE was removed (too powerful); requests for it are ignored.
            case EXPERIENCE -> startExperience(p, r);
            case RELEASE -> release(p, d, r);
            default -> {}
        }
    }

    private static void summon(ServerPlayer p, FamiliarRecord r) {
        if (r.onField) {
            // Already out somewhere: bring it here instead of duplicating it.
            callBack(p, r, false);
            return;
        }
        ServerLevel level = p.serverLevel();
        Mob mob = spawnFromTag(level, r.entityData, p.position(), p.getYRot());
        if (mob == null) {
            msg(p, "summon_failed", r.name);
            return;
        }
        mob.clearFire();
        mob.removeAllEffects();
        prepareSummon(mob, p.getUUID(), r);
        if (r.dead) makeGhost(mob);
        else applyStoredHealth(mob, r);
        Vec3 spot = safeSpotOr(level, mob, p.position());
        mob.moveTo(spot.x, spot.y, spot.z, p.getYRot(), 0f);
        if (!addToWorld(level, mob, r)) {
            msg(p, "summon_failed", r.name);
            return;
        }
        if (r.dead) {
            ghostEffects(level, spot);
            msg(p, "ghost_appears", r.name, Config.REVIVE_COST.get());
        } else {
            effects(level, spot);
            msg(p, "summoned", r.name);
        }
    }

    private static void dismiss(ServerPlayer p, FamiliarRecord r, boolean message) {
        Mob mob = findActive(p.server, r);
        r.onField = false;
        r.activeEntity = null;
        r.stash = null;
        if (mob != null) {
            rememberHealth(r, mob);
            stopPossessionOfEntity(p.server, mob.getUUID());
            effects((ServerLevel) mob.level(), mob.position());
            discardSummons(mob);
            mob.discard();
        }
        if (message) msg(p, "dismissed", r.name);
    }

    private static final Map<Class<?>, Method> SUMMONER_GETTERS = new HashMap<>();
    private static final Method NO_GETTER;
    static {
        Method m = null;
        try {
            m = Object.class.getMethod("hashCode");
        } catch (NoSuchMethodException ignored) {
        }
        NO_GETTER = m;
    }

    /**
     * Removes what this familiar summoned (an evoker's vexes and fangs, a modded summoner's minions, its arrows and
     * fireballs still in flight) when it's desummoned, so nothing it called stays behind without it.
     */
    static void discardSummons(Mob summoner) {
        if (!(summoner.level() instanceof ServerLevel level)) return;
        UUID id = summoner.getUUID();
        AABB box = summoner.getBoundingBox().inflate(96.0);
        for (Entity e : level.getEntities((Entity) null, box, x -> x != summoner && !(x instanceof Player)
                && !(x instanceof net.minecraft.world.entity.item.ItemEntity) && summonedBy(x, summoner, id))) {
            if (getOwner(e) != null || getBinder(e) != null) continue; // never another familiar
            e.discard();
        }
    }

    private static boolean summonedBy(Entity e, Mob summoner, UUID id) {
        if (e instanceof net.minecraft.world.entity.monster.Vex v && v.getOwner() == summoner) return true;
        if (e instanceof net.minecraft.world.entity.TraceableEntity t && t.getOwner() == summoner) return true;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && id.equals(o.getOwnerUUID())) return true;
        if (!(e instanceof Mob)) return false;
        // Modded summons: a public getOwner / getSummoner / getCaster / getMaster that returns the summoner.
        Method getter = SUMMONER_GETTERS.computeIfAbsent(e.getClass(), FamiliarManager::findSummonerGetter);
        if (getter == NO_GETTER) return false;
        try {
            Object o = getter.invoke(e);
            return o == summoner || id.equals(o);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Method findSummonerGetter(Class<?> c) {
        for (String name : new String[]{"getSummoner", "getOwner", "getCaster", "getMaster", "getSummonerUUID", "getOwnerUUID", "getOwnerId"}) {
            try {
                Method m = c.getMethod(name);
                Class<?> r = m.getReturnType();
                if (Entity.class.isAssignableFrom(r) || r == UUID.class) return m;
            } catch (Throwable ignored) {
            }
        }
        return NO_GETTER;
    }

    private static void release(ServerPlayer p, FamiliarSavedData d, FamiliarRecord r) {
        if (r.onField) dismiss(p, r, false);
        d.records(p.getUUID()).remove(r);
        msg(p, "released", r.name);
        if (!r.dead) releaseIntoWorld(p, r); // a fallen one has nothing to come back as
    }

    /** The released creature steps out in front of you, as an ordinary wild creature again. */
    private static void releaseIntoWorld(ServerPlayer p, FamiliarRecord r) {
        ServerLevel level = p.serverLevel();
        Vec3 look = Vec3.directionFromRotation(0f, p.getYRot());
        Vec3 front = p.position().add(look.scale(2.0 + 0.5 * 2.0));
        Mob mob = spawnFromTag(level, r.entityData, front, p.getYRot() + 180f);
        if (mob == null) return;
        CompoundTag t = mob.getPersistentData();
        FamiliarLevels.apply(mob, 1); // drops its level bonuses
        for (String k : new String[]{TAG_BIND, TAG_OWNER, TAG_RECORD, TAG_GHOST, TAG_FLIGHT, TAG_PROJECTION, FamiliarLevels.TAG_LEVEL}) t.remove(k);
        mob.setNoAi(false);
        mob.setNoGravity(false);
        cleanse(mob);
        applyStoredHealth(mob, r);
        // Right in front of you if it fits there, otherwise the nearest safe spot around that point.
        Vec3 front2 = Vec3.atBottomCenterOf(BlockPos.containing(front));
        Vec3 spot = isSafe(level, mob, BlockPos.containing(front)) ? front2 : safeSpotOr(level, mob, front);
        mob.moveTo(spot.x, spot.y, spot.z, p.getYRot() + 180f, 0f);
        mob.setYHeadRot(p.getYRot() + 180f);
        if (level.addFreshEntity(mob)) effects(level, spot);
    }

    /** "Call back": teleport the familiar to the owner right now (works across dimensions / unloaded chunks). */
    private static void callBack(ServerPlayer p, FamiliarRecord r, boolean quiet) {
        if (!r.onField) {
            if (!quiet) msg(p, "not_on_field", r.name);
            return;
        }
        ServerLevel level = p.serverLevel();
        Mob mob = findActive(p.server, r);
        if (mob != null && mob.level() == level) {
            effects(level, mob.position());
            Vec3 spot = safeSpotOr(level, mob, p.position());
            mob.getNavigation().stop();
            FamiliarCombat.setTarget(mob, null);
            mob.teleportTo(spot.x, spot.y, spot.z);
            mob.setDeltaMovement(Vec3.ZERO);
            mob.resetFallDistance();
            effects(level, spot);
        } else {
            CompoundTag snap;
            boolean fresh = false;
            if (mob != null) {
                snap = FamiliarRecord.snapshot(mob);
                stopPossessionOfEntity(p.server, mob.getUUID());
                r.activeEntity = null; // so the discard below is not treated as a dismissal
                discardSummons(mob);
                mob.discard();
            } else if (r.stash != null) {
                snap = r.stash;
            } else {
                snap = r.entityData;
                fresh = true;
            }
            Mob copy = spawnFromTag(level, snap, p.position(), p.getYRot());
            if (copy == null) {
                r.onField = false;
                r.activeEntity = null;
                msg(p, "summon_failed", r.name);
                return;
            }
            prepareSummon(copy, p.getUUID(), r);
            if (fresh) {
                if (r.dead) makeGhost(copy);
                else applyStoredHealth(copy, r);
            }
            Vec3 spot = safeSpotOr(level, copy, p.position());
            copy.moveTo(spot.x, spot.y, spot.z, p.getYRot(), 0f);
            if (!addToWorld(level, copy, r)) {
                msg(p, "summon_failed", r.name);
                return;
            }
            effects(level, spot);
        }
        if (!quiet) msg(p, "called_back", r.name);
    }

    private static void setMovement(ServerPlayer p, FamiliarRecord r, MovementMode mode, boolean quiet) {
        r.movement = mode;
        Mob mob = findActive(p.server, r);
        if (mob != null) mob.getNavigation().stop();
        if (!quiet) msg(p, "movement_set", r.name, Component.translatable(mode.translationKey()));
    }

    private static void setAttack(ServerPlayer p, FamiliarRecord r, AttackMode mode, boolean quiet) {
        r.attack = mode;
        Mob mob = findActive(p.server, r);
        if (mob != null) FamiliarCombat.setTarget(mob, null);
        if (!quiet) msg(p, "attack_set", r.name, Component.translatable(mode.translationKey()));
    }

    // ------------------------------------------------------------------ experience (remote control)

    private static void startExperience(ServerPlayer p, FamiliarRecord r) {
        Mob mob = findActive(p.server, r);
        if (mob == null) {
            msg(p, r.onField ? "not_reachable" : "not_on_field", r.name);
            return;
        }
        if (r.dead) {
            msg(p, "is_ghost", r.name);
            return;
        }
        if (mob.level() != p.level()) {
            msg(p, "other_dimension", r.name);
            return;
        }
        UUID previous = POSSESSING.remove(p.getUUID());
        if (previous != null) endPossession(p.server, previous, POSSESSED.remove(previous));

        PossessionInput input = new PossessionInput(p.getUUID(), p.getYRot(), p.getXRot());
        input.lastUpdate = p.serverLevel().getGameTime();
        if (FamiliarCombat.canFly(mob)) {
            pauseForFlight(mob);
            input.flying = true;
        }
        POSSESSING.put(p.getUUID(), mob.getUUID());
        POSSESSED.put(mob.getUUID(), input);
        FamiliarCombat.setTarget(mob, null);
        mob.getNavigation().stop();
        startProjection(p);
        Network.sendPossess(p, mob.getId());
        msg(p, input.flying ? "experience_start_fly" : "experience_start", r.name);
    }

    public static void stopExperience(ServerPlayer p, boolean message) {
        UUID entity = POSSESSING.remove(p.getUUID());
        if (entity != null) endPossession(p.server, entity, POSSESSED.remove(entity));
        endProjection(p);
        Network.sendPossess(p, -1);
        if (message && entity != null) msg(p, "experience_end");
    }

    /** Player disconnecting: drop runtime state without sending packets. */
    public static void forgetPlayer(ServerPlayer p) {
        UUID entity = POSSESSING.remove(p.getUUID());
        if (entity != null) endPossession(p.server, entity, POSSESSED.remove(entity));
        endProjection(p); // back into the body before the player is saved
        UUID mount = MOUNTED.remove(p.getUUID());
        MOUNT_INPUT.remove(p.getUUID());
        if (mount != null) {
            for (ServerLevel level : p.server.getAllLevels()) {
                if (level.getEntity(mount) instanceof Mob m) restoreFlight(m);
            }
        }
    }

    /** Restores a flown familiar's own AI and gravity. */
    private static void endPossession(MinecraftServer server, UUID entity, @Nullable PossessionInput in) {
        if (in == null || !in.flying) return;
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(entity) instanceof Mob mob) {
                restoreFlight(mob);
                return;
            }
        }
    }

    /** Fly a familiar directly: pause its own AI / flight control and gravity, remembering the original flags. */
    private static void pauseForFlight(Mob mob) {
        CompoundTag t = mob.getPersistentData();
        if (!t.contains(TAG_FLIGHT)) {
            CompoundTag saved = new CompoundTag();
            saved.putBoolean("NoAI", mob.isNoAi());
            saved.putBoolean("NoGravity", mob.isNoGravity());
            t.put(TAG_FLIGHT, saved);
        }
        FamiliarCombat.setTarget(mob, null);
        mob.getNavigation().stop();
        // Not the dragon: NoAI freezes it on the client (its own vanilla flight is skipped by a mixin instead).
        if (!(mob instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon)) mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setDeltaMovement(Vec3.ZERO);
    }

    /** Undo the flight flags (also called when a familiar loads that was saved mid-flight). */
    static void restoreFlight(Mob mob) {
        CompoundTag t = mob.getPersistentData();
        if (!t.contains(TAG_FLIGHT)) return;
        CompoundTag saved = t.getCompound(TAG_FLIGHT);
        mob.setNoAi(saved.getBoolean("NoAI"));
        mob.setNoGravity(saved.getBoolean("NoGravity"));
        t.remove(TAG_FLIGHT);
    }

    /** Direct flight while experiencing: W/A/S/D move horizontally, Space rises, Shift descends. */
    private static void flightTick(Mob mob, PossessionInput in) {
        boolean stale = mob.level().getGameTime() - in.lastUpdate > 10;
        float forward = stale ? 0 : in.forward;
        float strafe = stale ? 0 : in.strafe;
        int vertical = stale ? 0 : (in.jump ? 1 : 0) - (in.sneak ? 1 : 0);
        Vec3 wish = Vec3.directionFromRotation(0f, in.yaw).scale(forward)
                .add(Vec3.directionFromRotation(0f, in.yaw - 90f).scale(strafe))
                .add(0, vertical, 0);
        if (wish.lengthSqr() > 1.0) wish = wish.normalize();
        wish = wish.scale(Config.EXPERIENCE_FLY_SPEED.get() * FamiliarLevels.speedMultiplier(FamiliarLevels.levelOf(mob)));
        in.flightVelocity = in.flightVelocity.lerp(wish, 0.35);
        BossController.setFacing(mob, in.yaw); // handles the Ender Dragon's reversed model
        mob.setXRot(in.pitch);
        // A vex passes through walls while you fly it too, like it does on its own.
        boolean ghostly = mob instanceof net.minecraft.world.entity.monster.Vex;
        if (ghostly) mob.noPhysics = true;
        mob.move(MoverType.SELF, in.flightVelocity);
        if (ghostly) mob.noPhysics = false;
        mob.resetFallDistance();
        FamiliarCombat.tick(mob); // its goals are paused, so tick attack cooldowns / charges here
        if (in.attackCooldown > 0) in.attackCooldown--;
    }

    public static void stopPossessionOfEntity(MinecraftServer server, UUID entity) {
        PossessionInput in = POSSESSED.remove(entity);
        if (in == null) return;
        endPossession(server, entity, in);
        POSSESSING.remove(in.player);
        ServerPlayer p = server.getPlayerList().getPlayer(in.player);
        if (p != null) {
            endProjection(p);
            Network.sendPossess(p, -1);
            msg(p, "experience_end");
        }
    }

    @Nullable
    public static PossessionInput getPossession(UUID entity) {
        return POSSESSED.get(entity);
    }

    public static boolean isPossessing(UUID player) {
        return POSSESSING.containsKey(player);
    }

    public static void updateInput(ServerPlayer p, float forward, float strafe, boolean jump, boolean sneak, float yaw, float pitch) {
        UUID entity = POSSESSING.get(p.getUUID());
        PossessionInput in;
        if (entity != null) {
            in = POSSESSED.get(entity);
        } else if (MOUNTED.containsKey(p.getUUID())) {
            // Riding a familiar (flying or on the ground): sneak = the "descend" key (vanilla Shift still dismounts).
            in = MOUNT_INPUT.computeIfAbsent(p.getUUID(), k -> new PossessionInput(k, p.getYRot(), p.getXRot()));
        } else {
            return;
        }
        if (in == null) return;
        if (!Float.isFinite(forward) || !Float.isFinite(strafe) || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        in.forward = Mth.clamp(forward, -1f, 1f);
        in.strafe = Mth.clamp(strafe, -1f, 1f);
        in.jump = jump;
        in.sneak = sneak;
        in.yaw = Mth.wrapDegrees(yaw);
        in.pitch = Mth.clamp(pitch, -90f, 90f);
        in.lastUpdate = p.serverLevel().getGameTime();
    }

    public static void possessAttack(ServerPlayer p, int targetId) {
        UUID entity = POSSESSING.get(p.getUUID());
        if (entity == null) return;
        ServerLevel level = p.serverLevel();
        if (!(level.getEntity(entity) instanceof Mob mob)) return;
        if (POSSESSED.get(entity) == null) return;
        Entity hit = level.getEntity(targetId);
        if (hit instanceof PartEntity<?> part) hit = part.getParent();
        if (!(hit instanceof LivingEntity target)) return;
        if (!FamiliarCombat.isValidTarget(mob, target, p.getUUID())) return;
        mob.getLookControl().setLookAt(target, 30f, 30f);
        // Same attacks as when it fights on its own: melee, ranged or its special attack (cooldowns apply).
        FamiliarCombat.tryAttack(mob, target);
    }

    /** Called every server tick for each player. */
    public static void tickPlayer(ServerPlayer p) {
        UUID entity = POSSESSING.get(p.getUUID());
        if (entity != null) {
            Entity e = p.serverLevel().getEntity(entity);
            if (!(e instanceof Mob mob) || !e.isAlive() || !p.isAlive()) {
                stopExperience(p, true);
            } else {
                PossessionInput in = POSSESSED.get(entity);
                if (in != null && in.flying) flightTick(mob, in);
                tickProjection(p, mob);
            }
        }
        tickMount(p, entity != null);
        // A familiar Warden's periodic Darkness pulse should not blind its own owner.
        if (p.hasEffect(MobEffects.DARKNESS) && ownsWardenNear(p)) p.removeEffect(MobEffects.DARKNESS);
        // Ghosts shimmer so they are visible even for mobs whose renderer we cannot make translucent.
        if (p.tickCount % 10 == 0) {
            for (FamiliarRecord r : data(p.server).records(p.getUUID())) {
                if (!r.onField || !r.dead) continue;
                Mob ghost = findActive(p.server, r);
                if (ghost != null && ghost.level() instanceof ServerLevel gl) {
                    gl.sendParticles(ParticleTypes.SOUL, ghost.getX(), ghost.getY() + ghost.getBbHeight() * 0.5, ghost.getZ(),
                            1, ghost.getBbWidth() * 0.4, ghost.getBbHeight() * 0.4, ghost.getBbWidth() * 0.4, 0.01);
                }
            }
        }
        // Following familiars that were left behind in unloaded chunks / other dimensions catch up
        // (not while projected: they are meant to stay with the body).
        if (p.tickCount % 40 == 0 && !isProjecting(p.getUUID())) {
            FamiliarSavedData d = data(p.server);
            boolean changed = false;
            for (FamiliarRecord r : d.records(p.getUUID())) {
                if (!r.onField || r.dead || r.movement != MovementMode.FOLLOW) continue;
                Mob mob = findActive(p.server, r);
                if ((mob == null && r.stash != null) || (mob != null && mob.level() != p.level())) {
                    callBack(p, r, true);
                    changed = true;
                }
            }
            if (changed) {
                d.setDirty();
                sync(p);
            }
        }
    }

    private static boolean ownsWardenNear(ServerPlayer p) {
        for (FamiliarRecord r : data(p.server).records(p.getUUID())) {
            if (!r.onField || r.dead) continue;
            Mob mob = findActive(p.server, r);
            if (mob instanceof Warden && mob.level() == p.level() && mob.distanceToSqr(p) <= 32 * 32) return true;
        }
        return false;
    }

    /** True if this damage comes from one of a player's familiars and would hit that player or their familiars. */
    public static boolean isFriendlyFire(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker == null) return false;
        UUID owner = getOwner(attacker);
        if (owner == null) return false;
        return victim.getUUID().equals(owner) || isFamiliarOf(victim, owner);
    }

    // ------------------------------------------------------------------ projection (unlimited Experience range)

    /**
     * Minecraft only loads the world around a player's real position, so while experiencing, the real player
     * travels invisibly (and invulnerably) with the familiar and a stand-in body stays where they were.
     */
    private static void startProjection(ServerPlayer p) {
        endProjection(p);
        if (p.isPassenger()) p.stopRiding();
        ServerLevel level = p.serverLevel();
        Projection pr = new Projection(level.dimension(), p.position(), p.getYRot(), p.getXRot(), p.isInvulnerable(),
                p.getAbilities().mayfly, p.getAbilities().flying, p.gameMode.getGameModeForPlayer());
        FamiliarBodyEntity body = new FamiliarBodyEntity(ModEntities.BODY.get(), level);
        body.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0f);
        body.setOwner(p);
        if (level.addFreshEntity(body)) pr.body = body.getUUID();
        ChunkPos chunk = new ChunkPos(BlockPos.containing(pr.pos));
        level.getChunkSource().addRegionTicket(BODY_TICKET, chunk, BODY_TICKET_RADIUS, chunk);
        PROJECTIONS.put(p.getUUID(), pr);
        p.getPersistentData().put(TAG_PROJECTION, pr.save());
        // Spectator mode makes the travelling player truly invisible: other players are not even sent the
        // entity (so no armour, held item or health-bar mods like Neat show it), and it cannot be hurt, targeted,
        // pick anything up, or fall into the void.
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
    }

    private static void tickProjection(ServerPlayer p, Mob familiar) {
        Projection pr = PROJECTIONS.get(p.getUUID());
        if (pr == null) return;
        if (!p.isSpectator()) p.setGameMode(GameType.SPECTATOR); // something switched it back
        p.resetFallDistance();
        p.setDeltaMovement(Vec3.ZERO);
        // Stay just above the familiar so the world (and the familiar itself) stays loaded for this player.
        Vec3 anchor = familiar.position().add(0, familiar.getBbHeight() + 1.0, 0);
        if (p.position().distanceToSqr(anchor) > 6 * 6) {
            // Pass the player's own current rotation: with relative rotation flags the server sends
            // (given - current), so this is a zero change and the camera direction is left alone.
            p.connection.teleport(anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot(),
                    EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
            p.serverLevel().getChunkSource().move(p);
        }
        // Hostile mobs near the body go for it.
        if (pr.body != null && p.tickCount % 20 == 0) {
            ServerLevel bodyLevel = p.server.getLevel(pr.dimension);
            if (bodyLevel != null && bodyLevel.getEntity(pr.body) instanceof FamiliarBodyEntity body) {
                for (Mob m : bodyLevel.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(12.0),
                        m -> m instanceof net.minecraft.world.entity.monster.Enemy && !isSummonedFamiliar(m)
                                && m.getTarget() == null && m.hasLineOfSight(body))) {
                    m.setTarget(body);
                }
            }
        }
    }

    /** Puts the player back into their body (if they are projected). */
    private static void endProjection(ServerPlayer p) {
        Projection pr = PROJECTIONS.remove(p.getUUID());
        if (pr == null) return;
        ServerLevel bodyLevel = p.server.getLevel(pr.dimension);
        if (bodyLevel != null && pr.body != null && bodyLevel.getEntity(pr.body) instanceof FamiliarBodyEntity body) {
            body.discard();
        }
        if (bodyLevel != null) {
            ChunkPos chunk = new ChunkPos(BlockPos.containing(pr.pos));
            bodyLevel.getChunkSource().removeRegionTicket(BODY_TICKET, chunk, BODY_TICKET_RADIUS, chunk);
        }
        returnToBody(p, bodyLevel, pr.pos, pr.yaw, pr.pitch, pr.wasInvulnerable, pr.wasMayfly, pr.wasFlying, pr.gameMode);
    }

    private static void returnToBody(ServerPlayer p, @Nullable ServerLevel level, Vec3 pos, float yaw, float pitch,
                                     boolean wasInvulnerable, boolean wasMayfly, boolean wasFlying, GameType gameMode) {
        p.getPersistentData().remove(TAG_PROJECTION);
        if (p.gameMode.getGameModeForPlayer() != gameMode) p.setGameMode(gameMode);
        if (level != null) p.teleportTo(level, pos.x, pos.y, pos.z, yaw, pitch);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.setInvulnerable(wasInvulnerable);
        p.setInvisible(p.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY));
        // Creative / spectator players keep flight from their game mode.
        boolean modeFlight = p.isCreative() || p.isSpectator();
        p.getAbilities().mayfly = wasMayfly || modeFlight;
        p.getAbilities().flying = wasFlying && p.getAbilities().mayfly;
        p.onUpdateAbilities();
    }

    /** Login: a player saved mid-Experience (crash / kick) is put back where their body was. */
    public static void recoverProjection(ServerPlayer p) {
        CompoundTag t = p.getPersistentData();
        if (!t.contains(TAG_PROJECTION)) return;
        CompoundTag saved = t.getCompound(TAG_PROJECTION);
        ResourceLocation dim = ResourceLocation.tryParse(saved.getString("Dim"));
        ServerLevel level = dim == null ? null : p.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        returnToBody(p, level, new Vec3(saved.getDouble("X"), saved.getDouble("Y"), saved.getDouble("Z")),
                saved.getFloat("Yaw"), saved.getFloat("Pitch"), saved.getBoolean("WasInvulnerable"),
                saved.getBoolean("WasMayfly"), saved.getBoolean("WasFlying"),
                GameType.byName(saved.getString("GameMode"), GameType.SURVIVAL));
    }

    /** What following familiars should stay with: the owner, or their body while the owner is projected. */
    @Nullable
    public static Entity followAnchor(@Nullable ServerPlayer owner) {
        if (owner == null) return null;
        Projection pr = PROJECTIONS.get(owner.getUUID());
        if (pr == null) return owner;
        ServerLevel level = owner.server.getLevel(pr.dimension);
        Entity body = level == null || pr.body == null ? null : level.getEntity(pr.body);
        return body; // null (body missing) = stay put
    }

    public static boolean isProjecting(UUID player) {
        return PROJECTIONS.containsKey(player);
    }

    public static boolean isBodyActive(FamiliarBodyEntity body) {
        UUID owner = body.getOwnerId();
        Projection pr = owner == null ? null : PROJECTIONS.get(owner);
        return pr != null && body.getUUID().equals(pr.body);
    }

    /** Something hit the body: snap the player back and they take the hit. */
    public static void onBodyHurt(FamiliarBodyEntity body, net.minecraft.world.damagesource.DamageSource source, float amount) {
        ServerPlayer p = owningPlayer(body);
        if (p == null) {
            body.discard();
            return;
        }
        stopExperience(p, false);
        msg(p, "body_attacked");
        recordAttacker(p, source.getEntity());
        p.hurt(source, amount);
    }

    public static void onBodyDestroyed(FamiliarBodyEntity body) {
        ServerPlayer p = owningPlayer(body);
        if (p != null) stopExperience(p, true);
        else body.discard();
    }

    @Nullable
    private static ServerPlayer owningPlayer(FamiliarBodyEntity body) {
        UUID owner = body.getOwnerId();
        MinecraftServer server = body.getServer();
        if (owner == null || server == null || !isBodyActive(body)) return null;
        return server.getPlayerList().getPlayer(owner);
    }

    // ------------------------------------------------------------------ riding flying familiars

    /** Empty-hand right-click on your own flying familiar: climb on. */
    public static boolean tryMount(ServerPlayer p, Mob mob) {
        if (!isFamiliarOf(mob, p.getUUID()) || isGhost(mob) || !(FamiliarCombat.canFly(mob) || FamiliarCombat.canRideOnGround(mob))) return false;
        if (p.isShiftKeyDown() || p.isPassenger() || mob.isVehicle() || POSSESSING.containsKey(p.getUUID())) return false;
        if (!p.startRiding(mob, true)) return false;
        msg(p, "mounted", mob.getDisplayName());
        return true;
    }

    /**
     * A saddled horse / camel (or a pig or strider steered with its stick) you steer yourself rides the vanilla way.
     * Other mobs that merely report their first passenger as the "controller" (the ravager does this whenever its AI
     * is on) are ridden our way: otherwise your client took over the ravager and, with no steering of its own, it
     * just stood still.
     */
    private static boolean vanillaSteered(Mob m, ServerPlayer p) {
        if (m.getControllingPassenger() != p) return false;
        return m instanceof net.minecraft.world.entity.animal.horse.AbstractHorse
                || m instanceof net.minecraft.world.entity.animal.Pig
                || m instanceof net.minecraft.world.entity.monster.Strider;
    }

    private static void tickMount(ServerPlayer p, boolean experiencing) {
        Entity vehicle = p.getVehicle();
        Mob mount = !experiencing && vehicle instanceof Mob m && isFamiliarOf(m, p.getUUID()) && !isGhost(m)
                && (FamiliarCombat.canFly(m) || (FamiliarCombat.canRideOnGround(m) && !vanillaSteered(m, p)))
                ? m : null; // a saddled horse you steer yourself rides the vanilla way
        UUID previous = MOUNTED.get(p.getUUID());
        if (previous != null && (mount == null || !mount.getUUID().equals(previous))) {
            // Dismounted (Shift), familiar dismissed / died, or switched mounts: give the old one its AI back.
            MOUNTED.remove(p.getUUID());
            MOUNT_INPUT.remove(p.getUUID());
            for (ServerLevel level : p.server.getAllLevels()) {
                if (level.getEntity(previous) instanceof Mob old) {
                    restoreFlight(old);
                    break;
                }
            }
        }
        if (mount == null) return;
        if (!MOUNTED.containsKey(p.getUUID())) {
            pauseForFlight(mount);
            MOUNTED.put(p.getUUID(), mount.getUUID());
        }
        PossessionInput in = MOUNT_INPUT.computeIfAbsent(p.getUUID(), k -> new PossessionInput(k, p.getYRot(), p.getXRot()));
        in.yaw = p.getYRot();
        in.pitch = p.getXRot();
        if (FamiliarCombat.canFly(mount)) flightTick(mount, in);
        else groundTick(mount, in);
        // Signalled (V) while you ride: it still attacks that target whenever it.s within reach of
        // one of its attacks (bite, kick, breath, arrows...). You keep the steering.
        LivingEntity target = FamiliarCombat.getTarget(mount);
        if (target != null && target != p && FamiliarCombat.isValidTarget(mount, target, p.getUUID())) {
            FamiliarCombat.tryAttack(mount, target);
        }
    }

    /**
     * Riding a four-legged familiar: walk where you look (W/A/S/D), Space to jump, spiders climb walls. Its AI is
     * paused while ridden, so this does its walking, gravity and falling.
     */
    private static void groundTick(Mob mob, PossessionInput in) {
        boolean stale = mob.level().getGameTime() - in.lastUpdate > 10;
        float forward = stale ? 0 : in.forward;
        float strafe = stale ? 0 : in.strafe;
        Vec3 wish = Vec3.directionFromRotation(0f, in.yaw).scale(forward)
                .add(Vec3.directionFromRotation(0f, in.yaw - 90f).scale(strafe));
        if (wish.lengthSqr() > 1.0) wish = wish.normalize();
        // Its own walking speed (a bit livelier than when it walks itself), and familiar levels make it faster.
        double attr = mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        double speed = Math.max(0.18, attr * 1.6) * FamiliarLevels.speedMultiplier(FamiliarLevels.levelOf(mob));
        if (mob.isInWater() || mob.isInLava()) speed *= 0.45;
        wish = wish.scale(speed);
        Vec3 v = in.flightVelocity;
        double vy = v.y;
        boolean jump = !stale && in.jump;
        if (mob.isInWater() || mob.isInLava()) {
            vy = jump ? 0.12 : vy * 0.8 - 0.02;
        } else if (mob instanceof net.minecraft.world.entity.monster.Spider && mob.horizontalCollision && forward > 0) {
            vy = 0.2; // climbs walls like a spider
        } else if (mob.onGround()) {
            // Pressed onto the ground (not 0): keeps it "on ground" every tick, so it steps up blocks and can jump.
            vy = jump ? 0.42 + 0.1 * Math.max(1.0, mob.getBbHeight()) : -0.08;
        } else {
            vy = (vy - 0.08) * 0.98;
        }
        Vec3 horizontal = new Vec3(v.x, 0, v.z).lerp(wish, mob.onGround() ? 0.5 : 0.15);
        in.flightVelocity = new Vec3(horizontal.x, vy, horizontal.z);
        BossController.setFacing(mob, in.yaw);
        mob.setXRot(0f);
        mob.move(MoverType.SELF, in.flightVelocity);
        if (mob.onGround() && in.flightVelocity.y < 0) in.flightVelocity = new Vec3(in.flightVelocity.x, 0, in.flightVelocity.z);
        if (mob.horizontalCollision && !(mob instanceof net.minecraft.world.entity.monster.Spider)) {
            in.flightVelocity = new Vec3(in.flightVelocity.x * 0.5, in.flightVelocity.y, in.flightVelocity.z * 0.5);
        }
        mob.resetFallDistance();
        FamiliarCombat.tick(mob); // its goals are paused, so tick attack cooldowns here
        if (in.attackCooldown > 0) in.attackCooldown--;
    }

    // ------------------------------------------------------------------ levels

    /** A familiar (or its projectile / explosion / fangs ...) killed something: give it XP. */
    private static void awardKill(FamiliarSavedData d, LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
        Entity killer = source.getEntity();
        if (!(killer instanceof Mob mob) || killer == victim || isGhost(mob)) return;
        UUID ownerId = getOwner(mob);
        UUID recordId = getRecordId(mob);
        if (ownerId == null || recordId == null) return;
        if (victim.getUUID().equals(ownerId) || isFamiliarOf(victim, ownerId)) return;
        FamiliarRecord r = d.find(ownerId, recordId);
        if (r == null || r.level >= FamiliarLevels.MAX_LEVEL) return;
        int levels = FamiliarLevels.addXp(r, FamiliarLevels.xpForKill(victim));
        d.setDirty();
        ServerPlayer owner = mob.getServer() == null ? null : mob.getServer().getPlayerList().getPlayer(ownerId);
        if (levels > 0) {
            FamiliarLevels.apply(mob, r.level);
            if (mob.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, mob.getX(), mob.getY() + mob.getBbHeight(), mob.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
            }
            if (owner != null) {
                owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
                msg(owner, r.level >= FamiliarLevels.MAX_LEVEL ? "level_max" : "level_up", r.name, r.level);
            }
        }
        if (owner != null) sync(owner);
    }

    /** Damage multiplier for a hit dealt by this source (1.0 unless it comes from a levelled familiar). */
    public static float levelDamageMultiplier(net.minecraft.world.damagesource.DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker == null || !isSummonedFamiliar(attacker) || isGhost(attacker)) return 1.0f;
        return (float) FamiliarLevels.damageMultiplier(FamiliarLevels.levelOf(attacker));
    }

    // ------------------------------------------------------------------ attack orders

    /** Attack signal keybind: NEUTRAL familiars attack the entity the player looked at. */
    public static void signal(ServerPlayer p, int entityId) {
        ServerLevel level = p.serverLevel();
        if (entityId < 0) {
            standDown(p);
            return;
        }
        // Experiencing a familiar: you aim from its eyes, and it still counts as where you are.
        Entity viewer = p;
        UUID possessed = POSSESSING.get(p.getUUID());
        if (possessed != null && level.getEntity(possessed) instanceof Mob pm) viewer = pm;
        Entity e = level.getEntity(entityId);
        // Multi-part mobs (Ender Dragon, modded bosses): the ray hits a body part; target the whole mob.
        if (e instanceof PartEntity<?> part) e = part.getParent();
        if (e instanceof com.mtfamiliars.entity.FamiliarBodyEntity) e = null; // your own body while experiencing
        if (e != null && (isFamiliarOf(e, p.getUUID()) || isGhost(e))) {
            // One of your own (often large, e.g. an iron golem) familiars is in the way: look past it.
            e = pickPastFamiliars(p, viewer, 64.0);
            if (e == null) {
                msg(p, "signal_own_familiar");
                return;
            }
        }
        if (!(e instanceof LivingEntity target) || !target.isAlive() || target == p || target == viewer
                || isFamiliarOf(target, p.getUUID()) || isGhost(target) || target.distanceToSqr(viewer) > 72 * 72) {
            msg(p, "signal_invalid");
            return;
        }
        ORDERS.put(p.getUUID(), target.getUUID());
        Map<UUID, Long> stood = STOOD_DOWN.get(p.getUUID());
        if (stood != null) stood.remove(target.getUUID());
        boolean all = Config.ORDERS_OVERRIDE_ATTACK_LOGIC.get();
        // Hand the target to every obeying familiar right away, and report any that cannot act on it.
        int attacking = 0;
        int tooFar = 0;
        int staying = 0;
        int ignoring = 0;
        for (FamiliarRecord r : data(p.server).records(p.getUUID())) {
            if (!r.onField || r.dead) continue;
            if (!all && r.attack != AttackMode.NEUTRAL) {
                ignoring++;
                continue;
            }
            Mob mob = findActive(p.server, r);
            if (mob == null || getPossession(mob.getUUID()) != null) continue;
            if (mob.level() != target.level() || !FamiliarCombat.isValidTarget(mob, target, p.getUUID())) {
                tooFar++;
                continue;
            }
            if (r.movement == MovementMode.STAY && mob.distanceToSqr(target) > 20 * 20) {
                staying++;
                continue;
            }
            FamiliarCombat.setTarget(mob, target);
            if (r.movement == MovementMode.STAY) staying++;
            else attacking++;
        }
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, target.getX(), target.getY() + target.getBbHeight() + 0.3, target.getZ(),
                4, 0.3, 0.2, 0.3, 0.0);
        net.minecraft.network.chat.MutableComponent text = attacking > 0
                ? Component.translatable("msg.mahou_familiars.signal_sent", attacking, target.getDisplayName())
                : Component.translatable("msg.mahou_familiars.signal_nobody", target.getDisplayName());
        if (staying > 0) text.append(Component.translatable("msg.mahou_familiars.signal_note_stay", staying));
        if (tooFar > 0) text.append(Component.translatable("msg.mahou_familiars.signal_note_far", tooFar));
        if (ignoring > 0) text.append(Component.translatable("msg.mahou_familiars.signal_note_mode", ignoring));
        p.displayClientMessage(text, true);
    }

    /** Server-side look ray that ignores the player's own familiars and ghosts. */
    @Nullable
    private static Entity pickPastFamiliars(ServerPlayer p, Entity from, double range) {
        Vec3 eye = from.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = from.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
        double maxSqr = block.getType() != HitResult.Type.MISS ? block.getLocation().distanceToSqr(eye) : range * range;
        AABB box = from.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(from, eye, end, box,
                x -> x instanceof LivingEntity && x != p && !(x instanceof com.mtfamiliars.entity.FamiliarBodyEntity)
                        && !x.isSpectator() && x.isPickable() && !isFamiliarOf(x, p.getUUID()) && !isGhost(x),
                maxSqr);
        return hit == null ? null : hit.getEntity();
    }

    @Nullable
    public static LivingEntity orderedTarget(ServerLevel level, UUID owner) {
        UUID id = ORDERS.get(owner);
        if (id == null) return null;
        Entity e = level.getEntity(id);
        if (e instanceof LivingEntity le) {
            if (le.isAlive()) return le;
            ORDERS.remove(owner);
        }
        return null;
    }

    /** Signal key on empty air: every familiar drops its target, and won't pick those targets again by itself. */
    private static void standDown(ServerPlayer p) {
        ORDERS.remove(p.getUUID());
        long now = p.serverLevel().getGameTime();
        Map<UUID, Long> stood = STOOD_DOWN.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        int n = 0;
        for (FamiliarRecord r : data(p.server).records(p.getUUID())) {
            if (!r.onField || r.dead) continue;
            Mob mob = findActive(p.server, r);
            if (mob == null) continue;
            LivingEntity target = FamiliarCombat.getTarget(mob);
            if (target != null) {
                stood.put(target.getUUID(), now);
                n++;
            }
            FamiliarCombat.cancelCharge(mob);
            FamiliarCombat.setTarget(mob, null);
            FamiliarCombat.stopMoving(mob);
        }
        msg(p, n > 0 ? "stand_down" : "stand_down_idle", n);
    }

    /**
     * True if the owner stood their familiars down from this entity and it has not attacked the owner since
     * (and the stand-down is less than 5 minutes old).
     */
    public static boolean isStoodDown(UUID owner, Entity entity, long now) {
        Map<UUID, Long> stood = STOOD_DOWN.get(owner);
        if (stood == null) return false;
        Long when = stood.get(entity.getUUID());
        if (when == null) return false;
        Map<UUID, Long> hits = ATTACKERS.get(owner);
        Long hit = hits == null ? null : hits.get(entity.getUUID());
        if (now - when > 20 * 60 * 5 || (hit != null && hit > when)) {
            stood.remove(entity.getUUID());
            return false;
        }
        return true;
    }

    public static void recordAttacker(Player victim, @Nullable Entity attacker) {
        if (!(attacker instanceof LivingEntity) || attacker == victim || isFamiliarOf(attacker, victim.getUUID())) return;
        ATTACKERS.computeIfAbsent(victim.getUUID(), k -> new HashMap<>()).put(attacker.getUUID(), victim.level().getGameTime());
    }

    public static boolean hasAttacked(UUID owner, Entity entity, long now) {
        Map<UUID, Long> m = ATTACKERS.get(owner);
        if (m == null) return false;
        Long t = m.get(entity.getUUID());
        return t != null && now - t <= ATTACKER_MEMORY_TICKS;
    }

    public static List<LivingEntity> recentAttackers(ServerLevel level, UUID owner) {
        Map<UUID, Long> m = ATTACKERS.get(owner);
        if (m == null || m.isEmpty()) return List.of();
        long now = level.getGameTime();
        List<LivingEntity> out = new ArrayList<>();
        Iterator<Map.Entry<UUID, Long>> it = m.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> en = it.next();
            if (now - en.getValue() > ATTACKER_MEMORY_TICKS) {
                it.remove();
                continue;
            }
            Entity e = level.getEntity(en.getKey());
            if (e instanceof LivingEntity le && le.isAlive()) out.add(le);
        }
        return out;
    }

    // ------------------------------------------------------------------ follow across dimensions

    public static void onOwnerChangedDimension(ServerPlayer p) {
        stopExperience(p, false);
        FamiliarSavedData d = data(p.server);
        for (FamiliarRecord r : d.records(p.getUUID())) {
            if (r.onField && !r.dead && r.movement == MovementMode.FOLLOW) callBack(p, r, true);
        }
        d.setDirty();
        sync(p);
    }

    // ------------------------------------------------------------------ ghosts & revival

    /** Turns a freshly created familiar entity into its ghost: frozen, untouchable, translucent. */
    private static void makeGhost(Mob mob) {
        mob.getPersistentData().putBoolean(TAG_GHOST, true);
        mob.setNoAi(true);
        mob.setInvulnerable(true);
        mob.setInvisible(true); // the client draws it translucent instead (GhostRenderer)
        mob.setSilent(true);
        mob.setNoGravity(true);
        FamiliarCombat.setTarget(mob, null);
        mob.setDeltaMovement(Vec3.ZERO);
        mob.setHealth(mob.getMaxHealth());
    }

    private static void applyStoredHealth(Mob mob, FamiliarRecord r) {
        float max = mob.getMaxHealth();
        mob.setHealth(r.health > 0 ? Math.min(r.health, max) : max);
        r.maxHealth = max;
    }

    private static void rememberHealth(FamiliarRecord r, Entity entity) {
        if (r.dead || isGhost(entity) || !(entity instanceof LivingEntity le) || !le.isAlive()) return;
        r.health = le.getHealth();
        r.maxHealth = le.getMaxHealth();
    }

    /** Owner shift + right-clicks a ghost. */
    public static void onGhostInteract(ServerPlayer p, Mob ghost) {
        UUID owner = getOwner(ghost);
        UUID recordId = getRecordId(ghost);
        if (owner == null || recordId == null) return;
        if (!owner.equals(p.getUUID())) {
            msg(p, "ghost_not_yours");
            return;
        }
        int cost = Config.REVIVE_COST.get();
        if (!p.isShiftKeyDown()) {
            msg(p, "ghost_hint", cost);
            return;
        }
        FamiliarSavedData d = data(p.server);
        FamiliarRecord r = d.find(owner, recordId);
        if (r == null || !r.dead) return;
        if (!MahouCompat.trySpend(p, cost)) {
            msg(p, "not_enough_mahou", cost);
            return;
        }
        revive(p, r);
        msg(p, "revived", r.name, cost);
        d.setDirty();
        sync(p);
    }

    /** Brings a fallen familiar back. If its ghost is on the field it is replaced by the living familiar. */
    private static void revive(ServerPlayer p, FamiliarRecord r) {
        r.dead = false;
        r.health = -1f; // revived at full health
        Mob ghost = findActive(p.server, r);
        if (ghost == null || !isGhost(ghost)) {
            if (r.onField && ghost == null) {
                // Ghost is in an unloaded chunk: the stale copy will be dropped when it loads.
                r.onField = false;
                r.activeEntity = null;
                r.stash = null;
            }
            return;
        }
        ServerLevel level = (ServerLevel) ghost.level();
        Vec3 pos = ghost.position();
        float yaw = ghost.getYRot();
        r.activeEntity = null; // so discarding the ghost is not treated as a dismissal
        ghost.discard();
        Mob mob = spawnFromTag(level, r.entityData, pos, yaw);
        if (mob == null) {
            r.onField = false;
            return;
        }
        prepareSummon(mob, p.getUUID(), r);
        applyStoredHealth(mob, r);
        mob.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        if (!addToWorld(level, mob, r)) {
            r.onField = false;
            return;
        }
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, pos.x, pos.y + mob.getBbHeight() * 0.5, pos.z, 40, 0.4, 0.6, 0.4, 0.3);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.NEUTRAL, 0.8f, 1.2f);
    }

    private static void summonAll(ServerPlayer p, FamiliarSavedData d) {
        int n = 0;
        for (FamiliarRecord r : new ArrayList<>(d.records(p.getUUID()))) {
            if (r.onField) continue;
            summon(p, r);
            if (r.onField) n++;
        }
        msg(p, n == 0 ? "none_resting" : "bulk.summon_all", n);
    }

    private static void dismissAll(ServerPlayer p, FamiliarSavedData d) {
        int n = 0;
        for (FamiliarRecord r : new ArrayList<>(d.records(p.getUUID()))) {
            if (!r.onField) continue;
            dismiss(p, r, false);
            n++;
        }
        msg(p, n == 0 ? "none_on_field" : "bulk.dismiss_all", n);
    }

    private static void reviveAll(ServerPlayer p, FamiliarSavedData d) {
        int cost = Config.REVIVE_COST.get();
        int fallen = 0;
        int revived = 0;
        for (FamiliarRecord r : new ArrayList<>(d.records(p.getUUID()))) {
            if (!r.dead) continue;
            fallen++;
            if (!MahouCompat.trySpend(p, cost)) continue;
            revive(p, r);
            revived++;
        }
        if (fallen == 0) msg(p, "none_fallen");
        else if (revived < fallen) msg(p, "revive_all_partial", revived, fallen, cost * revived);
        else msg(p, "bulk.revive_all", revived, cost * revived);
    }

    // ------------------------------------------------------------------ helpers

    @Nullable
    public static Mob findActive(MinecraftServer server, FamiliarRecord r) {
        if (!r.onField || r.activeEntity == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(r.activeEntity);
            if (e instanceof Mob m && m.isAlive()) return m;
        }
        return null;
    }

    @Nullable
    private static Mob spawnFromTag(ServerLevel level, CompoundTag tag, Vec3 pos, float yaw) {
        CompoundTag copy = tag.copy();
        copy.remove("UUID");
        Optional<Entity> opt = EntityType.create(copy, level);
        if (opt.isEmpty() || !(opt.get() instanceof Mob mob)) return null;
        mob.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        mob.setYHeadRot(yaw);
        return mob;
    }

    private static void prepareSummon(Mob mob, UUID owner, FamiliarRecord r) {
        CompoundTag t = mob.getPersistentData();
        t.remove(TAG_BIND);
        t.putUUID(TAG_OWNER, owner);
        t.putUUID(TAG_RECORD, r.id);
        FamiliarLevels.apply(mob, r.level);
        mob.setPersistenceRequired();
        mob.setDeltaMovement(Vec3.ZERO);
        mob.resetFallDistance();
        FamiliarCombat.setTarget(mob, null);
        cleanse(mob);
    }

    /** A freshly summoned familiar comes back clean: no harmful effects (poison, wither...), no freezing, no fire. */
    public static void cleanse(Mob mob) {
        for (net.minecraft.world.effect.MobEffectInstance inst : new java.util.ArrayList<>(mob.getActiveEffects())) {
            if (inst.getEffect().value().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL) mob.removeEffect(inst.getEffect());
        }
        mob.setTicksFrozen(0);
        mob.clearFire();
    }

    private static boolean addToWorld(ServerLevel level, Mob mob, FamiliarRecord r) {
        r.onField = true;
        r.activeEntity = mob.getUUID();
        r.stash = null;
        if (!level.addFreshEntity(mob)) {
            r.onField = false;
            r.activeEntity = null;
            return false;
        }
        return true;
    }

    private static final int[] DY = {0, 1, -1, 2, -2};

    private static Vec3 safeSpotOr(ServerLevel level, Entity e, Vec3 around) {
        Vec3 v = safeSpot(level, e, around);
        return v != null ? v : around;
    }

    /** A nearby position where the entity fits, stands on solid ground and is not in fire/lava/water. */
    @Nullable
    public static Vec3 safeSpot(ServerLevel level, Entity e, Vec3 around) {
        RandomSource rand = level.getRandom();
        for (int i = 0; i < 24; i++) {
            int dx = rand.nextInt(7) - 3;
            int dz = rand.nextInt(7) - 3;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            BlockPos base = BlockPos.containing(around.x + dx, around.y, around.z + dz);
            for (int dy : DY) {
                BlockPos bp = base.above(dy);
                if (isSafe(level, e, bp)) return Vec3.atBottomCenterOf(bp);
            }
        }
        return null;
    }

    private static boolean isSafe(ServerLevel level, Entity e, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockPos below = pos.below();
        BlockState under = level.getBlockState(below);
        boolean flyer = e.isNoGravity() || e instanceof FlyingMob
                || (e instanceof Mob m && m.getNavigation() instanceof FlyingPathNavigation);
        if (!flyer && !under.isFaceSturdy(level, below, Direction.UP)) return false;
        if (isHazard(under) || isHazard(level.getBlockState(pos))) return false;
        AABB box = e.getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(e.position()));
        return level.noCollision(e, box) && !level.containsAnyLiquid(box);
    }

    private static boolean isHazard(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.LAVA) || s.is(Blocks.WITHER_ROSE);
    }

    private static void effects(ServerLevel level, Vec3 pos) {
        level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y + 0.6, pos.z, 25, 0.4, 0.6, 0.4, 0.05);
        level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 0.6, pos.z, 30, 0.4, 0.6, 0.4, 0.4);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.6f, 1.3f);
    }

    /**
     * Phantom familiars don't burn in daylight. A phantom sets itself on fire during its tick when it is in the sun,
     * and the fire hurts at the start of the following tick, so this (run just before each entity tick) puts out that
     * sun fire first. Fire from lava or fire blocks is left alone.
     */
    public static void sunProof(Entity e) {
        if (!(e instanceof net.minecraft.world.entity.monster.Phantom ph) || ph.level().isClientSide) return;
        if (ph.getRemainingFireTicks() <= 0 || getOwner(ph) == null) return;
        Level l = ph.level();
        if (!l.isDay() || !l.canSeeSky(net.minecraft.core.BlockPos.containing(ph.getX(), ph.getEyeY(), ph.getZ()))) return;
        if (ph.isInLava() || l.getBlockStatesIfLoaded(ph.getBoundingBox()).anyMatch(
                st -> st.is(net.minecraft.tags.BlockTags.FIRE) || st.is(net.minecraft.world.level.block.Blocks.LAVA))) return;
        ph.clearFire();
    }

    private static void ghostEffects(ServerLevel level, Vec3 pos) {
        level.sendParticles(ParticleTypes.SOUL, pos.x, pos.y + 0.6, pos.z, 20, 0.4, 0.6, 0.4, 0.03);
        level.sendParticles(ParticleTypes.SCULK_SOUL, pos.x, pos.y + 0.4, pos.z, 8, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PHANTOM_AMBIENT, SoundSource.NEUTRAL, 0.5f, 0.6f);
    }

    static void msg(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(Component.translatable("msg.mahou_familiars." + key, args), true);
    }
}

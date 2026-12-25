package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * The Familiarise scroll is made the Mahou Tsukai way:
 * place a Spell Cloth, draw a blood circle on it, add 2 Powdered Gold + 1 Powdered Eye,
 * then right-click the circle with an empty hand to roll it up into the scroll.
 * <p>
 * Mahou Tsukai leaves a blank circle with an unknown catalyst combination untouched, so this reads the circle's
 * catalysts / cloth / caster from {@code stepsword.mahoutsukai.tile.MahoujinTileEntity} (by reflection) and
 * takes over the empty-hand click when they match. No existing Mahou Tsukai spell uses this combination
 * (checked against 1.20.1 v1.34.74 and 1.21.1 v1.36.31).
 */
public final class ScrollRitual {
    private static final ResourceLocation MAHOUJIN = ResourceLocation.fromNamespaceAndPath("mahoutsukai", "mahoujin");

    private static boolean initialised;
    private static boolean available;
    private static Class<?> tileClass;
    private static Method getCatalysts;
    private static Method getNumCatalysts;
    private static Method hasCloth;
    private static Method getCasterUUID;
    private static Method listGet;
    private static String gold;
    private static String eye;
    private static String emerald;
    private static String ender;

    private ScrollRitual() {}

    private static synchronized void init() {
        if (initialised) return;
        initialised = true;
        try {
            tileClass = Class.forName("stepsword.mahoutsukai.tile.MahoujinTileEntity");
            getCatalysts = tileClass.getMethod("getCatalysts");
            getNumCatalysts = tileClass.getMethod("getNumCatalysts");
            hasCloth = tileClass.getMethod("hasCloth");
            getCasterUUID = tileClass.getMethod("getCasterUUID");
            listGet = Class.forName("stepsword.mahoutsukai.util.UnorderedList").getMethod("get", String.class);
            Class<?> registrar = Class.forName("stepsword.mahoutsukai.block.spells.MahoujinRecipeRegistrar");
            gold = (String) registrar.getField("POWDERED_GOLD").get(null);
            eye = (String) registrar.getField("POWDERED_EYE").get(null);
            emerald = (String) registrar.getField("POWDERED_EMERALD").get(null);
            ender = (String) registrar.getField("POWDERED_ENDER").get(null);
            available = gold != null && eye != null && emerald != null && ender != null;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.error("Could not hook Mahou Tsukai blood circles; the Familiarise scroll cannot be made", t);
        }
    }

    private static boolean isBlankCircle(BlockState state) {
        return MAHOUJIN.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private static boolean isCatalyst(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals("mahoutsukai") && id.getPath().startsWith("powdered_");
    }

    /** True if this blank circle holds exactly 2 Powdered Gold + 1 Powdered Eye. */
    private static boolean isFamiliariseCircle(BlockEntity be) {
        return holds(be, gold, 2, eye, 1);
    }

    /**
     * Spawn boundary: 1 Powdered Emerald + 1 Powdered Ender + 1 Powdered Gold. No Mahou Tsukai spell uses this
     * combination (checked against 1.20.1 v1.34.74 and 1.21.1 v1.36.31), and neither does the Familiarise scroll.
     */
    private static boolean isSpawnCircle(BlockEntity be) {
        return holds(be, emerald, 1, ender, 1, gold, 1);
    }

    /** The circle holds exactly 3 catalysts, in these counts ({powder, count, powder, count, ...}). */
    private static boolean holds(BlockEntity be, Object... wanted) {
        init();
        if (!available || be == null || !tileClass.isInstance(be)) return false;
        try {
            if (((Number) getNumCatalysts.invoke(be)).intValue() != 3) return false;
            Object list = getCatalysts.invoke(be);
            if (list == null) return false;
            for (int i = 0; i < wanted.length; i += 2) {
                Object n = listGet.invoke(list, (String) wanted[i]);
                if (!(n instanceof Number num) || num.intValue() != (Integer) wanted[i + 1]) return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean circleHasCloth(BlockEntity be) {
        try {
            return (Boolean) hasCloth.invoke(be);
        } catch (Throwable t) {
            return false;
        }
    }

    private static UUID caster(BlockEntity be) {
        try {
            return (UUID) getCasterUUID.invoke(be);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Called for every right-click on a block (both sides).
     * @return true if the click was handled here and must be cancelled.
     */
    public static boolean onRightClickBlock(Player player, Level level, BlockPos pos, InteractionHand hand) {
        BlockState state = level.getBlockState(pos);
        if (!isBlankCircle(state)) return false;
        ItemStack held = player.getItemInHand(hand);

        if (held.isEmpty()) {
            if (hand != InteractionHand.MAIN_HAND) return false;
            BlockEntity be = level.getBlockEntity(pos);
            if (isSpawnCircle(be)) {
                if (!(player instanceof ServerPlayer sp)) return true;
                UUID casterId = caster(be);
                if (casterId != null && !casterId.equals(sp.getUUID())) {
                    sp.displayClientMessage(Component.translatable("msg.mahou_familiars.ritual_not_yours"), true);
                    return true;
                }
                if (circleHasCloth(be)) {
                    // Rolled up into a Spawn Scroll.
                    level.removeBlock(pos, false);
                    ItemStack scroll = new ItemStack(ModItems.SPAWN_SCROLL.get());
                    if (!sp.getInventory().add(scroll)) sp.drop(scroll, false);
                    ((ServerLevel) level).sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 60, 0.6, 0.2, 0.6, 0.8);
                    level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.8f);
                    sp.displayClientMessage(Component.translatable("msg.mahou_familiars.spawn_scroll_done"), true);
                } else {
                    // No cloth: the circle comes alive right where it is.
                    com.mtfamiliars.item.SpawnScrollItem.place(level, pos, sp);
                }
                return true;
            }
            if (!isFamiliariseCircle(be)) return false;
            if (!(player instanceof ServerPlayer sp)) return true;

            if (!circleHasCloth(be)) {
                sp.displayClientMessage(Component.translatable("msg.mahou_familiars.ritual_needs_cloth"), true);
                return true;
            }
            UUID casterId = caster(be);
            if (casterId != null && !casterId.equals(sp.getUUID())) {
                sp.displayClientMessage(Component.translatable("msg.mahou_familiars.ritual_not_yours"), true);
                return true;
            }
            level.removeBlock(pos, false);
            ItemStack scroll = new ItemStack(ModItems.FAMILIARISE_SCROLL.get());
            if (!sp.getInventory().add(scroll)) sp.drop(scroll, false);
            ServerLevel sl = (ServerLevel) level;
            sl.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 60, 0.6, 0.2, 0.6, 0.8);
            sl.sendParticles(ParticleTypes.SOUL, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 12, 0.4, 0.2, 0.4, 0.02);
            level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.8f);
            level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8f, 1.2f);
            sp.displayClientMessage(Component.translatable("msg.mahou_familiars.ritual_done"), true);
            return true;
        }

        // A catalyst is being added: once Mahou Tsukai has processed it, tell the player if the circle is ready.
        if (isCatalyst(held) && player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            MinecraftServer server = sl.getServer();
            server.tell(new TickTask(server.getTickCount() + 1, () -> {
                BlockEntity be = sl.getBlockEntity(pos);
                if (isSpawnCircle(be)) {
                    sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 20, 0.5, 0.1, 0.5, 0.0);
                    sp.displayClientMessage(Component.translatable(circleHasCloth(be)
                            ? "msg.mahou_familiars.spawn_ready_cloth" : "msg.mahou_familiars.spawn_ready"), true);
                    return;
                }
                if (!isFamiliariseCircle(be)) return;
                sl.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 30, 0.5, 0.1, 0.5, 0.5);
                sp.displayClientMessage(Component.translatable(circleHasCloth(be)
                        ? "msg.mahou_familiars.ritual_ready" : "msg.mahou_familiars.ritual_needs_cloth"), true);
            }));
        }
        return false;
    }
}

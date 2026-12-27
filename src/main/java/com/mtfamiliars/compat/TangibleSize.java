package com.mtfamiliars.compat;

import com.mtfamiliars.MahouFamiliars;
import com.mtfamiliars.network.Network;
import com.mtfamiliars.od.OdProtocol;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Resizable Mahou Tsukai Tangible Boundaries: crouch + right-click the boundary's blood circle (with anything in hand) to
 * open a size slider. The size is how far the wall stands from the circle in every direction (the boundary is a cube
 * of that "radius"). It's kept on the circle, and Mahou Tsukai's own radius setting stays the size of new ones.
 * Only the circle's caster (or an operator in creative) can change it. Reflective: does nothing without Mahou Tsukai.
 */
public final class TangibleSize {
    public static final String KEY = "mahou_familiars_radius";
    public static final int MIN = 2, MAX = 32;

    private static boolean tried;
    private static Class<?> tangible;
    private static Method getCasterUUID, doNotBarrier, getRadius;
    private static Field lst;

    private TangibleSize() {}

    private static boolean init() {
        if (tried) return tangible != null;
        tried = true;
        try {
            Class<?> c = Class.forName("stepsword.mahoutsukai.tile.boundary.TangibleBoundaryMahoujinTileEntity");
            getCasterUUID = c.getMethod("getCasterUUID");
            doNotBarrier = c.getMethod("doNotBarrier");
            getRadius = c.getMethod("getBarrierRadius");
            lst = c.getField("lst");
            tangible = c;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.info("Mahou Tsukai tangible boundary not found; boundary resizing is off");
        }
        return tangible != null;
    }

    /** The size set on this circle, or -1 for Mahou Tsukai's default. Called from TangibleRadiusMixin. */
    public static int stored(BlockEntity be) {
        net.minecraft.nbt.CompoundTag t = be.getPersistentData();
        return t.contains(KEY) ? Math.max(MIN, Math.min(MAX, t.getInt(KEY))) : -1;
    }

    private static boolean canControl(ServerPlayer p, BlockEntity be) {
        if (p.isCreative() && p.hasPermissions(2)) return true;
        try {
            Object caster = getCasterUUID.invoke(be);
            return caster == null || p.getUUID().equals(caster);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Crouch + right-click (any item in hand) on a Tangible Boundary circle. Returns true to cancel the click. */
    public static boolean onRightClick(Player player, Level level, BlockPos pos, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) return false; // crouching, whatever you hold
        if (!init()) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null || !tangible.isInstance(be)) return false;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return true;
        if (!canControl(sp, be)) {
            sp.displayClientMessage(Component.translatable("msg.mahou_familiars.tangible_not_yours").withStyle(ChatFormatting.RED), true);
            return true;
        }
        int r;
        try {
            r = (Integer) getRadius.invoke(be);
        } catch (Throwable t) {
            return true;
        }
        int radius = r;
        Network.sendOd(sp, OdProtocol.build(OdProtocol.S_TANGIBLE, buf -> {
            buf.writeLong(pos.asLong());
            buf.writeVarInt(Math.max(MIN, Math.min(MAX, radius)));
            buf.writeVarInt(MIN);
            buf.writeVarInt(MAX);
        }));
        return true;
    }

    /** From the size screen: take the old wall down and let Mahou Tsukai raise it at the new size. */
    public static void set(ServerPlayer p, BlockPos pos, int radius) {
        if (!init() || !p.level().isLoaded(pos)) return;
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64 * 64) return;
        BlockEntity be = p.level().getBlockEntity(pos);
        if (be == null || !tangible.isInstance(be) || !canControl(p, be)) return;
        int r = Math.max(MIN, Math.min(MAX, radius));
        try {
            if ((Integer) getRadius.invoke(be) == r) return;
            doNotBarrier.invoke(be);   // removes the wall at its current size
            be.getPersistentData().putInt(KEY, r);
            lst.set(be, null);         // Mahou Tsukai rebuilds its wall list (and the wall) on its next cycle
            be.setChanged();
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Failed to resize a Tangible Boundary", t);
            return;
        }
        int w = r * 2 + 1;
        p.displayClientMessage(Component.translatable("msg.mahou_familiars.tangible_size_set", w, w, w)
                .withStyle(ChatFormatting.GREEN), true);
    }

}

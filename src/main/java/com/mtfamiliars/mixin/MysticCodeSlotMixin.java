package com.mtfamiliars.mixin;

import com.mtfamiliars.registry.ModItems;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The three scroll slots of a Mahou Tsukai Mystic Code only accept the mod's own {@code SpellScroll}s. This lets the
 * Familiarise scroll in too, so it can be cast from a Mystic Code (see {@code MysticCodeCompat}). If Mahou Tsukai is
 * absent or changes, the injection is skipped instead of crashing.
 */
@Pseudo
@Mixin(targets = {
        "stepsword.mahoutsukai.capability.containers.MysticCodeInventory$1",
        "stepsword.mahoutsukai.capability.containers.MysticCodeInventory$2",
        "stepsword.mahoutsukai.capability.containers.MysticCodeInventory$3"
}, remap = false)
public abstract class MysticCodeSlotMixin {
    @Inject(method = {"m_5857_", "mayPlace"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mahouFamiliars$acceptFamiliarise(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if ((stack.is(ModItems.FAMILIARISE_SCROLL.get()) || stack.is(ModItems.SPAWN_SCROLL.get())) && !((Slot) (Object) this).hasItem()) {
            cir.setReturnValue(true);
        }
    }
}

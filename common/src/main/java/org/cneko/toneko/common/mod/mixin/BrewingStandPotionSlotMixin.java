package org.cneko.toneko.common.mod.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.cneko.toneko.common.mod.items.CatnipBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.inventory.BrewingStandMenu$PotionSlot")
public class BrewingStandPotionSlotMixin {
    @Inject(method = "mayPlaceItem(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void toneko$allowCatnipPotions(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (CatnipBrewing.isCatnipPotion(stack)) {
            cir.setReturnValue(true);
        }
    }

    // NeoForge adds an overload used by its menu and shift-click handling.
    @Inject(method = "mayPlaceItem(Lnet/minecraft/world/item/alchemy/PotionBrewing;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void toneko$allowCatnipPotions(PotionBrewing brewing, ItemStack stack,
                                                CallbackInfoReturnable<Boolean> cir) {
        toneko$allowCatnipPotions(stack, cir);
    }
}

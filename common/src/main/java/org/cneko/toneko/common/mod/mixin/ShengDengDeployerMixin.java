package org.cneko.toneko.common.mod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.items.ShengDengItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Create and Create Fly skip identical block items before dispatching right-click. Let the
// normal interaction handle capacity, permissions and consumption exactly once.
@Pseudo
@Mixin(targets = {
        "com.simibubi.create.content.kinetics.deployer.DeployerHandler",
        "com.zurrtum.create.content.kinetics.deployer.DeployerHandler"
}, remap = false)
public abstract class ShengDengDeployerMixin {
    @Inject(method = "shouldActivate(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void toneko$allowStoolStacking(ItemStack held, Level level, BlockPos pos,
                                                  Direction facing, CallbackInfoReturnable<Boolean> result) {
        if (held.getItem() instanceof ShengDengItem stool && level.getBlockState(pos).is(stool.getBlock())) {
            result.setReturnValue(true);
        }
    }
}

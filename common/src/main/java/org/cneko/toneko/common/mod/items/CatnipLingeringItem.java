package org.cneko.toneko.common.mod.items;

import net.minecraft.core.Position;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.util.NekoIds;
import org.jetbrains.annotations.NotNull;

/**
 * 滞留型猫薄荷水：喷溅型猫薄荷水 + 龙息在酿造台酿造。
 *
 * <p>生成投掷物时附加猫薄荷香气，落地后由药水云扩散。
 *
 * <p>瓶身材质用原版 {@code minecraft:item/lingering_potion} + {@code minecraft:item/potion_overlay}。
 */
public class CatnipLingeringItem extends LingeringPotionItem {
    public static final String ID = "catnip_lingering";

    public CatnipLingeringItem() {
        super(NekoIds.itemProps(ID).stacksTo(1)
                .component(DataComponents.POTION_CONTENTS, CatnipBrewing.baseContents())
                .component(DataComponents.TOOLTIP_DISPLAY, CatnipBrewing.HIDE_POTION_TOOLTIP));
    }

    @Override
    public @NotNull ItemStack getDefaultInstance() {
        ItemStack stack = super.getDefaultInstance();
        stack.set(DataComponents.POTION_CONTENTS, CatnipBrewing.baseContents());
        return stack;
    }

    @Override
    protected AbstractThrownPotion createPotion(ServerLevel level, LivingEntity shooter, ItemStack stack) {
        return super.createPotion(level, shooter, CatnipBrewing.projectileStack(stack));
    }

    @Override
    protected AbstractThrownPotion createPotion(Level level, Position pos, ItemStack stack) {
        return super.createPotion(level, pos, CatnipBrewing.projectileStack(stack));
    }

    @Override
    public @NotNull Component getName(@NotNull ItemStack stack) {
        return Component.translatable(this.getDescriptionId());
    }
}

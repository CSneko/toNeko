package org.cneko.toneko.common.mod.items;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

public class TeaTableItem extends BlockItem {
    public TeaTableItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("block.toneko.tea_table.tip").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("settlement.toneko.tip").withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("block.toneko.tea_table.layout").withStyle(ChatFormatting.GRAY));
    }
}

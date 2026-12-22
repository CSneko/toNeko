package org.cneko.toneko.common.mod.items;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.christmas.ChristmasEvent;
import org.cneko.toneko.common.mod.util.NekoIds;

public final class ChristmasGiftItem extends Item {
    public static final String ID = "christmas_gift";

    public ChristmasGiftItem() {
        super(NekoIds.itemProps(ID).stacksTo(16).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp) {
            ItemStack surprise = switch (player.getRandom().nextInt(10)) {
                case 0 -> new ItemStack(Items.GOLDEN_APPLE);
                case 1, 2 -> new ItemStack(ToNekoItems.CATNIP_SEED, 4);
                case 3, 4 -> new ItemStack(Items.COOKED_SALMON, 5);
                case 5, 6 -> new ItemStack(Items.AMETHYST_SHARD, 6);
                default -> new ItemStack(ToNekoItems.CATNIP_SANDWICH, 2);
            };
            if (!player.isCreative()) player.getItemInHand(hand).shrink(1);
            sp.sendSystemMessage(Component.translatable("message.toneko.holly.open", surprise.getHoverName(), surprise.getCount()));
            ChristmasEvent.give(sp, surprise);
            ChristmasEvent.give(sp, new ItemStack(Items.COOKIE, 3));
            sp.level().sendParticles(ParticleTypes.FIREWORK, sp.getX(), sp.getY() + 1, sp.getZ(), 15, 0.3, 0.3, 0.3, 0.08);
            ChristmasEvent.chime(sp.level(), sp.blockPosition());
        }
        return InteractionResult.SUCCESS;
    }
}

package org.cneko.toneko.common.mod.settlement;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.items.ToNekoItems;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Resolve mod registrations lazily (the two loaders bind them at different times). */
public enum Profession {
    NONE(() -> Blocks.AIR, 0, () -> Items.AIR, 0),
    FARMER(() -> Blocks.COMPOSTER, 1, () -> ToNekoItems.CATNIP_SEED, 4),
    ARTISAN(() -> ToNekoBlocks.NEKO_AGGREGATOR, 3, () -> ToNekoItems.NEKO_INGOT, 1),
    MAID(() -> ToNekoBlocks.TEA_TABLE, 2, () -> ToNekoItems.CATNIP_SANDWICH, 2),
    GUARD(() -> Blocks.GRINDSTONE, 1, () -> Items.ARROW, 12),
    FISHER(() -> Blocks.BARREL, 1, () -> Items.COOKED_COD, 4),
    SCHOLAR(() -> Blocks.LECTERN, 2, () -> Items.BOOK, 3),
    TAILOR(() -> ToNekoBlocks.LEGWEAR_WORKBENCH, 1, () -> Items.WHITE_WOOL, 4),
    EXPLORER(() -> Blocks.CARTOGRAPHY_TABLE, 3, () -> Items.COMPASS, 1);

    private final Supplier<Block> station;
    public final int price;
    private final Supplier<Item> goods;
    public final int amount;

    Profession(Supplier<Block> station, int price, Supplier<Item> goods, int amount) {
        this.station = station;
        this.price = price;
        this.goods = goods;
        this.amount = amount;
    }

    public Block station() { return station.get(); }
    public ItemStack offer() { return new ItemStack(goods.get(), amount); }
    public String key() { return "settlement.toneko.job." + name().toLowerCase(Locale.ROOT); }

    public static Profession at(Block block) {
        for (Profession job : JOBS) if (job.station() == block) return job;
        return NONE;
    }

    private static final List<Profession> JOBS = List.of(values()).subList(1, values().length);

    public boolean pay(List<ItemStack> bag) {
        if (this == NONE || bag.stream().filter(s -> s.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum() < price) {
            return false;
        }
        int left = price;
        for (ItemStack stack : bag) {
            if (!stack.is(Items.EMERALD)) continue;
            int take = Math.min(stack.getCount(), left);
            stack.shrink(take);
            left -= take;
            if (left == 0) break;
        }
        return true;
    }
}

package org.cneko.toneko.neoforge.items;

import org.cneko.toneko.common.mod.util.NekoIds;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.cneko.toneko.common.mod.blocks.CatnipBlock;
import org.cneko.toneko.common.mod.blocks.CoffeeCropBlock;
import org.cneko.toneko.common.mod.blocks.WildCoffeeBlock;
import org.cneko.toneko.common.mod.blocks.ClotheslineBlock;
import org.cneko.toneko.common.mod.blocks.PostStationBlock;
import org.cneko.toneko.common.mod.blocks.TeaTableBlock;
import org.cneko.toneko.common.mod.blocks.LegwearWorkbenchBlock;
import org.cneko.toneko.common.mod.blocks.NekoAggregatorBlock;
import org.cneko.toneko.common.mod.blocks.ShengDengBlock;
import org.cneko.toneko.common.mod.blocks.WildCatnipBlock;
import org.cneko.toneko.neoforge.ToNekoNeoForge;

import static org.cneko.toneko.common.mod.blocks.ToNekoBlocks.*;

public class ToNekoBlocks {
    public static DeferredHolder<Block, CatnipBlock> CATNIP_HOLDER;
    public static DeferredHolder<Block, WildCatnipBlock> WILD_CATNIP_HOLDER;
    public static DeferredHolder<Block, Block> NEKO_AGGREGATOR_BLOCK_HOLDER;
    public static DeferredHolder<Block, Block> NEKO_BLOCK_HOLDER;
    public static DeferredHolder<Block, Block> NEKO_DIAMOND_BLOCK_HOLDER;
    public static DeferredHolder<Block, ShengDengBlock> SHENG_DENG_HOLDER;
    public static DeferredHolder<Block, LegwearWorkbenchBlock> LEGWEAR_WORKBENCH_HOLDER;
    public static DeferredHolder<Block, ClotheslineBlock> CLOTHESLINE_HOLDER;
    public static DeferredHolder<Block, TeaTableBlock> TEA_TABLE_HOLDER;
    public static DeferredHolder<Block, PostStationBlock> POST_STATION_HOLDER;
    public static DeferredHolder<Block, CoffeeCropBlock> COFFEE_CROP_HOLDER;
    public static DeferredHolder<Block, WildCoffeeBlock> WILD_COFFEE_HOLDER;
    public static void init(){
        COFFEE_CROP_HOLDER = ToNekoNeoForge.BLOCKS.register("coffee_crop", CoffeeCropBlock::new);
        WILD_COFFEE_HOLDER = ToNekoNeoForge.BLOCKS.register("wild_coffee", WildCoffeeBlock::new);
        CATNIP_HOLDER = ToNekoNeoForge.BLOCKS.register("catnip", CatnipBlock::new);
        WILD_CATNIP_HOLDER = ToNekoNeoForge.BLOCKS.register("wild_catnip", WildCatnipBlock::new);
        NEKO_AGGREGATOR_BLOCK_HOLDER = ToNekoNeoForge.BLOCKS.register("neko_aggregator", () -> new NekoAggregatorBlock(NekoIds.blockProps("neko_aggregator")));
        NEKO_BLOCK_HOLDER = ToNekoNeoForge.BLOCKS.register("neko_block", () -> new Block(NekoIds.blockProps("neko_block").strength(5.0f).requiresCorrectToolForDrops()));
        NEKO_DIAMOND_BLOCK_HOLDER = ToNekoNeoForge.BLOCKS.register("neko_diamond_block", () -> new Block(NekoIds.blockProps("neko_diamond_block").strength(5.0f).requiresCorrectToolForDrops()));
        SHENG_DENG_HOLDER = ToNekoNeoForge.BLOCKS.register("sheng_deng", () -> new ShengDengBlock(NekoIds.blockProps("sheng_deng").strength(3.0f).sound(net.minecraft.world.level.block.SoundType.BAMBOO_WOOD).noOcclusion()));
        LEGWEAR_WORKBENCH_HOLDER = ToNekoNeoForge.BLOCKS.register("legwear_workbench", () -> new LegwearWorkbenchBlock(NekoIds.blockProps("legwear_workbench").strength(2.5f).sound(net.minecraft.world.level.block.SoundType.WOOD)));
        TEA_TABLE_HOLDER = ToNekoNeoForge.BLOCKS.register(TeaTableBlock.ID,
                () -> new TeaTableBlock(TeaTableBlock.tableProperties()));
        POST_STATION_HOLDER = ToNekoNeoForge.BLOCKS.register(PostStationBlock.ID,
                () -> new PostStationBlock(PostStationBlock.stationProperties()));
        CLOTHESLINE_HOLDER = ToNekoNeoForge.BLOCKS.register("clothesline", () -> new ClotheslineBlock(NekoIds.blockProps("clothesline").strength(2.0f).sound(net.minecraft.world.level.block.SoundType.WOOD).noOcclusion()));
    }

    public static void reg(){
        COFFEE_CROP = COFFEE_CROP_HOLDER.get();
        WILD_COFFEE = WILD_COFFEE_HOLDER.get();
        CATNIP = CATNIP_HOLDER.get();
        WILD_CATNIP = WILD_CATNIP_HOLDER.get();
        NEKO_AGGREGATOR = NEKO_AGGREGATOR_BLOCK_HOLDER.get();
        NEKO_BLOCK = NEKO_BLOCK_HOLDER.get();
        NEKO_DIAMOND_BLOCK = NEKO_DIAMOND_BLOCK_HOLDER.get();
        SHENG_DENG = SHENG_DENG_HOLDER.get();
        LEGWEAR_WORKBENCH = LEGWEAR_WORKBENCH_HOLDER.get();
        CLOTHESLINE = CLOTHESLINE_HOLDER.get();
        TEA_TABLE = TEA_TABLE_HOLDER.get();
        POST_STATION = POST_STATION_HOLDER.get();
    }
}

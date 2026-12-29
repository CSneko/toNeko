package org.cneko.toneko.neoforge.items;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.cneko.toneko.common.mod.blocks.ClotheslineBlockEntity;
import org.cneko.toneko.common.mod.blocks.PostStationBlock;
import org.cneko.toneko.common.mod.blocks.PostStationBlockEntity;
import org.cneko.toneko.common.mod.blocks.TeaTableBlock;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;
import org.cneko.toneko.neoforge.ToNekoNeoForge;

import static org.cneko.toneko.common.mod.blocks.ToNekoBlockEntities.*;

public class ToNekoBlockEntities {
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<ClotheslineBlockEntity>> CLOTHESLINE_HOLDER;

    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TeaTableBlockEntity>> TEA_TABLE_HOLDER;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<PostStationBlockEntity>> POST_STATION_HOLDER;

    public static void init() {
        TEA_TABLE_HOLDER = ToNekoNeoForge.BLOCK_ENTITY_TYPES.register(TeaTableBlock.ID,
                () -> build(TeaTableBlockEntity::new, ToNekoBlocks.TEA_TABLE_HOLDER.get()));
        POST_STATION_HOLDER = ToNekoNeoForge.BLOCK_ENTITY_TYPES.register(PostStationBlock.ID,
                () -> build(PostStationBlockEntity::new, ToNekoBlocks.POST_STATION_HOLDER.get()));
        CLOTHESLINE_HOLDER = ToNekoNeoForge.BLOCK_ENTITY_TYPES.register("clothesline",
                () -> build(ClotheslineBlockEntity::new, ToNekoBlocks.CLOTHESLINE_HOLDER.get()));
    }

    public static void reg() {
        CLOTHESLINE = CLOTHESLINE_HOLDER.get();
        TEA_TABLE = TEA_TABLE_HOLDER.get();
        POST_STATION = POST_STATION_HOLDER.get();
    }
}

package org.cneko.toneko.fabric.items;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.cneko.toneko.common.mod.blocks.ClotheslineBlockEntity;
import org.cneko.toneko.common.mod.blocks.TeaTableBlock;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;

import static org.cneko.toneko.common.Bootstrap.MODID;
import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;
import static org.cneko.toneko.common.mod.blocks.ToNekoBlockEntities.*;

public class ToNekoBlockEntities {
    public static void init() {
        TEA_TABLE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, toNekoLoc(TeaTableBlock.ID),
                build(TeaTableBlockEntity::new, org.cneko.toneko.common.mod.blocks.ToNekoBlocks.TEA_TABLE));
        CLOTHESLINE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(MODID, "clothesline"),
                build(ClotheslineBlockEntity::new, org.cneko.toneko.common.mod.blocks.ToNekoBlocks.CLOTHESLINE));
    }
}

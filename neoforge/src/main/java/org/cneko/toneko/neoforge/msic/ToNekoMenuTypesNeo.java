package org.cneko.toneko.neoforge.msic;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.cneko.toneko.common.mod.blocks.LegwearWorkbenchBlock;
import org.cneko.toneko.common.mod.blocks.NekoAggregatorBlock;

import static org.cneko.toneko.common.mod.recipes.ToNekoMenuTypes.*;
import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

public class ToNekoMenuTypesNeo {

    public static void init(IEventBus bus){
        bus.addListener(ToNekoMenuTypesNeo::onRegisterMenus);
    }

    public static void onRegisterMenus(RegisterEvent event) {
        event.register(Registries.MENU, helper -> {
            NEKO_AGGREGATOR = new MenuType<>(NekoAggregatorBlock.NekoAggregatorMenu::new, FeatureFlags.VANILLA_SET);
            LEGWEAR_WORKBENCH = new MenuType<>(LegwearWorkbenchBlock.LegwearWorkbenchMenu::new, FeatureFlags.VANILLA_SET);
            helper.register(toNekoLoc("neko_aggregator"), NEKO_AGGREGATOR);
            helper.register(toNekoLoc("legwear_workbench"), LEGWEAR_WORKBENCH);
        });
    }
}

package org.cneko.toneko.neoforge.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import org.cneko.toneko.common.mod.client.ToNekoKeyBindings;
import org.cneko.toneko.common.mod.client.events.ClientNetworkEvents;
import org.cneko.toneko.common.mod.client.events.ClientPlayerJoinEvent;
import org.cneko.toneko.common.mod.client.events.ClientTickEvent;
import org.cneko.toneko.common.mod.client.events.LegwearRustleHandler;
import org.cneko.toneko.common.mod.client.events.LegwearWetDripHandler;
import org.cneko.toneko.common.mod.client.events.HudRenderEvent;
import org.cneko.toneko.common.mod.client.renderers.AmmunitionRenderer;
import org.cneko.toneko.common.mod.client.renderers.ClotheslineBlockEntityRenderer;
import org.cneko.toneko.common.mod.client.renderers.FlySwordRenderer;
import org.cneko.toneko.common.mod.client.renderers.GhostNekoRenderer;
import org.cneko.toneko.common.mod.client.renderers.NekoBossRenderer;
import org.cneko.toneko.common.mod.client.renderers.NekoRenderer;
import org.cneko.toneko.common.mod.client.renderers.MushroomGirlRenderer;
import org.cneko.toneko.common.mod.client.renderers.SeatRenderer;
import org.cneko.toneko.common.mod.client.renderers.SpoiledWaterProjectileRenderer;
import org.cneko.toneko.common.mod.client.screens.ConfigScreen;
import org.cneko.toneko.common.mod.client.screens.LegwearWorkbenchScreen;
import org.cneko.toneko.common.mod.client.screens.NekoAggregatorScreen;
import org.cneko.toneko.common.mod.recipes.ToNekoMenuTypes;
import org.cneko.toneko.neoforge.client.model.ShengDengModelHook;
import org.cneko.toneko.neoforge.entities.ToNekoEntities;

import static org.cneko.toneko.common.Bootstrap.MODID;

@Environment(EnvType.CLIENT)
@Mod(value = MODID, dist = Dist.CLIENT)
@OnlyIn(Dist.CLIENT)
public class ToNekoNeoForgeClient {

    public ToNekoNeoForgeClient(IEventBus bus, ModContainer container){
        bus.addListener(ToNekoNeoForgeClient::registerEntityRenderers);
        bus.addListener(RegisterMenuScreensEvent.class, event -> {
            event.register(ToNekoMenuTypes.NEKO_AGGREGATOR, NekoAggregatorScreen::new);
            event.register(ToNekoMenuTypes.LEGWEAR_WORKBENCH, LegwearWorkbenchScreen::new);
        });
        // 省凳法棍：26.x 无 BEWLR/RegisterNamedRenderTypesEvent，改走模型烘焙后替换
        bus.addListener(ShengDengModelHook::onModifyBakingResult);
        // Curios 集成（可选依赖）：注册饰品槽上的猫耳/猫尾/猫爪渲染器
        if (net.neoforged.fml.ModList.get().isLoaded("curios")) {
            bus.addListener(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent.class,
                    event -> event.enqueueWork(
                            org.cneko.toneko.neoforge.client.items.NekoArmorCuriosRenderer::init));
        }
        ClientNetworkEvents.init();
        ClientPlayerJoinEvent.init();
        ClientTickEvent.init();
        HudRenderEvent.init();
        LegwearRustleHandler.init();
        LegwearWetDripHandler.init();
        ToNekoKeyBindings.init();
        container.registerExtensionPoint(IConfigScreenFactory.class, (a,b)->new ConfigScreen());

        org.cneko.toneko.common.mod.client.ToNekoClient.init();
    }

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(ToNekoEntities.CHRISTMAS_NEKO_HOLDER.get(), NekoRenderer::new);
        event.registerEntityRenderer(ToNekoEntities.COURIER_NEKO_HOLDER.get(), NekoRenderer::new);
        event.registerEntityRenderer(ToNekoEntities.MUSHROOM_GIRL_HOLDER.get(), MushroomGirlRenderer::new);
        event.registerEntityRenderer(ToNekoEntities.MUSHROOM_SPORE_HOLDER.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(
                ToNekoEntities.ADVENTURER_NEKO_HOLDER.get(),
                NekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.CRYSTAL_NEKO_HOLDER.get(),
                NekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.GHOST_NEKO_HOLDER.get(),
                GhostNekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.FIGHTING_NEKO_HOLDER.get(),
                NekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.AMMUNITION_ENTITY_HOLDER.get(),
                AmmunitionRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.MOUFLET_NEKO_BOSS_HOLDER.get(),
                NekoBossRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.RAVENN_HOLDER.get(),
                NekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.NOELLE_MAID_NEKO_HOLDER.get(),
                NekoRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.FLY_SWORD_HOLDER.get(),
                FlySwordRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.SEAT_ENTITY_HOLDER.get(),
                SeatRenderer::new
        );
        event.registerEntityRenderer(
                ToNekoEntities.SPOILED_WATER_PROJECTILE_HOLDER.get(),
                SpoiledWaterProjectileRenderer::new
        );
        event.registerBlockEntityRenderer(
                org.cneko.toneko.neoforge.items.ToNekoBlockEntities.CLOTHESLINE_HOLDER.get(),
                ClotheslineBlockEntityRenderer::new
        );
    }

}

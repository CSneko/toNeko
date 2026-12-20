package org.cneko.toneko.common.mod.client;

import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.cneko.gal.common.client.GalClient;
import org.cneko.toneko.common.mod.client.api.StompAnimations;
import org.cneko.toneko.common.mod.client.screens.NekoScreenRegistry;

import static org.cneko.toneko.common.Bootstrap.MODID;

public class ToNekoClient {
    public static void init(){
        // 启动Gal
        GalClient.init();
        // 注册 PlayerAnimator 踩踏动画层
        StompAnimations.init();
        NekoScreenRegistry.init();
        FabricLoader.getInstance().getModContainer(MODID).ifPresent(container -> {
            for (String name : new String[]{"moe", "classic_neko"}) {
                ResourceManagerHelper.registerBuiltinResourcePack(Identifier.fromNamespaceAndPath(MODID, name),
                        container, Component.translatable("resourcePack.toneko." + name), ResourcePackActivationType.NORMAL);
            }
        });
    }
}

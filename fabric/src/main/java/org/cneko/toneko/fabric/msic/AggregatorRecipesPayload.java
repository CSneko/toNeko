package org.cneko.toneko.fabric.msic;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import org.cneko.toneko.common.mod.recipes.ToNekoRecipes;

import java.util.List;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

public record AggregatorRecipesPayload(List<RecipeHolder<?>> recipes) implements CustomPacketPayload {
    public static final Type<AggregatorRecipesPayload> TYPE = new Type<>(toNekoLoc("aggregator_recipes"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AggregatorRecipesPayload> CODEC = StreamCodec.composite(
            RecipeHolder.STREAM_CODEC.apply(ByteBufCodecs.list()), AggregatorRecipesPayload::recipes,
            AggregatorRecipesPayload::new);

    static void register() {
        PayloadTypeRegistry.clientboundPlay().registerLarge(TYPE, CODEC, 64 * 1024 * 1024);
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            if (ServerPlayNetworking.canSend(player, TYPE)) {
                RecipeManager manager = (RecipeManager) player.level().recipeAccess();
                List<RecipeHolder<?>> recipes = manager.getRecipes().stream()
                        .filter(holder -> holder.value().getType() == ToNekoRecipes.NEKO_AGGREGATOR)
                        .toList();
                // Send an empty snapshot too, so a datapack reload can remove the last recipe.
                ServerPlayNetworking.send(player, new AggregatorRecipesPayload(recipes));
            }
        });
    }

    @Override
    public Type<AggregatorRecipesPayload> type() {
        return TYPE;
    }
}

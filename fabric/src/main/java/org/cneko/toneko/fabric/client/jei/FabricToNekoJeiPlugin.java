package org.cneko.toneko.fabric.client.jei;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeMap;
import org.cneko.toneko.common.mod.client.jei.ToNekoJeiPlugin;
import org.cneko.toneko.common.mod.recipes.NekoAggregatorRecipe;
import org.cneko.toneko.common.mod.recipes.ToNekoRecipes;
import org.cneko.toneko.fabric.msic.AggregatorRecipesPayload;

import java.util.Collection;

public final class FabricToNekoJeiPlugin extends ToNekoJeiPlugin {
    private static RecipeMap syncedRecipes = RecipeMap.EMPTY;

    public static void registerRecipeReceiver() {
        // The snapshot arrives before the vanilla recipe update that starts or reloads JEI.
        ClientPlayNetworking.registerGlobalReceiver(AggregatorRecipesPayload.TYPE,
                (payload, context) -> syncedRecipes = RecipeMap.create(payload.recipes()));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> syncedRecipes = RecipeMap.EMPTY);
    }

    @Override
    protected Collection<RecipeHolder<NekoAggregatorRecipe>> aggregatorRecipes() {
        return syncedRecipes.byType(ToNekoRecipes.NEKO_AGGREGATOR);
    }
}

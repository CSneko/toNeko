package org.cneko.toneko.neoforge.client.jei;

import mezz.jei.api.JeiPlugin;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.cneko.toneko.common.mod.client.jei.ToNekoJeiPlugin;
import org.cneko.toneko.common.mod.recipes.NekoAggregatorRecipe;
import org.cneko.toneko.common.mod.recipes.ToNekoRecipes;

import java.util.Collection;
import java.util.List;

@JeiPlugin
public final class NeoForgeToNekoJeiPlugin extends ToNekoJeiPlugin {
    private Collection<RecipeHolder<NekoAggregatorRecipe>> syncedRecipes = List.of();

    public NeoForgeToNekoJeiPlugin() {
        // JEI reacts to RecipesReceivedEvent at LOWEST priority.
        NeoForge.EVENT_BUS.addListener(RecipesReceivedEvent.class,
                event -> syncedRecipes = event.getRecipeMap().byType(ToNekoRecipes.NEKO_AGGREGATOR));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> syncedRecipes = List.of());
    }

    @Override
    protected Collection<RecipeHolder<NekoAggregatorRecipe>> aggregatorRecipes() {
        return syncedRecipes;
    }
}

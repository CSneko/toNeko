package org.cneko.toneko.common.mod.client.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.cneko.toneko.common.mod.blocks.NekoAggregatorBlock.NekoAggregatorMenu;
import org.cneko.toneko.common.mod.items.CatnipBrewing;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.recipes.NekoAggregatorRecipe;
import org.cneko.toneko.common.mod.recipes.ToNekoMenuTypes;
import org.cneko.toneko.common.mod.recipes.ToNekoRecipes;

import java.util.Collection;
import java.util.List;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

public abstract class ToNekoJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return toNekoLoc("jei");
    }

    private static IRecipeHolderType<NekoAggregatorRecipe> aggregatorType() {
        return IRecipeType.create(ToNekoRecipes.NEKO_AGGREGATOR);
    }

    protected abstract Collection<RecipeHolder<NekoAggregatorRecipe>> aggregatorRecipes();

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new NekoAggregatorCategory(aggregatorType(), registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(aggregatorType(), List.copyOf(aggregatorRecipes()));
        registration.addRecipes(RecipeTypes.BREWING, List.of(
                brewingRecipe(registration, ToNekoItems.CATNIP,
                        PotionContents.createItemStack(Items.POTION, Potions.WATER), "catnip_water"),
                brewingRecipe(registration, Items.GUNPOWDER,
                        CatnipBrewing.newStack(ToNekoItems.CATNIP_WATER), "catnip_splash"),
                brewingRecipe(registration, Items.DRAGON_BREATH,
                        CatnipBrewing.newStack(ToNekoItems.CATNIP_SPLASH), "catnip_lingering")
        ));
    }

    private static IJeiBrewingRecipe brewingRecipe(IRecipeRegistration registration, Item reagent,
                                                  ItemStack input, String path) {
        ItemStack ingredient = reagent.getDefaultInstance();
        return registration.getVanillaRecipeFactory().createBrewingRecipe(List.of(ingredient), input,
                CatnipBrewing.resultFor(ingredient, input), toNekoLoc("/brewing/" + path));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addCraftingStation(aggregatorType(), ToNekoItems.NEKO_AGGREGATOR_ITEM);
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(NekoAggregatorMenu.class, ToNekoMenuTypes.NEKO_AGGREGATOR,
                aggregatorType(), 0, 9, 10, 36);
    }
}

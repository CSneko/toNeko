package org.cneko.toneko.common.mod.client.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.recipes.NekoAggregatorRecipe;

final class NekoAggregatorCategory extends AbstractRecipeCategory<RecipeHolder<NekoAggregatorRecipe>> {
    private final IDrawable arrow;

    NekoAggregatorCategory(IRecipeHolderType<NekoAggregatorRecipe> type, IGuiHelper gui) {
        super(type, Component.translatable("item.toneko.neko_aggregator"),
                gui.createDrawableItemLike(ToNekoItems.NEKO_AGGREGATOR_ITEM), 132, 68);
        this.arrow = gui.getRecipeArrow();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<NekoAggregatorRecipe> holder, IFocusGroup focuses) {
        var pattern = holder.value().pattern;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                var slot = builder.addInputSlot(1 + column * 18, 1 + row * 18).setStandardSlotBackground();
                if (row < pattern.height() && column < pattern.width()) {
                    pattern.ingredients().get(row * pattern.width() + column).ifPresent(slot::add);
                }
            }
        }
        builder.addOutputSlot(103, 19).setOutputSlotBackground().add(holder.value().resultStack());
    }

    @Override
    public void draw(RecipeHolder<NekoAggregatorRecipe> holder, IRecipeSlotsView slots, GuiGraphicsExtractor graphics,
                     double mouseX, double mouseY) {
        arrow.draw(graphics, 64, 18);
        String amount = Double.toString(holder.value().energy);
        if (amount.endsWith(".0")) {
            amount = amount.substring(0, amount.length() - 2);
        }
        Component cost = Component.translatable("jei.toneko.neko_aggregator.energy", amount);
        graphics.text(Minecraft.getInstance().font, cost, 1, 58, 0xFF404040, false);
    }
}

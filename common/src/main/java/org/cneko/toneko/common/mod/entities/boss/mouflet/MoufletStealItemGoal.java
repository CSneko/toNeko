package org.cneko.toneko.common.mod.entities.boss.mouflet;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.cneko.toneko.common.mod.items.CatnipItem;

public class MoufletStealItemGoal extends Goal {
    private final MoufletNekoBoss boss;
    private long lastStealFoodTime = 0;
    private long lastStealWeaponTime = 0;
    private long lastStealCatnipTime = 0;
    private static final long CATNIP_COOLDOWN = 100; // 猫薄荷独立冷却 5 秒

    public MoufletStealItemGoal(MoufletNekoBoss boss) {
        this.boss = boss;
        // 不设置标志 —— 本 Goal 只遍历玩家背包，不控制移动或观察
    }

    @Override
    public boolean canUse() {
        if (boss.isPetMode() || boss.distracted() || !boss.isFighting()) return false;
        if (!(boss.getTarget() instanceof Player player) || player.isCreative() || player.isSpectator()
                || boss.distanceToSqr(player) > 64 || !boss.hasLineOfSight(player)) return false;
        long now = boss.level().getGameTime();
        return now - lastStealCatnipTime >= CATNIP_COOLDOWN
                || now - lastStealFoodTime >= 300
                || (boss.getHealth() < boss.getMaxHealth() * 0.6 && now - lastStealWeaponTime >= 400);
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    @Override
    public void start() {
        if (!(boss.getTarget() instanceof Player player)) return;
        long now = boss.level().getGameTime();
        var items = player.getInventory().getNonEquipmentItems();
        if (now - lastStealCatnipTime >= CATNIP_COOLDOWN) {
            lastStealCatnipTime = now;
            for (ItemStack stack : items) {
                if (stack.getItem() instanceof CatnipItem && stealOne(stack)) {
                    boss.fumble("catnip", 40);
                    return;
                }
            }
        }
        if (boss.getHealth() < boss.getMaxHealth() * 0.6 && now - lastStealWeaponTime >= 400) {
            lastStealWeaponTime = now;
            for (ItemStack stack : items) {
                ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
                if (modifiers == null) continue;
                double damage = modifiers.modifiers().stream()
                        .filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE)
                                && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE)
                        .mapToDouble(e -> e.modifier().amount()).sum();
                if (damage + 1 > 10) {
                    // She grabs the wrong end and hands it straight back. Never delete equipment.
                    boss.fumble("weapon", 60);
                    return;
                }
            }
        }
        if (now - lastStealFoodTime >= 300) {
            lastStealFoodTime = now;
            for (ItemStack stack : items) {
                if (stack.has(DataComponents.FOOD) && !(stack.getItem() instanceof CatnipItem)
                        && stealOne(stack)) return;
            }
        }
    }

    private boolean stealOne(ItemStack stack) {
        if (!boss.eatOrStoreFood(stack.copyWithCount(1))) return false;
        stack.shrink(1);
        return true;
    }
}

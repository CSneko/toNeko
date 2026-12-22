package org.cneko.toneko.common.mod.items;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import org.cneko.toneko.common.mod.client.items.NekoArmorRenderer;
import org.cneko.toneko.common.mod.util.NekoIds;

public final class ChristmasArmorItem extends NekoArmor<ChristmasArmorItem> {
    public static final String HAT = "christmas_hat";
    public static final String TAIL = "christmas_tail";
    private final EquipmentSlot slot;

    public ChristmasArmorItem(ArmorMaterial material, String id) {
        super(NekoIds.itemProps(id).humanoidArmor(material, HAT.equals(id) ? ArmorType.HELMET : ArmorType.CHESTPLATE)
                .rarity(Rarity.RARE).stacksTo(1));
        slot = HAT.equals(id) ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
    }

    @Override
    public Object getRenderer() {
        return new NekoArmorRenderer.ChristmasRenderer<>();
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity wearer, EquipmentSlot equipped) {
        super.inventoryTick(stack, level, wearer, equipped);
        if (equipped != slot || !(wearer instanceof Player player) || player.isSpectator()
                || player.isInvisible() || player.isShiftKeyDown() || !player.onGround()
                || player.getKnownMovement().horizontalDistanceSqr() < 0.0025) return;
        if (slot == EquipmentSlot.HEAD && player.tickCount % 12 == 0) {
            level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getEyeY() + 0.55, player.getZ(),
                    2, 0.18, 0.06, 0.18, 0.015);
        } else if (slot == EquipmentSlot.CHEST && player.tickCount % 60 == 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(),
                    SoundSource.PLAYERS, 0.14f, 1.7f);
        }
    }
}

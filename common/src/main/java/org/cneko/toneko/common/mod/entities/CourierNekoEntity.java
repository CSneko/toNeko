package org.cneko.toneko.common.mod.entities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.mail.MailSavedData;
import org.cneko.toneko.common.mod.mail.MailService;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Resident courier catgirl assigned to a Post Station.
 * Uses the existing GeckoLib "courier" variant model, texture, and animations.
 */
public class CourierNekoEntity extends NekoEntity {
    private Optional<BlockPos> homeStation = Optional.empty();
    private final Map<UUID, Long> notifyCooldowns = new HashMap<>();
    private int animCooldown = 0;

    public CourierNekoEntity(EntityType<? extends NekoEntity> type, Level level) {
        super(type, level);
        setCustomName(Component.translatable("entity.toneko.courier_neko"));
        setSkin("courier");
    }

    public Optional<BlockPos> getHomeStation() {
        return homeStation;
    }

    public void setHomeStation(BlockPos pos) {
        this.homeStation = Optional.ofNullable(pos);
    }

    @Override
    public String getDefaultSkin() {
        return "courier";
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean supportsSexualBreeding() {
        return false;
    }

    @Override
    public NekoEntity getBreedOffspring(ServerLevel level, INeko other) {
        return null;
    }

    @Override
    public boolean giftItem(Player player, ItemStack stack) {
        return false;
    }

    @Override
    public void slowTick() {
        // Resident courier skips random wandering / proactive AI chat spam
    }

    @Override
    public void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 8.0f));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (animCooldown > 0) animCooldown--;

        if (tickCount % 20 == 0) {
            updateStationAndMailBehavior(level);
        }
    }

    private void updateStationAndMailBehavior(ServerLevel level) {
        // Verify home station still exists if loaded
        if (homeStation.isPresent() && level.hasChunkAt(homeStation.get())) {
            BlockPos home = homeStation.get();
            if (!level.getBlockState(home).is(ToNekoBlocks.POST_STATION)) {
                homeStation = Optional.empty();
            }
        }

        MailSavedData data = MailSavedData.get(level);
        List<ServerPlayer> nearby = level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(10.0));
        ServerPlayer mailPlayer = null;
        int unread = 0;
        for (ServerPlayer p : nearby) {
            if (p.isSpectator()) continue;
            int u = data.countUnread(p.getUUID());
            if (u > 0) {
                mailPlayer = p;
                unread = u;
                break;
            }
        }

        if (mailPlayer != null) {
            // Visually hold a letter in right hand while greeting players with unread mail
            if (!getItemBySlot(EquipmentSlot.MAINHAND).is(ToNekoItems.LETTER)) {
                setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ToNekoItems.LETTER));
            }
            getLookControl().setLookAt(mailPlayer, 30.0f, 30.0f);
            double distSq = distanceToSqr(mailPlayer);
            if (distSq > 9.0) {
                getNavigation().moveTo(mailPlayer, 0.85);
            } else {
                getNavigation().stop();
                long now = level.getGameTime();
                long last = notifyCooldowns.getOrDefault(mailPlayer.getUUID(), 0L);
                if (now - last >= 1200L && animCooldown == 0) {
                    notifyCooldowns.put(mailPlayer.getUUID(), now);
                    if (level.getRandom().nextFloat() < 0.12f) {
                        playExpressAnim("trip");
                    } else {
                        playExpressAnim("bow");
                    }
                    animCooldown = 40;
                    mailPlayer.sendOverlayMessage(Component.translatable("mail.toneko.courier.has_mail", unread));
                }
            }
            return;
        }

        // Clear held letter when no nearby player has unread mail
        if (getItemBySlot(EquipmentSlot.MAINHAND).is(ToNekoItems.LETTER)) {
            setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }

        // Stay near home post station
        if (homeStation.isPresent()) {
            BlockPos home = homeStation.get();
            double distSq = distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            if (distSq > 81.0) {
                getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.9);
            } else if (distSq > 16.0 && level.getRandom().nextInt(5) == 0) {
                getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.7);
            }
        }
    }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.SUCCESS;
        }

        ItemStack stack = player.getMainHandItem();
        if (player.isShiftKeyDown() && (stack.is(Items.COOKED_COD)
                || stack.is(Items.COOKED_SALMON)
                || stack.is(ToNekoItems.CATNIP_SANDWICH))) {
            if (!player.isCreative()) stack.shrink(1);
            sp.level().sendParticles(ParticleTypes.HEART, getX(), getEyeY(), getZ(), 6, 0.3, 0.2, 0.3, 0.03);
            playExpressAnim("happy_jump");
            sp.sendOverlayMessage(Component.translatable("mail.toneko.courier.fed"));
            return InteractionResult.SUCCESS;
        }

        MailService.openPostStation(sp, homeStation.orElse(blockPosition()), Optional.of(this));
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean hurtServer(ServerLevel serverLevel, @NotNull DamageSource source, float amount) {
        if (source.getEntity() instanceof ServerPlayer sp && animCooldown == 0) {
            playExpressAnim("shy");
            animCooldown = 40;
            sp.sendOverlayMessage(Component.translatable("mail.toneko.courier.protected"));
        }
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        homeStation.ifPresent(pos -> out.store("HomeStation", BlockPos.CODEC, pos));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        homeStation = in.read("HomeStation", BlockPos.CODEC);
        setSkin("courier");
    }
}

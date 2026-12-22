package org.cneko.toneko.common.mod.entities;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.advencements.ToNekoCriteria;
import org.cneko.toneko.common.mod.christmas.ChristmasData;
import org.cneko.toneko.common.mod.christmas.ChristmasData.Step;
import org.cneko.toneko.common.mod.christmas.ChristmasEvent;
import org.cneko.toneko.common.mod.christmas.JingleBells;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.util.NekoLevelUtil;

import java.time.LocalDate;
import java.util.UUID;

/** A temporary visitor. A visit is addressed to one player even in a crowded settlement. */
public final class ChristmasNekoEntity extends NekoEntity {
    private UUID recipient;
    private boolean tea;
    private boolean tripped;
    private int pauseUntil;
    private int deliverAt;
    private int leaveAt = 1200;
    private boolean greeted;

    public ChristmasNekoEntity(EntityType<? extends NekoEntity> type, Level level) {
        super(type, level);
        setCustomName(Component.translatable("entity.toneko.christmas_neko"));
    }

    public void beginVisit(ServerPlayer player, boolean tea) {
        recipient = player.getUUID();
        this.tea = tea;
        setNekoEnergy(getMaxNekoEnergy());
    }

    @Override public String getDefaultSkin() { return "holly"; }
    @Override public boolean canBeLeashed() { return false; }
    @Override public boolean supportsSexualBreeding() { return false; }
    @Override public NekoEntity getBreedOffspring(ServerLevel level, INeko other) { return null; }
    @Override public void registerGoals() {} // No wandering, picking up loot or taking a resident's bed.
    @Override public void slowTick() {} // No proactive chat or persistent companion state.
    @Override public boolean giftItem(Player player, ItemStack stack) { return false; }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (recipient == null || !(level.getEntity(recipient) instanceof ServerPlayer player)
                || player.isSpectator() || !player.isAlive()
                || player.isSleeping() || distanceToSqr(player) > 32 * 32 || tickCount >= leaveAt
                || NekoLevelUtil.getDayTime(level) < (tea ? 11000 : 12000)
                || (tickCount % 20 == 0 && ChristmasData.season(LocalDate.now()) == 0)) {
            leave(level);
            return;
        }
        if (!tea) JingleBells.arrival(level, this);
        getLookControl().setLookAt(player, 30, 30);
        if (tickCount < pauseUntil) return;
        if (deliverAt > 0) {
            if (tickCount >= deliverAt) {
                deliverAt = 0;
                if (distanceToSqr(player) <= 16 && hasLineOfSight(player)) {
                    ChristmasEvent.deliver(player, LocalDate.now(), false);
                    greet(player);
                }
            }
            return;
        }
        if (greeted) return;
        double distance = distanceToSqr(player);
        if (!tea && !tripped && tickCount > 8 && hasLineOfSight(player)
                && player.getLookAngle().dot(getEyePosition().subtract(player.getEyePosition()).normalize()) > 0.94) {
            tripped = true;
            getNavigation().stop();
            playExpressAnim("trip");
            say(player, "caught");
            pauseUntil = tickCount + 26;
            return;
        }
        if (distance <= 6.25 && hasLineOfSight(player)) {
            if (tickCount >= 16) offer(player);
        } else if (tickCount % 10 == 0) {
            getNavigation().moveTo(player, 0.85);
        }
    }

    private void offer(ServerPlayer player) {
        getNavigation().stop();
        if (ChristmasData.get(player.level()).hasGift(recipient, LocalDate.now())) {
            playExpressAnim("wave");
            greet(player);
        } else {
            // Holly's exported hug track raises the Present bone at the handoff.
            playExpressAnim("hug");
            deliverAt = tickCount + 32;
        }
    }

    private void greet(ServerPlayer player) {
        greeted = true;
        leaveAt = tickCount + 800;
        hint(player, LocalDate.now());
    }

    private void hint(ServerPlayer player, LocalDate today) {
        var data = ChristmasData.get(player.level());
        if (tea && player.getVehicle() instanceof SeatEntity seat && seat.isTeaSeat()
                && data.advance(recipient, today, Step.TEA)) {
            playExpressAnim("shy");
            say(player, "wish");
        }
        say(player, switch (data.step(recipient, today)) {
            case BELL -> "hint";
            case SHARE -> "share";
            case TEA -> "tea";
            case INVITE -> "invite";
            default -> "hello";
        });
    }

    /** A saved companion uses the regular adventurer AI, inventory, settlement and ghost lifecycle. */
    private void moveIn(ServerPlayer player, LocalDate today) {
        var level = player.level();
        var data = ChristmasData.get(level);
        if (data.step(recipient, today) != Step.INVITE) return;
        var home = ToNekoEntities.ADVENTURER_NEKO.create(level, EntitySpawnReason.TRIGGERED);
        if (home == null) return;
        home.snapTo(getX(), getY(), getZ(), getYRot(), getXRot());
        home.setCustomName(Component.literal("Holly"));
        home.finalizeSpawn(level, level.getCurrentDifficultyAt(blockPosition()), EntitySpawnReason.TRIGGERED, null);
        home.setSkin("holly");
        home.addOwnerIfNotExist(recipient);
        home.setPersistenceRequired();
        if (!level.addFreshEntity(home)) return;
        if (!data.advance(recipient, today, Step.INVITE)) {
            home.discard();
            return;
        }
        if (!player.isCreative()) player.getMainHandItem().shrink(1);
        discard();
        home.followOwner(player);
        home.playHugEffect();
        ChristmasEvent.give(player, new ItemStack(ToNekoItems.CHRISTMAS_TAIL));
        ToNekoCriteria.TAME_NEKO.trigger(player);
        say(player, "home");
        ChristmasEvent.chime(level, home.blockPosition());
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND
                || player.isSpectator() || isRemoved()) return InteractionResult.SUCCESS;
        if (!player.getUUID().equals(recipient)) {
            say(sp, "other");
            return InteractionResult.SUCCESS;
        }
        LocalDate today = LocalDate.now();
        if (ChristmasData.season(today) == 0 || tickCount < pauseUntil || deliverAt > 0) return InteractionResult.SUCCESS;
        if (!greeted) {
            offer(sp);
            return InteractionResult.SUCCESS;
        }
        var data = ChristmasData.get(sp.level());
        var stack = player.getMainHandItem();
        if (stack.is(ToNekoItems.CONTRACT) && data.step(recipient, today) == Step.INVITE) {
            moveIn(sp, today);
            return InteractionResult.SUCCESS;
        }
        if (data.hasBell(recipient, today)) {
            playExpressAnim("purr");
            hint(sp, today);
        } else if ((stack.is(Items.COOKED_COD) || stack.is(Items.COOKED_SALMON) || stack.is(ToNekoItems.CATNIP_SANDWICH))
                && data.claimBell(recipient, today)) {
            if (!player.isCreative()) stack.shrink(1);
            ChristmasEvent.give(sp, new ItemStack(ToNekoItems.CHRISTMAS_BELL));
            sp.level().sendParticles(ParticleTypes.HEART, getX(), getEyeY(), getZ(), 7, 0.35, 0.2, 0.35, 0.03);
            playExpressAnim("happy_jump");
            say(sp, "thanks");
            ChristmasEvent.chime(sp.level(), blockPosition());
            say(sp, "share");
            if (!tea) leaveAt = tickCount + 400; // Stay through the chorus at tea.
        } else {
            say(sp, "hint");
        }
        pauseUntil = tickCount + 30;
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (!isRemoved() && source.getEntity() instanceof ServerPlayer sp && sp.getUUID().equals(recipient)) {
            say(sp, "coal");
            ChristmasEvent.give(sp, new ItemStack(Items.COAL));
            leave(level);
        }
        return false;
    }

    private void say(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable("message.toneko.holly." + key));
    }

    private void leave(ServerLevel level) {
        level.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 1, getZ(), 38, 0.35, 0.6, 0.35, 0.06);
        discard();
    }
}

package org.cneko.toneko.common.mod.christmas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.SeatEntity;
import org.cneko.toneko.common.mod.entities.boss.NekoBoss;
import org.cneko.toneko.common.mod.entities.ToNekoEntities;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.util.NekoLevelUtil;

import java.time.LocalDate;

public final class ChristmasEvent {
    private ChristmasEvent() {}

    private static boolean eligible(ServerPlayer player) {
        return player.level().dimension() == Level.OVERWORLD && player.isAlive() && !player.isSpectator();
    }

    private static long day(ServerLevel level) {
        return Math.floorDiv(level.getOverworldClockTime(), 24000L);
    }

    public static void startSleep(ServerPlayer player) {
        if (eligible(player) && NekoLevelUtil.isNight(player.level()) && ChristmasData.season(LocalDate.now()) != 0) {
            ChristmasData.get(player.level()).sleep(player.getUUID(), day(player.level()));
        }
    }

    public static void wake(ServerPlayer player) {
        if (!eligible(player)) return;
        var today = LocalDate.now();
        if (ChristmasData.season(today) != 0 && ChristmasData.get(player.level()).wokeNextDay(player.getUUID(), day(player.level()))
                && NekoLevelUtil.isDay(player.level())) deliver(player, today, true);
    }

    public static boolean deliver(ServerPlayer player, LocalDate today, boolean slept) {
        if (!eligible(player) || !ChristmasData.get(player.level()).claimGift(player.getUUID(), today)) return false;
        give(player, new ItemStack(ToNekoItems.CHRISTMAS_GIFT));
        player.sendSystemMessage(Component.translatable(slept ? "message.toneko.holly.wake" : "message.toneko.holly.gift"));
        player.level().sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 1, player.getZ(),
                24, 0.5, 0.5, 0.5, 0.03);
        chime(player.level(), player.blockPosition());
        return true;
    }

    /** Keep overflow at the recipient's feet and reserve pickup for them. */
    public static void give(ServerPlayer player, ItemStack stack) {
        var inventory = player.getInventory();
        if (inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(stack) >= 0) {
            inventory.add(stack);
        }
        if (!stack.isEmpty()) {
            var dropped = player.drop(stack, false);
            if (dropped != null) {
                dropped.setTarget(player.getUUID());
                dropped.setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    public static void chime(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.75f, 1.5f);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 100 != 0) return;
        var level = server.overworld();
        long time = NekoLevelUtil.getDayTime(level);
        if (time < 13000 || time >= 22800) return;
        LocalDate today = LocalDate.now();
        if (ChristmasData.season(today) == 0) return;
        for (var player : level.players()) {
            if (eligible(player) && !player.isSleeping() && player.onGround()) visit(player, today, false);
        }
    }

    /** Sitting for tea lets a player arrange a visit before the residents go to bed. */
    public static void tea(ServerPlayer player, boolean atCenter) {
        LocalDate today = LocalDate.now();
        if (!eligible(player) || ChristmasData.season(today) == 0) return;
        var step = ChristmasData.get(player.level()).step(player.getUUID(), today);
        if (atCenter || step == ChristmasData.Step.TEA || step == ChristmasData.Step.INVITE) visit(player, today, true);
        if (player.getVehicle() instanceof SeatEntity seat && seat.getTeaTable() != null
                && player.level().getBlockEntity(seat.getTeaTable()) instanceof TeaTableBlockEntity table) {
            table.playChristmasSong(player.level(), player, true);
        }
    }

    public static boolean shareCookie(ServerPlayer player, NekoEntity neko) {
        if (!eligible(player) || !player.isShiftKeyDown() || !player.getMainHandItem().is(Items.COOKIE)
                || !neko.isAlive() || !neko.isNeko() || neko instanceof NekoBoss || neko instanceof ChristmasNekoEntity
                || !player.isWithinEntityInteractionRange(neko, 0)) return false;
        LocalDate today = LocalDate.now();
        if (ChristmasData.season(today) == 0) return false;
        var data = ChristmasData.get(player.level());
        if (data.step(player.getUUID(), today) != ChristmasData.Step.SHARE) return false;
        if (neko.giftItem(player, player.getMainHandItem())
                && data.advance(player.getUUID(), today, ChristmasData.Step.SHARE)) {
            neko.playExpressAnim("happy_jump");
            give(player, new ItemStack(ToNekoItems.CHRISTMAS_HAT));
            ChristmasCard.write(player, neko);
            player.sendSystemMessage(Component.translatable("message.toneko.holly.tea"));
        }
        return true;
    }

    private static void visit(ServerPlayer player, LocalDate today, boolean tea) {
        ServerLevel level = player.level();
        var data = ChristmasData.get(level);
        var id = player.getUUID();
        long night = day(level);
        // Once Holly moves in, post her daily parcel without spawning a second Holly.
        if (data.step(id, today) == ChristmasData.Step.HOME) {
            if (!tea && !data.hasGift(id, today)) deliver(player, today, false);
            return;
        }
        if (data.visited(id, night)) return;
        ChristmasNekoEntity holly = null;
        // Prefer a spot behind the player. Never load terrain or carve out a spawn space.
        Direction back = player.getDirection().getOpposite();
        for (int radius : new int[]{5, 3, 2}) {
            for (Direction side : new Direction[]{back, back.getClockWise(), back.getCounterClockWise(), back.getOpposite()}) {
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos pos = player.blockPosition().relative(side, radius).above(dy);
                    if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                            || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                            || !level.isEmptyBlock(pos.above())) continue;
                    var floor = level.getBlockState(pos);
                    if (!floor.isAir() && !floor.is(Blocks.SNOW) && !floor.is(Blocks.SHORT_GRASS)) continue;
                    var shape = floor.getCollisionShape(level, pos);
                    double height = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
                    var spot = Vec3.atBottomCenterOf(pos).add(0, height, 0);
                    if (holly == null) {
                        holly = ToNekoEntities.CHRISTMAS_NEKO.create(level, EntitySpawnReason.TRIGGERED);
                        if (holly == null) return;
                    }
                    holly.snapTo(spot.x, spot.y, spot.z, player.getYRot(), 0);
                    if (!level.noCollision(holly) || !holly.hasLineOfSight(player)) continue;
                    holly.beginVisit(player, tea);
                    if (level.addFreshEntity(holly)) {
                        data.markVisit(id, night);
                        if (tea && player.getVehicle() instanceof SeatEntity seat && seat.getTeaTable() != null
                                && level.getBlockEntity(seat.getTeaTable()) instanceof TeaTableBlockEntity table) {
                            table.seatVisitor(level, holly);
                        }
                        if (tea) chime(level, holly.blockPosition());
                        player.sendOverlayMessage(Component.translatable("message.toneko.holly.arrival"));
                    }
                    return;
                }
            }
        }
    }
}

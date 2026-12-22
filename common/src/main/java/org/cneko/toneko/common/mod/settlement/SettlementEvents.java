package org.cneko.toneko.common.mod.settlement;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;
import org.cneko.toneko.common.mod.christmas.ChristmasEvent;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.SeatEntity;

import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.SettlementBoard.*;

public final class SettlementEvents {
    public static void init() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, damage, blocked) -> {
            if (blocked || damage <= 0 || !(entity instanceof NekoEntity neko)
                    || !(neko.level() instanceof ServerLevel level) || !(source.getEntity() instanceof Monster mob)) return;
            var v = SettlementData.get(level).village(neko.getUUID());
            if (v != null && v.contains(neko.blockPosition()) && !neko.isAlliedTo(mob)) warn(level, v, mob);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof Monster mob) || !(mob.level() instanceof ServerLevel level)
                    || !SettlementWork.threat(mob)) return;
            var data = SettlementData.get(level);
            boolean paid = false;
            for (var v : data.villages) {
                var alert = v.board.alert().orElse(null);
                if (alert == null || !alert.target().equals(mob.getUUID())) continue;
                v.board = v.board.clearAlert();
                data.setDirty();
                if (!paid && level.getGameTime() < alert.until() && v.contains(mob.blockPosition())
                        && source.getEntity() instanceof ServerPlayer player && v.contains(player.blockPosition())) {
                    paid = true;
                    reward(player, v, DEFENSE_XP);
                }
            }
        });
    }

    static void warn(ServerLevel level, Settlement v, Monster mob) {
        if (!v.active() || !v.contains(mob.blockPosition()) || !SettlementWork.threat(mob)) return;
        var next = v.board.warn(mob.getUUID(), mob.blockPosition(), level.getGameTime());
        if (v.board == next) return;
        v.board = next;
        v.growth.interruptVisit();
        SettlementData.get(level).setDirty();
        mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 1200, 0, false, false));
        for (var player : level.players()) {
            if (v.contains(player.blockPosition())) player.sendSystemMessage(Component.translatable(
                    "settlement.toneko.alarm", mob.getDisplayName(), mob.blockPosition().toShortString(), DEFENSE_XP));
        }
    }

    static void refresh(ServerLevel level, Settlement v) {
        var old = v.board;
        v.board = old.refresh(v, level.getOverworldClockTime(), level.getRandom());
        var alert = v.board.alert().orElse(null);
        if (alert != null && (level.getGameTime() >= alert.until()
                || !(level.getEntity(alert.target()) instanceof Monster mob) || !mob.isAlive()
                || !v.contains(mob.blockPosition()) || !SettlementWork.threat(mob))) {
            v.board = v.board.clearAlert();
        }
        if (!old.equals(v.board)) SettlementData.get(level).setDirty();
    }

    public static void onSeated(ServerPlayer player) {
        var level = player.level();
        if (Settlement.activity(level.getOverworldClockTime()) != Settlement.Activity.TEA
                || !(player.getVehicle() instanceof SeatEntity seat)) return;
        var v = SettlementData.get(level).nearby(player.blockPosition());
        boolean atCenter = v != null && v.active() && seat.isAtTeaTable(v.center);
        if (seat.isTeaSeat()) ChristmasEvent.tea(player, atCenter);
        if (atCenter) {
            refresh(level, v);
            checkTea(level, v);
        }
    }

    static void checkTea(ServerLevel level, Settlement v) {
        if (v.board.gathering().filter(Gathering::tea).isEmpty()
                || Settlement.activity(level.getOverworldClockTime()) != Settlement.Activity.TEA) return;
        for (var seat : TeaTableBlockEntity.findSeats(level, v.center)) {
            if (seat.getFirstPassenger() instanceof ServerPlayer player
                    && v.residents.keySet().stream().anyMatch(id -> level.getEntity(id) instanceof NekoEntity n
                    && n.isAlive() && v.center.distSqr(n.blockPosition()) <= 64)) {
                gather(player, v);
                return;
            }
        }
    }

    static String submit(ServerPlayer player, Settlement v, UUID id) {
        refresh(player.level(), v);
        var bag = player.getInventory().getNonEquipmentItems();
        if (v.board.gathering().filter(g -> !g.tea() && g.id().equals(id)).isPresent()) {
            if (!SettlementStores.consume(SettlementStores.Good.FISH, FISH_COST, bag)) return "need_items";
            player.getInventory().setChanged();
            gather(player, v);
            return "gathered";
        }
        String result = SettlementBoard.deliver(v, id, bag);
        if (result.equals("delivered")) {
            player.getInventory().setChanged();
            SettlementData.get(player.level()).setDirty();
            reward(player, v, DELIVERY_XP);
        }
        return result;
    }

    private static void gather(ServerPlayer player, Settlement v) {
        v.board = v.board.gathered();
        var level = player.level();
        SettlementData.get(level).setDirty();
        for (var id : v.residents.keySet()) {
            if (level.getEntity(id) instanceof NekoEntity n && n.isAlive() && v.contains(n.blockPosition())) {
                n.heal(4);
                n.setNekoEnergy(n.getNekoEnergy() + 10);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, n.getX(), n.getY() + n.getBbHeight(),
                        n.getZ(), 5, 0.25, 0.2, 0.25, 0.01);
            }
        }
        reward(player, v, GATHERING_XP);
    }

    private static void reward(ServerPlayer player, Settlement v, int points) {
        v.growth.helped(player.level().getOverworldClockTime());
        player.giveExperiencePoints(points);
        player.sendSystemMessage(Component.translatable("settlement.toneko.reward", points));
    }
}

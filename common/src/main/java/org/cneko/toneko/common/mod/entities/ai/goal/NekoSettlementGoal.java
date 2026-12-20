package org.cneko.toneko.common.mod.entities.ai.goal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.ai.BehaviorPriority;
import org.cneko.toneko.common.mod.settlement.Settlement;
import org.cneko.toneko.common.mod.settlement.SettlementData;
import org.cneko.toneko.common.mod.settlement.SettlementWork;

import java.util.EnumSet;

import static org.cneko.toneko.common.mod.settlement.Settlement.Activity.*;

public final class NekoSettlementGoal extends Goal {
    private final NekoEntity neko;
    private final SettlementWork work;
    private Settlement.Activity activity;
    private BlockPos target;
    private int nextCheck;
    private int started;
    private boolean resting;
    private int nextPath;

    public NekoSettlementGoal(NekoEntity neko) {
        this.neko = neko;
        this.work = new SettlementWork(neko);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean available() {
        return !neko.isSitting() && !neko.isPassenger() && !neko.isVehicle() && !neko.isLeashed()
                && !neko.isOnFire() && !neko.isInWater() && neko.getTarget() == null
                && (neko.getFollowingOwner() == null || neko.getFollowingOwner().getOwner() == null);
    }

    private BlockPos destination(ServerLevel level) {
        SettlementData data = SettlementData.get(level);
        var resident = data.resident(neko.getUUID());
        if (resident == null) {
            if (!data.registered(neko.getUUID())) return null;
            BlockPos table = data.center(neko.getUUID());
            return table.distSqr(neko.blockPosition()) > 32 * 32 && level.hasChunkAt(table) ? table : null;
        }
        BlockPos center = data.center(neko.getUUID());
        BlockPos pos = switch (activity) {
            case SLEEP -> resident.bed().orElse(null);
            case WORK -> resident.station().orElse(null);
            case TEA -> center;
            case FREE -> center.distSqr(neko.blockPosition()) > 32 * 32 ? center : null;
        };
        if (pos == null || !level.hasChunkAt(pos)) return null;
        var state = level.getBlockState(pos);
        return switch (activity) {
            case SLEEP -> state.getBlock() instanceof BedBlock && (resting || !state.getValue(BedBlock.OCCUPIED))
                    && level.isEmptyBlock(pos.above()) ? pos : null;
            case WORK -> state.is(resident.job().station()) ? pos : null;
            default -> state.is(ToNekoBlocks.TEA_TABLE) ? pos : null;
        };
    }

    @Override
    public boolean canUse() {
        if (neko.tickCount < nextCheck || !(neko.level() instanceof ServerLevel level)) return false;
        nextCheck = neko.tickCount + 40;
        if (!available() || neko.isSleeping()) return false;
        activity = Settlement.activity(level.getOverworldClockTime());
        target = destination(level);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (!available() || !(neko.level() instanceof ServerLevel level)) return false;
        return activity == Settlement.activity(level.getOverworldClockTime())
                && target.equals(destination(level)) && (resting || neko.tickCount - started < 600);
    }

    @Override
    public void start() { started = neko.tickCount; }

    @Override
    public void tick() {
        if (resting) return;
        if (activity == WORK && work.tick((ServerLevel) neko.level(), target)) return;
        Vec3 point = Vec3.atBottomCenterOf(target);
        if (neko.distanceToSqr(point) > (activity == SLEEP ? 2.25 : 6.25)) {
            if (neko.tickCount < nextPath) return;
            nextPath = neko.tickCount + 20;
            if (neko.getNavigation().isDone()) neko.getNekoBrain().cancelMove(this);
            neko.getNekoBrain().submitMove(point, 1.0, BehaviorPriority.NORMAL, this);
            return;
        }
        neko.getNekoBrain().cancelMove(this);
        neko.getLookControl().setLookAt(point.x, point.y + 1, point.z);
        if (activity == SLEEP && neko.level().getBlockState(target).getBlock() instanceof BedBlock
                && target.equals(destination((ServerLevel) neko.level()))) {
            neko.startSleeping(target);
            resting = true;
        }
    }

    @Override
    public void stop() {
        work.stop();
        neko.getNekoBrain().cancelMove(this);
        if (resting && neko.getSleepingPos().isPresent()) neko.stopSleeping();
        resting = false;
        nextCheck = neko.tickCount + 40;
    }
}

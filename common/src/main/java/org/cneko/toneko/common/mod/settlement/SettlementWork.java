package org.cneko.toneko.common.mod.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.ai.BehaviorPriority;
import org.cneko.toneko.common.mod.items.ToNekoItems;

import java.util.Comparator;
import java.util.Set;

import static org.cneko.toneko.common.mod.settlement.SettlementStores.Good;
import static org.cneko.toneko.common.mod.settlement.SettlementStores.Recipe;

/** One outing starts at the resident's own job block. The schedule goal handles interruptions. */
public final class SettlementWork {
    private static final Set<EntityType<?>> HOSTILES = Set.of(EntityType.ZOMBIE, EntityType.HUSK,
            EntityType.DROWNED, EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED,
            EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.WITCH);
    private final NekoEntity neko;
    private BlockPos waypoint;
    private boolean returning;
    private int deadline;
    private int nextAction;
    private int nextAttack;
    private int nextScan;
    private Monster enemy;

    public SettlementWork(NekoEntity neko) { this.neko = neko; }

    public void stop() {
        waypoint = null;
        returning = false;
        enemy = null;
        neko.getNekoBrain().cancelMove(this);
    }

    /** Returns true while handling movement away from the station. */
    public boolean tick(ServerLevel level, BlockPos station) {
        var data = SettlementData.get(level);
        var resident = data.resident(neko.getUUID());
        if (resident == null || resident.station().filter(station::equals).isEmpty()) return false;
        var village = data.village(neko.getUUID());
        var job = resident.job();
        if (job == Profession.GUARD && defend(level, village)) return true;
        if (waypoint == null && neko.distanceToSqr(Vec3.atBottomCenterOf(station)) > 6.25) return false;
        long time = level.getOverworldClockTime();
        long day = Math.floorDiv(time, Settlement.DAY);
        if (waypoint == null) {
            data.worked(neko.getUUID(), time);
            if (neko.tickCount < nextAction) return false;
            nextAction = neko.tickCount + 80;
            if (job == Profession.FARMER) {
                if (canFarm(level, village)) waypoint = nearby(level, village, station, true);
            } else if (job == Profession.GUARD) {
                waypoint = roam(village, station, 3);
            } else if (day > neko.lastSettlementOutput()) {
                switch (job) {
                    case FISHER -> waypoint = nearby(level, village, station, false);
                    case EXPLORER -> waypoint = roam(village, station, 6);
                    default -> produce(level, data, village, job, day);
                }
            }
            if (waypoint == null) return false;
            deadline = neko.tickCount + 180;
        }

        if (!level.hasChunkAt(waypoint) || neko.tickCount >= deadline) {
            stop();
            return false;
        }
        Vec3 point = Vec3.atCenterOf(waypoint);
        if (neko.distanceToSqr(point) > (job == Profession.FISHER ? 9 : 4)) {
            neko.getNekoBrain().submitMove(point, 1, BehaviorPriority.NORMAL, this);
            return true;
        }
        neko.getNekoBrain().cancelMove(this);
        neko.getLookControl().setLookAt(point.x, point.y, point.z);
        if (job == Profession.EXPLORER && !returning) {
            returning = true;
            waypoint = station;
            deadline = neko.tickCount + 180;
            return true;
        }
        if (job == Profession.FARMER && canFarm(level, village) && visible(level, point)) {
            harvest(level, data, village.stores, waypoint);
        } else if (job == Profession.FISHER && water(level, waypoint) && visible(level, point)) {
            produce(level, data, village, job, day);
        } else if (job == Profession.EXPLORER && returning) {
            produce(level, data, village, job, day);
        }
        stop();
        return true;
    }

    private boolean visible(ServerLevel level, Vec3 point) {
        return level.clip(new ClipContext(neko.getEyePosition(), point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, neko)).getType() == HitResult.Type.MISS;
    }

    private void produce(ServerLevel level, SettlementData data, Settlement village, Profession job, long day) {
        Recipe recipe = Recipe.forJob(job);
        if (recipe == null || day <= neko.lastSettlementOutput()
                || !village.stores.produce(recipe, neko.getNekoEnergy())) return;
        if (recipe.energy > 0) neko.setNekoEnergy(neko.getNekoEnergy() - recipe.energy);
        neko.recordSettlementOutput(day);
        complete(level, data);
    }

    private void complete(ServerLevel level, SettlementData data) {
        data.setDirty();
        neko.swing(InteractionHand.MAIN_HAND);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, neko.getX(), neko.getY() + neko.getBbHeight(),
                neko.getZ(), 4, 0.25, 0.15, 0.25, 0);
    }

    private static boolean canFarm(ServerLevel level, Settlement v) {
        return v.stores.farming && level.getGameRules().get(GameRules.MOB_GRIEFING)
                && level.getGameRules().get(GameRules.BLOCK_DROPS);
    }

    private static Good mature(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)) return null;
        if (state.is(ToNekoBlocks.CATNIP)) return Good.CATNIP;
        if (state.is(ToNekoBlocks.COFFEE_CROP)) return Good.COFFEE;
        return null;
    }

    private static boolean water(ServerLevel level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && fluid.isSource() && level.isEmptyBlock(pos.above());
    }

    private BlockPos nearby(ServerLevel level, Settlement village, BlockPos station, boolean farm) {
        int found = 0;
        BlockPos selected = null;
        for (var p : BlockPos.betweenClosed(station.offset(-8, -2, -8), station.offset(8, 2, 8))) {
            if (!village.contains(p) || !level.hasChunkAt(p)) continue;
            if (farm) {
                var good = mature(level, p);
                if (good == null || village.stores.room(good) == 0) continue;
            } else if (!water(level, p)) continue;
            // Reservoir sampling avoids repeatedly choosing one unreachable crop.
            if (neko.getRandom().nextInt(++found) == 0) selected = p.immutable();
        }
        return selected;
    }

    private void harvest(ServerLevel level, SettlementData data, SettlementStores stores, BlockPos pos) {
        Good good = mature(level, pos);
        if (good == null || stores.room(good) == 0) return;
        var state = level.getBlockState(pos);
        var drops = Block.getDrops(state, level, pos, null, neko, ItemStack.EMPTY);
        var seed = good == Good.COFFEE ? ToNekoItems.COFFEE_BEANS : ToNekoItems.CATNIP_SEED;
        var plant = drops.stream().filter(s -> s.is(seed)).findFirst();
        // Replant in the same block update so the settlement never loses a qualifying plant.
        if (plant.isEmpty() || !level.setBlockAndUpdate(pos, ((CropBlock) state.getBlock()).getStateForAge(0))) return;
        plant.get().shrink(1);
        stores.deposit(good, drops);
        stores.deposit(Good.SEED, drops);
        for (ItemStack drop : drops) if (!drop.isEmpty()) Block.popResource(level, pos, drop);
        complete(level, data);
    }

    private BlockPos roam(Settlement village, BlockPos station, int min) {
        for (int i = 0; i < 3; i++) {
            Vec3 point = LandRandomPos.getPos(neko, 10, 3);
            if (point == null) continue;
            var pos = BlockPos.containing(point);
            if (village.contains(pos) && station.distSqr(pos) >= min * min) return pos;
        }
        return null;
    }

    static boolean threat(Monster mob) {
        return HOSTILES.contains(mob.getType()) && !mob.hasCustomName();
    }

    private boolean hostile(Monster mob, Settlement village) {
        return mob.isAlive() && threat(mob)
                && village.contains(mob.blockPosition()) && neko.distanceToSqr(mob) <= 144
                && !neko.isAlliedTo(mob) && neko.canAttack(mob) && neko.hasLineOfSight(mob);
    }

    private boolean defend(ServerLevel level, Settlement village) {
        if (!village.contains(neko.blockPosition())) return false;
        if (enemy != null && !hostile(enemy, village)) stop();
        if (enemy == null && neko.tickCount >= nextScan) {
            nextScan = neko.tickCount + 20;
            enemy = level.getEntitiesOfClass(Monster.class, neko.getBoundingBox().inflate(12),
                    mob -> hostile(mob, village)).stream().min(Comparator.comparingDouble(neko::distanceToSqr)).orElse(null);
            if (enemy != null) SettlementEvents.warn(level, village, enemy);
        }
        if (enemy == null) return false;
        neko.getLookControl().setLookAt(enemy);
        if (!neko.isWithinMeleeAttackRange(enemy)) {
            neko.getNekoBrain().submitMove(enemy, 1.2, BehaviorPriority.COMBAT, this);
        } else {
            neko.getNekoBrain().cancelMove(this);
            if (neko.tickCount >= nextAttack) {
                nextAttack = neko.tickCount + 20;
                neko.swing(InteractionHand.MAIN_HAND);
                neko.doHurtTarget(level, enemy);
            }
        }
        return true;
    }
}

package org.cneko.toneko.common.mod.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.cneko.toneko.common.mod.entities.CourierNekoEntity;
import org.cneko.toneko.common.mod.entities.ToNekoEntities;
import org.cneko.toneko.common.mod.mail.MailSavedData;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Block entity for the Post Station.
 * Stores only the bound courier UUID; actual mail lives safely in Overworld MailSavedData.
 */
public class PostStationBlockEntity extends BlockEntity {
    private Optional<UUID> courierId = Optional.empty();

    public PostStationBlockEntity(BlockPos pos, BlockState state) {
        super(ToNekoBlockEntities.POST_STATION, pos, state);
    }

    public Optional<UUID> getCourierId() {
        return courierId;
    }

    public void setCourierId(UUID id) {
        this.courierId = Optional.ofNullable(id);
        setChanged();
    }

    static void tick(Level level, BlockPos pos, BlockState state, PostStationBlockEntity be) {
        if (!(level instanceof ServerLevel server)) return;
        long time = server.getGameTime() + Math.abs(pos.hashCode() % 100);

        if (time % 40 == 0) {
            updateMailFlag(server, pos, state);
        }
        if (time % 100 == 0) {
            be.ensureCourierPresent(server, pos, state);
        }
    }

    private static void updateMailFlag(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof PostStationBlock)) return;
        MailSavedData data = MailSavedData.get(level);
        boolean hasUnread = false;
        AABB area = new AABB(pos).inflate(24.0);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, area)) {
            if (data.countUnread(p.getUUID()) > 0) {
                hasUnread = true;
                break;
            }
        }
        boolean current = state.getValue(PostStationBlock.HAS_MAIL);
        if (current != hasUnread) {
            level.setBlock(pos, state.setValue(PostStationBlock.HAS_MAIL, hasUnread), Block.UPDATE_ALL);
        }
        if (hasUnread && level.getRandom().nextInt(3) == 0) {
            level.sendParticles(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 1.25, pos.getZ() + 0.5,
                    1, 0.2, 0.1, 0.2, 0.0);
        }
    }

    private void ensureCourierPresent(ServerLevel level, BlockPos pos, BlockState state) {
        if (ToNekoEntities.COURIER_NEKO == null) return;
        if (courierId.isPresent()) {
            Entity existing = level.getEntity(courierId.get());
            if (existing instanceof CourierNekoEntity courier && courier.isAlive()) {
                courier.setHomeStation(pos);
                return;
            }
        }

        // Adopt an already-nearby courier bound to this station (or unbound from outpost generation)
        AABB search = new AABB(pos).inflate(16.0);
        List<CourierNekoEntity> nearby = level.getEntitiesOfClass(CourierNekoEntity.class, search);
        for (CourierNekoEntity c : nearby) {
            Optional<BlockPos> home = c.getHomeStation();
            if (home.isEmpty() || home.get().equals(pos)) {
                c.setHomeStation(pos);
                setCourierId(c.getUUID());
                return;
            }
        }

        // Otherwise spawn a fresh resident courier right next to the station
        Direction facing = state.hasProperty(PostStationBlock.FACING)
                ? state.getValue(PostStationBlock.FACING) : Direction.SOUTH;
        BlockPos spawnPos = findSpawnSpot(level, pos, facing);
        if (spawnPos == null) return;

        CourierNekoEntity courier = ToNekoEntities.COURIER_NEKO.create(level, EntitySpawnReason.TRIGGERED);
        if (courier == null) return;
        courier.snapTo(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5,
                facing.toYRot(), 0.0f);
        courier.setHomeStation(pos);
        courier.setPersistenceRequired();
        courier.setSkin("courier");
        if (level.addFreshEntity(courier)) {
            setCourierId(courier.getUUID());
        }
    }

    private static BlockPos findSpawnSpot(ServerLevel level, BlockPos stationPos, Direction facing) {
        Direction[] order = {facing, facing.getClockWise(), facing.getCounterClockWise(), facing.getOpposite()};
        for (Direction dir : order) {
            BlockPos candidate = stationPos.relative(dir);
            if (isClearStandSpot(level, candidate)) return candidate;
            if (isClearStandSpot(level, candidate.above())) return candidate.above();
            if (isClearStandSpot(level, candidate.below())) return candidate.below();
        }
        return null;
    }

    private static boolean isClearStandSpot(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        courierId.ifPresent(id -> out.store("CourierId", UUIDUtil.CODEC, id));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        courierId = in.read("CourierId", UUIDUtil.CODEC);
    }
}

package org.cneko.toneko.common.mod.blocks;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.SeatEntity;

import net.minecraft.core.UUIDUtil;
import org.cneko.toneko.common.mod.settlement.SettlementData;
import org.cneko.toneko.common.mod.settlement.SettlementEvents;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public class TeaTableBlockEntity extends BlockEntity {
    private static final String MESSAGE = "block.toneko.tea_table.";
    private static final double SEAT_DISTANCE = 0.875;
    private static final double SEAT_HEIGHT = 7.0 / 16;
    private static final double INVITE_RANGE = 4.0;

    private Optional<UUID> manager = Optional.empty();

    public Optional<UUID> manager() { return manager; }

    public void setManager(UUID id) {
        manager = Optional.of(id);
        setChanged();
    }

    private TeaRecord lastRecord;
    private TeaParty.Record lastParty;
    TeaParty party;

    public TeaTableBlockEntity(BlockPos pos, BlockState state) {
        super(ToNekoBlockEntities.TEA_TABLE, pos, state);
    }

    public void sitOrTap(ServerLevel level, Player player) {
        List<SeatEntity> seats = findSeats(level, worldPosition);
        if (player.getVehicle() instanceof SeatEntity ownSeat && ownSeat.isTeaSeat()) {
            Set<TeaTableBlockEntity> tables = TeaParty.connectedTables(level, this);
            if (!tables.stream().anyMatch(table -> ownSeat.isAtTeaTable(table.worldPosition))) return;
            List<SeatEntity> others = tables.stream()
                    .flatMap(table -> findSeats(level, table.worldPosition).stream())
                    .filter(seat -> seat != ownSeat).limit(2).toList();
            if (others.isEmpty()) {
                player.sendOverlayMessage(Component.translatable(MESSAGE + "waiting"));
            } else if (others.size() == 1) {
                tap(level, player, ownSeat, others.getFirst());
            } else {
                player.sendOverlayMessage(Component.translatable(MESSAGE + "choose_partner"));
            }
            return;
        }
        if (player.isPassenger() || player.isVehicle() || player.isSleeping()) return;

        Direction near = getBlockState().getValue(TeaTableBlock.FACING).getClockWise();
        Direction far = near.getOpposite();
        if (player.distanceToSqr(seatPosition(far)) < player.distanceToSqr(seatPosition(near))) {
            near = far;
            far = near.getOpposite();
        }
        if (trySeat(level, player, near, seats) || trySeat(level, player, far, seats)) {
            TeaParty current = TeaParty.findOrStart(level, this);
            if (current != null) current.remember(level, player);
            player.sendOverlayMessage(Component.translatable(MESSAGE + "seated"));
            if (player instanceof ServerPlayer serverPlayer) SettlementEvents.onSeated(serverPlayer);
        } else {
            player.sendOverlayMessage(Component.translatable(MESSAGE + "unavailable"));
        }
    }

    public void playChristmasSong(ServerLevel level, Player player, boolean automatic) {
        if (party != null && player.getVehicle() instanceof SeatEntity seat && party.includes(seat)) {
            party.play(level, worldPosition, automatic);
        } else if (!automatic) {
            player.sendOverlayMessage(Component.translatable("item.toneko.christmas_bell.song"));
        }
    }

    public boolean inviteNeko(ServerLevel level, Player player) {
        List<SeatEntity> seats = findSeats(level, worldPosition);
        if (!(player.getVehicle() instanceof SeatEntity ownSeat)
                || TeaParty.connectedTables(level, this).stream().noneMatch(table -> ownSeat.isAtTeaTable(table.worldPosition))) {
            player.sendOverlayMessage(Component.translatable(MESSAGE + "invite_seated"));
            return false;
        }
        if (seats.size() >= 2) {
            player.sendOverlayMessage(Component.translatable(MESSAGE + "unavailable"));
            return false;
        }

        Direction first = getBlockState().getValue(TeaTableBlock.FACING).getClockWise();
        Direction second = first.getOpposite();
        if (!seatOpen(seatPosition(first), seats)
                || (seatOpen(seatPosition(second), seats) && player.distanceToSqr(seatPosition(second)) < player.distanceToSqr(seatPosition(first)))) {
            first = second;
            second = first.getOpposite();
        }
        Vec3 destination = seatPosition(first);
        List<NekoEntity> candidates = level.getEntitiesOfClass(NekoEntity.class, new AABB(worldPosition).inflate(INVITE_RANGE),
                neko -> neko.isAlive() && neko.hasOwner(player.getUUID()) && !neko.isPassenger() && !neko.isVehicle()
                        && !neko.isSleeping() && !neko.isSitting() && !neko.isInWater() && !neko.isOnFire()
                        && neko.getTarget() == null && neko.distanceToSqr(player) <= INVITE_RANGE * INVITE_RANGE
                        && neko.hasLineOfSight(player));
        candidates.sort(Comparator.comparingDouble(neko -> neko.distanceToSqr(destination)));
        for (NekoEntity neko : candidates) {
            if (seatNeko(level, neko, first, seats) || seatNeko(level, neko, second, seats)) {
                TeaParty current = TeaParty.findOrStart(level, this);
                if (current != null) current.remember(level, neko);
                player.sendOverlayMessage(Component.translatable(MESSAGE + "joined", neko.getDisplayName()));
                return true;
            }
        }
        player.sendOverlayMessage(Component.translatable(MESSAGE + "no_guest"));
        return false;
    }

    /** Holly can join the player without being owned or displacing another guest. */
    public void seatVisitor(ServerLevel level, ChristmasNekoEntity guest) {
        var seats = findSeats(level, worldPosition);
        if (seats.size() >= 2 || guest.isPassenger()) return;
        Direction side = getBlockState().getValue(TeaTableBlock.FACING).getClockWise();
        if (!seatNeko(level, guest, side, seats) && !seatNeko(level, guest, side.getOpposite(), seats)) return;
        TeaParty party = TeaParty.findOrStart(level, this);
        if (party != null) party.remember(level, guest);
    }

    private boolean seatNeko(ServerLevel level, NekoEntity neko, Direction side, List<SeatEntity> seats) {
        if (!trySeat(level, neko, side, seats)) return false;
        neko.getNavigation().stop();
        float facing = side.getOpposite().toYRot();
        neko.setYRot(facing);
        neko.setYHeadRot(facing);
        neko.setYBodyRot(facing);
        return true;
    }

    private static boolean seatOpen(Vec3 destination, List<SeatEntity> seats) {
        return seats.stream().noneMatch(seat -> seat.distanceToSqr(destination) < 0.01);
    }

    private boolean trySeat(ServerLevel level, LivingEntity rider, Direction side, List<SeatEntity> seats) {
        Vec3 destination = seatPosition(side);
        if (!seatOpen(destination, seats)) return false;

        BlockPos cell = BlockPos.containing(destination);
        if (!level.hasChunkAt(cell) || !level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP)
                || !level.getFluidState(cell).isEmpty()
                || !level.noCollision(rider, rider.getBoundingBox().move(destination.subtract(rider.position())))) {
            return false;
        }
        return SeatEntity.sitAtTeaTable(level, worldPosition, destination, rider);
    }

    private Vec3 seatPosition(Direction side) {
        return Vec3.atBottomCenterOf(worldPosition)
                .add(side.getStepX() * SEAT_DISTANCE, SEAT_HEIGHT, side.getStepZ() * SEAT_DISTANCE);
    }

    public static List<SeatEntity> findSeats(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(SeatEntity.class, new AABB(pos).inflate(1),
                seat -> seat.isAtTeaTable(pos) && seat.getFirstPassenger() instanceof LivingEntity rider
                        && rider.isAlive() && !rider.isSpectator());
    }

    public static boolean tryTapGuest(ServerLevel level, Player player, Entity target) {
        if (!player.isAlive() || player.isSpectator() || player == target || !player.isWithinEntityInteractionRange(target, 0)
                || !(player.getVehicle() instanceof SeatEntity ownSeat)
                || !(target instanceof LivingEntity guest) || !guest.isAlive()
                || !(guest.getVehicle() instanceof SeatEntity otherSeat)) return false;
        BlockPos ownTable = ownSeat.getTeaTable();
        if (ownTable == null || !level.hasChunkAt(ownTable)
                || !(level.getBlockEntity(ownTable) instanceof TeaTableBlockEntity table)
                || (guest instanceof Player otherPlayer && otherPlayer.isSpectator())) return false;
        if (TeaParty.connectedTables(level, table).stream().noneMatch(connected -> otherSeat.isAtTeaTable(connected.worldPosition))) {
            return false;
        }
        table.tap(level, player, ownSeat, otherSeat);
        return true;
    }

    private void tap(ServerLevel level, Player player, SeatEntity ownSeat, SeatEntity otherSeat) {
        if (!(otherSeat.getFirstPassenger() instanceof LivingEntity partner) || !player.isWithinEntityInteractionRange(partner, 0)) {
            player.sendOverlayMessage(Component.translatable(MESSAGE + "too_far"));
            return;
        }
        if (ownSeat.hasTappedWith(otherSeat)) {
            player.sendOverlayMessage(Component.translatable(MESSAGE + "already_tapped"));
            return;
        }
        if (partner instanceof Player otherPlayer && !otherSeat.isReadyToTapWith(ownSeat)) {
            if (ownSeat.requestTapWith(otherSeat)) {
                otherPlayer.sendOverlayMessage(Component.translatable(MESSAGE + "request", player.getDisplayName()));
            }
            player.sendOverlayMessage(Component.translatable(MESSAGE + "sent"));
            return;
        }

        ownSeat.markTapWith(otherSeat);

        player.swing(InteractionHand.MAIN_HAND, true);
        partner.swing(InteractionHand.MAIN_HAND, true);
        Vec3 middle = ownSeat.position().lerp(otherSeat.position(), 0.5).add(0, 0.75, 0);
        level.sendParticles(ParticleTypes.HEART, middle.x, middle.y, middle.z, 5, 0.2, 0.15, 0.2, 0);
        level.playSound(null, BlockPos.containing(middle), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.sendOverlayMessage(Component.translatable(MESSAGE + "recorded", partner.getDisplayName()));
        if (partner instanceof Player otherPlayer) {
            otherPlayer.sendOverlayMessage(Component.translatable(MESSAGE + "recorded", player.getDisplayName()));
        }
    }

    public void readRecord(ServerLevel level, Player player) {
        TeaParty current = TeaParty.findOrStart(level, this);
        if (current != null) {
            if (current.hasPlayers(level)) {
                TeaParty.Record record = current.snapshot();
                player.sendSystemMessage(Component.translatable(MESSAGE + "live_party", record.guests().size(),
                        ComponentUtils.formatList(record.guests(), Component.literal(" · "))));
                return;
            }
            current.finish(level);
        }

        TeaParty.Record latest = lastParty;
        for (TeaTableBlockEntity table : TeaParty.connectedTables(level, this)) {
            if (table.lastParty != null && (latest == null || table.lastParty.time() > latest.time())) latest = table.lastParty;
        }
        if (latest != null) {
            player.sendSystemMessage(Component.translatable(MESSAGE + "party_record", latest.day(),
                    ComponentUtils.formatList(latest.guests(), Component.literal(" · "))));
        } else {
            player.sendSystemMessage(lastRecord == null
                    ? Component.translatable(MESSAGE + "no_record")
                    : Component.translatable(MESSAGE + "record", lastRecord.day(), lastRecord.first(), lastRecord.second()));
        }
    }

    public static void playerLeft(ServerLevel level, BlockPos pos) {
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof TeaTableBlockEntity table
                && table.party != null && !table.party.hasPlayers(level)) {
            table.party.finish(level);
        }
    }

    public static boolean hasPartyPlayers(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TeaTableBlockEntity table
                && table.party != null && table.party.hasPlayers(level);
    }

    static void tick(Level level, BlockPos pos, BlockState state, TeaTableBlockEntity table) {
        if (!(level instanceof ServerLevel server)) return;
        if (table.party != null) table.party.tick(server, table);
        if (Math.floorMod(server.getGameTime() + pos.hashCode(), 200) == 0) SettlementData.probe(server, table);
    }

    void setParty(TeaParty party) {
        this.party = party;
        setChanged();
    }

    void finishParty(TeaParty.Record record) {
        party = null;
        lastParty = record;
        if (!isRemoved()) setChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        manager.ifPresent(id -> out.store("SettlementManager", UUIDUtil.CODEC, id));
        if (lastRecord != null) out.store("LastTeaRecord", TeaRecord.CODEC, lastRecord);
        if (lastParty != null) out.store("LastTeaParty", TeaParty.Record.CODEC, lastParty);
        if (party != null) out.store("ActiveTeaParty", TeaParty.Record.CODEC, party.snapshot());
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        manager = in.read("SettlementManager", UUIDUtil.CODEC);
        lastRecord = in.read("LastTeaRecord", TeaRecord.CODEC).orElse(null);
        // Seats are temporary, so an interrupted session is available as a completed record after loading.
        lastParty = in.read("ActiveTeaParty", TeaParty.Record.CODEC)
                .or(() -> in.read("LastTeaParty", TeaParty.Record.CODEC)).orElse(null);
    }

    private record TeaRecord(Component first, Component second, long day) {
        static final Codec<TeaRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ComponentSerialization.CODEC.fieldOf("First").forGetter(TeaRecord::first),
                ComponentSerialization.CODEC.fieldOf("Second").forGetter(TeaRecord::second),
                Codec.LONG.fieldOf("Day").forGetter(TeaRecord::day)
        ).apply(instance, TeaRecord::new));
    }
}

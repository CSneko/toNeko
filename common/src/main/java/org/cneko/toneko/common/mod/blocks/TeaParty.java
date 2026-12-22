package org.cneko.toneko.common.mod.blocks;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.cneko.toneko.common.mod.entities.SeatEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A live tea party shared by a row of tables, with a snapshot saved at each table. */
final class TeaParty {
    private final Set<TeaTableBlockEntity> tables;
    private final Map<UUID, Component> guests = new LinkedHashMap<>();
    private final long day;
    private long updatedAt;
    private TeaConcert concert;
    private boolean performed;
    private long lastTick = Long.MIN_VALUE;

    private TeaParty(Set<TeaTableBlockEntity> tables, long day, long updatedAt) {
        this.tables = tables;
        this.day = day;
        this.updatedAt = updatedAt;
    }

    static Set<TeaTableBlockEntity> connectedTables(ServerLevel level, TeaTableBlockEntity origin) {
        Set<TeaTableBlockEntity> tables = new LinkedHashSet<>();
        tables.add(origin);
        Direction forward = origin.getBlockState().getValue(TeaTableBlock.FACING);
        for (Direction direction : List.of(forward, forward.getOpposite())) {
            BlockPos pos = origin.getBlockPos().relative(direction);
            while (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof TeaTableBlockEntity next
                    && next.getBlockState().getValue(TeaTableBlock.FACING).getAxis() == direction.getAxis()) {
                tables.add(next);
                pos = pos.relative(direction);
            }
        }
        return tables;
    }

    static TeaParty findOrStart(ServerLevel level, TeaTableBlockEntity origin) {
        Set<TeaTableBlockEntity> connected = connectedTables(level, origin);
        Set<TeaParty> existing = new LinkedHashSet<>();
        for (TeaTableBlockEntity table : connected) {
            if (table.party != null) existing.add(table.party);
        }
        if (existing.size() == 1) {
            TeaParty party = existing.iterator().next();
            if (party.tables.equals(connected)) return party;
        }

        // Removing a table closes the old party. Occupied parts of the row can immediately start their own parties.
        Set<TeaTableBlockEntity> separated = new LinkedHashSet<>();
        existing.removeIf(party -> {
            if (connected.containsAll(party.tables)) return false;
            for (TeaTableBlockEntity table : party.tables) {
                if (!connected.contains(table) && !table.isRemoved()) separated.add(table);
            }
            party.finish(level);
            return true;
        });

        List<LivingEntity> seated = new ArrayList<>();
        for (TeaTableBlockEntity table : connected) {
            for (SeatEntity seat : TeaTableBlockEntity.findSeats(level, table.getBlockPos())) {
                if (seat.getFirstPassenger() instanceof LivingEntity guest) seated.add(guest);
            }
        }
        TeaParty party = null;
        if (!existing.isEmpty() || seated.stream().anyMatch(TeaParty::isActivePlayer)) {
            long day = existing.stream().mapToLong(previous -> previous.day).min()
                    .orElse(Math.floorDiv(level.getOverworldClockTime(), 24000L) + 1);
            party = new TeaParty(connected, day, level.getGameTime());
            for (TeaParty previous : existing) previous.guests.forEach(party.guests::putIfAbsent);
            for (LivingEntity guest : seated) party.addGuest(guest);
            for (TeaTableBlockEntity table : connected) table.setParty(party);
        }
        for (TeaTableBlockEntity table : separated) {
            if (table.party == null && !table.isRemoved()) findOrStart(level, table);
        }
        return party;
    }

    private static boolean isActivePlayer(LivingEntity guest) {
        return guest instanceof Player player && player.isAlive() && !player.isSpectator();
    }

    boolean hasPlayers(ServerLevel level) {
        for (TeaTableBlockEntity table : tables) {
            if (table.isRemoved()) continue;
            for (SeatEntity seat : TeaTableBlockEntity.findSeats(level, table.getBlockPos())) {
                if (seat.getFirstPassenger() instanceof Player player && isActivePlayer(player)) return true;
            }
        }
        return false;
    }

    boolean includes(SeatEntity seat) {
        return seat.isTeaSeat() && tables.stream().anyMatch(table -> seat.isAtTeaTable(table.getBlockPos()));
    }

    void play(ServerLevel level, BlockPos table, boolean automatic) {
        if (concert != null || (automatic && performed)) return;
        TeaConcert song = new TeaConcert(level, this, table);
        if (automatic && !song.hasHolly()) return;
        performed = true;
        concert = song;
    }

    void tick(ServerLevel level, TeaTableBlockEntity origin) {
        long now = level.getGameTime();
        if (lastTick == now || (concert == null && now % 10 != 0)) return;
        lastTick = now;
        if (now % 10 == 0) {
            TeaParty current = findOrStart(level, origin);
            if (current == null) return;
            current.lastTick = now;
            if (!current.hasPlayers(level)) {
                current.finish(level);
                return;
            }
            if (current != this) return;
        }
        if (concert != null && !concert.tick(level, now)) concert = null;
    }

    void remember(ServerLevel level, LivingEntity guest) {
        if (!addGuest(guest)) return;
        updatedAt = level.getGameTime();
        tables.forEach(TeaTableBlockEntity::setChanged);
    }

    private boolean addGuest(LivingEntity guest) {
        return guests.putIfAbsent(guest.getUUID(), guest.getDisplayName().copy()) == null;
    }

    Record snapshot() {
        return new Record(day, updatedAt, List.copyOf(guests.values()));
    }

    void finish(ServerLevel level) {
        Record record = new Record(day, level.getGameTime(), List.copyOf(guests.values()));
        for (TeaTableBlockEntity table : tables) {
            if (table.party == this) table.finishParty(record);
        }
    }

    record Record(long day, long time, List<Component> guests) {
        static final Codec<Record> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("Day").forGetter(Record::day),
                Codec.LONG.fieldOf("Time").forGetter(Record::time),
                ComponentSerialization.CODEC.listOf().fieldOf("Guests").forGetter(Record::guests)
        ).apply(instance, Record::new));
    }
}

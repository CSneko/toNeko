package org.cneko.toneko.common.mod.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A provisional settlement reserves its founders until the first full day has elapsed. */
public final class Settlement {
    static final int RADIUS = 48;
    static final int DAY = 24000;
    static final int INTERVAL = 200;
    static final int GRACE = 3 * DAY;
    static final int LIMIT = 48;

    public record Resident(UUID id, String name, Optional<BlockPos> bed, Profession job,
                           Optional<BlockPos> station, long worked, int stock) {
        static final Codec<Resident> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("Id").forGetter(Resident::id),
                Codec.STRING.fieldOf("Name").forGetter(Resident::name),
                BlockPos.CODEC.optionalFieldOf("Bed").forGetter(Resident::bed),
                Codec.STRING.xmap(Profession::valueOf, Profession::name).fieldOf("Job").forGetter(Resident::job),
                BlockPos.CODEC.optionalFieldOf("Station").forGetter(Resident::station),
                Codec.LONG.fieldOf("Worked").forGetter(Resident::worked),
                Codec.INT.fieldOf("Stock").forGetter(Resident::stock)
        ).apply(i, Resident::new));

        Resident(UUID id, String name, BlockPos bed) {
            this(id, name, Optional.of(bed), Profession.NONE, Optional.empty(), Long.MIN_VALUE, 0);
        }

        Resident home(BlockPos pos) {
            return new Resident(id, name, Optional.ofNullable(pos), job, station, worked, stock);
        }

        Resident assign(Profession role, BlockPos pos) {
            return new Resident(id, name, bed, role, Optional.ofNullable(pos), worked, role == job ? stock : 0);
        }

        Resident restock(long day) {
            return job != Profession.NONE && day > worked ? new Resident(id, name, bed, job, station, day, 4) : this;
        }

        Resident sold() {
            return new Resident(id, name, bed, job, station, worked, stock - 1);
        }
    }

    static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("Id").forGetter(s -> s.id),
            BlockPos.CODEC.fieldOf("Center").forGetter(s -> s.center),
            UUIDUtil.CODEC.optionalFieldOf("Manager").forGetter(s -> s.manager),
            Codec.STRING.fieldOf("Name").forGetter(s -> s.name),
            Codec.INT.fieldOf("Progress").forGetter(s -> s.progress),
            Codec.INT.fieldOf("Decline").forGetter(s -> s.decline),
            SettlementStores.Snapshot.CODEC.optionalFieldOf("Stores", SettlementStores.Snapshot.EMPTY)
                    .forGetter(s -> s.stores.snapshot()),
            SettlementBoard.CODEC.optionalFieldOf("Board", SettlementBoard.EMPTY).forGetter(s -> s.board),
            SettlementGrowth.CODEC.optionalFieldOf("Growth").forGetter(s -> Optional.of(s.growth)),
            Resident.CODEC.listOf().fieldOf("Residents").forGetter(s -> List.copyOf(s.residents.values()))
    ).apply(i, Settlement::new));

    final SettlementStores stores;
    SettlementBoard board;
    final SettlementGrowth growth;
    final UUID id;
    final BlockPos center;
    Optional<UUID> manager;
    String name;
    int progress;
    int decline;
    final Map<UUID, Resident> residents = new LinkedHashMap<>();

    private Settlement(UUID id, BlockPos center, Optional<UUID> manager, String name,
                       int progress, int decline, SettlementStores.Snapshot stores,
                       SettlementBoard board, Optional<SettlementGrowth> growth, List<Resident> residents) {
        this.growth = growth.orElseGet(SettlementGrowth::new);
        this.board = board;
        this.stores = new SettlementStores(stores);
        this.id = id;
        this.center = center;
        this.manager = manager;
        this.name = name;
        this.progress = progress;
        this.decline = decline;
        residents.forEach(r -> this.residents.put(r.id(), r));
    }

    Settlement(BlockPos center, Optional<UUID> manager) {
        this(UUID.randomUUID(), center.immutable(), manager, "", 0, 0, SettlementStores.Snapshot.EMPTY, SettlementBoard.EMPTY, Optional.empty(), List.of());
    }

    void swapBed(Resident resident, BlockPos next) {
        // Swapping also works when all beds are assigned.
        residents.replaceAll((key, other) -> other.bed().filter(next::equals).isPresent()
                ? other.home(resident.bed().orElse(null)) : other);
        residents.put(resident.id(), resident.home(next));
    }

    boolean active() { return progress >= DAY; }
    boolean contains(BlockPos pos) { return center.distSqr(pos) <= RADIUS * RADIUS; }
    static boolean qualifies(int population, int beds, int crops) {
        return population >= 3 && beds >= 3 && crops >= 5;
    }

    // Only advance while the center is ticking. A partially loaded area cannot prove a loss.
    boolean advance(boolean ready, boolean complete) {
        if (ready) {
            progress = Math.min(DAY, progress + INTERVAL);
            decline = 0;
        } else if (complete) {
            if (!active()) return false;
            decline += INTERVAL;
        }
        return decline < GRACE;
    }

    public enum Activity { FREE, WORK, TEA, SLEEP }
    public static Activity activity(long time) {
        long t = Math.floorMod(time, DAY);
        if (t >= 13000) return Activity.SLEEP;
        if (t >= 11000) return Activity.TEA;
        if (t >= 2000 && t < 6000 || t >= 8000) return Activity.WORK;
        return Activity.FREE;
    }
}

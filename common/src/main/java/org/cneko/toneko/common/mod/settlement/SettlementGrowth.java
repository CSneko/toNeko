package org.cneko.toneko.common.mod.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.AABB;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.settlement.SettlementStores.Good;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.Settlement.*;

/** The score is derived from the village. Only decisions and dates need to survive a restart. */
public final class SettlementGrowth {
    public static final int THRESHOLD = 70;
    private static final int WAIT = 1200;

    static final Codec<SettlementGrowth> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("Open").forGetter(g -> g.open),
            Codec.LONG.fieldOf("LastHelp").forGetter(g -> g.lastHelp),
            Codec.LONG.fieldOf("LastArrival").forGetter(g -> g.lastArrival),
            UUIDUtil.CODEC.listOf().fieldOf("Dismissed").forGetter(g -> List.copyOf(g.dismissed))
    ).apply(i, SettlementGrowth::new));

    private boolean open;
    private long lastHelp, lastArrival;
    final Set<UUID> dismissed;
    // A visit requires consecutive observations in loaded chunks. Offline time never counts.
    private UUID visitor;
    private long since, lastSeen;

    SettlementGrowth() { this(false, Long.MIN_VALUE, Long.MIN_VALUE, List.of()); }

    private SettlementGrowth(boolean open, long lastHelp, long lastArrival, List<UUID> dismissed) {
        this.open = open;
        this.lastHelp = lastHelp;
        this.lastArrival = lastArrival;
        this.dismissed = new HashSet<>(dismissed);
    }

    void setOpen(boolean enabled) {
        open = enabled;
        if (!enabled) interruptVisit();
    }

    void interruptVisit() { visitor = null; }

    void helped(long time) { lastHelp = Math.floorDiv(time, DAY); }

    public record View(boolean open, int food, int workers, boolean helped, boolean safe,
                       String reason, String visitor, int seconds) {
        public static final View EMPTY = new View(false, 0, 0, false, false, "closed", "", 0);
        public static final Codec<View> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("open").forGetter(View::open),
                Codec.INT.fieldOf("food").forGetter(View::food),
                Codec.INT.fieldOf("workers").forGetter(View::workers),
                Codec.BOOL.fieldOf("helped").forGetter(View::helped),
                Codec.BOOL.fieldOf("safe").forGetter(View::safe),
                Codec.STRING.fieldOf("reason").forGetter(View::reason),
                Codec.STRING.fieldOf("visitor").forGetter(View::visitor),
                Codec.INT.fieldOf("seconds").forGetter(View::seconds)
        ).apply(i, View::new));

        public int foodPoints(int residents) { return Math.min(30, 15 * food / Math.max(1, residents)); }
        public int workPoints(int residents) { return 30 * workers / Math.max(1, residents); }
        public int score(int residents) {
            return foodPoints(residents) + workPoints(residents) + (helped ? 20 : 0) + (safe ? 20 : 0);
        }
    }

    View assess(Settlement v, long day, boolean ready, boolean spareBed) {
        var stock = v.stores.snapshot();
        int food = stock.count(Good.BREAD) + stock.count(Good.SANDWICH) + stock.count(Good.FISH);
        int workers = 0;
        for (var r : v.residents.values()) {
            if (r.station().isPresent() && recent(r.worked(), day)) workers++;
        }
        int size = v.residents.size();
        boolean safe = v.board.alert().isEmpty() && v.decline == 0;
        var stats = new View(open, food, workers, recent(lastHelp, day), safe, "", "", 0);
        String reason;
        if (!safe) reason = "unsafe";
        else if (!ready) reason = "sites";
        else if (size >= LIMIT) reason = "full";
        else if (day <= lastArrival) reason = "tomorrow";
        else if (!spareBed) reason = "bed";
        else if (food < size + 1) reason = "food";
        else if (stats.score(size) < THRESHOLD) reason = "score";
        else reason = open ? "waiting" : "closed";
        return new View(open, food, workers, stats.helped(), safe, reason, "", 0);
    }

    private static boolean recent(long date, long today) {
        return date == today || date == today - 1;
    }

    private static Optional<BlockPos> spareBed(ServerLevel level, Settlement v, SettlementSurvey survey) {
        return survey.freeBeds(v).stream().filter(pos -> {
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            return SettlementSurvey.bed(state) && !state.getValue(BedBlock.OCCUPIED) && level.isEmptyBlock(pos.above());
        }).findFirst();
    }

    View view(ServerLevel level, Settlement v, SettlementSurvey survey) {
        boolean ready = level.hasChunkAt(v.center) && level.getBlockState(v.center).is(ToNekoBlocks.TEA_TABLE)
                && qualifies(v.residents.size(), survey.beds.size(), survey.crops);
        var view = assess(v, Math.floorDiv(level.getOverworldClockTime(), DAY), ready, spareBed(level, v, survey).isPresent());
        if (visitor == null || !view.reason.equals("waiting") || level.getGameTime() - lastSeen > INTERVAL
                || !(level.getEntity(visitor) instanceof NekoEntity n)
                || !eligible(SettlementData.get(level), v, n)) return view;
        int seconds = Math.max(0, (int) ((since + WAIT - level.getGameTime() + 19) / 20));
        return new View(open, view.food, view.workers, view.helped, view.safe, "visiting", n.getName().getString(), seconds);
    }

    private boolean eligible(SettlementData data, Settlement v, NekoEntity n) {
        return !data.registered(n.getUUID()) && !dismissed.contains(n.getUUID())
                && SettlementData.eligible(n, Optional.empty()) && !n.isLeashed() && !n.isPassenger() && !n.isVehicle()
                && !n.isSleeping() && !n.isSitting() && !n.isOnFire() && n.getTarget() == null
                && v.contains(n.blockPosition()) && data.nearby(n.blockPosition()) == v;
    }

    boolean observe(UUID id, long now) {
        if (!id.equals(visitor) || now - lastSeen > INTERVAL) {
            visitor = id;
            since = now;
        }
        lastSeen = now;
        return now - since >= WAIT;
    }

    void arrived(long day) {
        visitor = null;
        lastArrival = day;
    }

    void tick(ServerLevel level, SettlementData data, Settlement v, SettlementSurvey survey, boolean ready) {
        if (!open) return;
        long today = Math.floorDiv(level.getOverworldClockTime(), DAY);
        var bed = spareBed(level, v, survey);
        if (!assess(v, today, ready, bed.isPresent()).reason.equals("waiting")) {
            visitor = null;
            return;
        }
        NekoEntity candidate = visitor != null && level.getEntity(visitor) instanceof NekoEntity n && eligible(data, v, n)
                ? n : level.getEntitiesOfClass(NekoEntity.class, new AABB(v.center).inflate(RADIUS),
                        e -> eligible(data, v, e)).stream()
                .min(Comparator.comparingDouble(e -> v.center.distSqr(e.blockPosition()))).orElse(null);
        if (candidate == null) {
            visitor = null;
            return;
        }
        var id = candidate.getUUID();
        if (!observe(id, level.getGameTime())) return;
        data.add(v, candidate, bed.orElseThrow());
        survey.freeStations(v).entrySet().stream().findFirst().ifPresent(site ->
                v.residents.put(id, v.residents.get(id).assign(site.getValue(), site.getKey())));
        arrived(today);
        for (var player : level.players()) {
            if (v.contains(player.blockPosition())) player.sendSystemMessage(Component.translatable(
                    "settlement.toneko.arrived", candidate.getDisplayName(), v.center.toShortString()));
        }
    }
}

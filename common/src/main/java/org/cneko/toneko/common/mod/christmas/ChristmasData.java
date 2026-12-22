package org.cneko.toneko.common.mod.christmas;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One ledger per overworld. Minecraft time controls visits, never reward limits. */
public final class ChristmasData extends SavedData {
    record Entry(long giftDay, int bellSeason, int sharedSeason, int teaSeason, int homeSeason) {
        static final Entry EMPTY = new Entry(Long.MIN_VALUE, 0, 0, 0, 0);
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("GiftDay").forGetter(Entry::giftDay),
                Codec.INT.fieldOf("BellSeason").forGetter(Entry::bellSeason),
                Codec.INT.optionalFieldOf("SharedSeason", 0).forGetter(Entry::sharedSeason),
                Codec.INT.optionalFieldOf("TeaSeason", 0).forGetter(Entry::teaSeason),
                Codec.INT.optionalFieldOf("HomeSeason", 0).forGetter(Entry::homeSeason)
        ).apply(i, Entry::new));
    }

    static final Codec<ChristmasData> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Entry.CODEC)
            .xmap(ChristmasData::new, data -> data.players);
    private static final SavedDataType<ChristmasData> TYPE = new SavedDataType<>(
            ResourceLocationUtil.toNekoLoc("christmas"), () -> new ChristmasData(Map.of()), CODEC, DataFixTypes.LEVEL);
    private final Map<UUID, Entry> players;
    // Visits and sleep sessions are temporary. The signed companion is saved as a regular entity.
    private final Map<UUID, Long> visits = new HashMap<>();
    private final Map<UUID, Long> sleepers = new HashMap<>();

    ChristmasData(Map<UUID, Entry> players) {
        this.players = new HashMap<>(players);
    }

    public static ChristmasData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** The December year identifies the season, including the following January. */
    public static int season(LocalDate date) {
        if (date.getMonthValue() == 12 && date.getDayOfMonth() >= 10) return date.getYear();
        if (date.getMonthValue() == 1 && date.getDayOfMonth() <= 10) return date.getYear() - 1;
        return 0;
    }

    boolean visited(UUID player, long night) {
        return visits.getOrDefault(player, Long.MIN_VALUE) == night;
    }

    void markVisit(UUID player, long night) {
        visits.put(player, night);
    }

    void sleep(UUID player, long night) {
        sleepers.put(player, night);
    }

    boolean wokeNextDay(UUID player, long day) {
        Long start = sleepers.remove(player);
        return start != null && start + 1 == day;
    }

    public enum Step { BELL, SHARE, TEA, INVITE, HOME, CLOSED }

    public Step step(UUID player, LocalDate date) {
        int season = season(date);
        if (season == 0) return Step.CLOSED;
        Entry entry = players.getOrDefault(player, Entry.EMPTY);
        if (entry.bellSeason() != season) return Step.BELL;
        if (entry.sharedSeason() != season) return Step.SHARE;
        if (entry.teaSeason() != season) return Step.TEA;
        return entry.homeSeason() != season ? Step.INVITE : Step.HOME;
    }

    public boolean hasGift(UUID player, LocalDate date) {
        return players.getOrDefault(player, Entry.EMPTY).giftDay() >= date.toEpochDay();
    }

    public boolean hasBell(UUID player, LocalDate date) {
        int season = season(date);
        return season != 0 && players.getOrDefault(player, Entry.EMPTY).bellSeason() == season;
    }

    boolean claimGift(UUID player, LocalDate date) {
        if (season(date) == 0 || hasGift(player, date)) return false;
        var e = players.getOrDefault(player, Entry.EMPTY);
        players.put(player, new Entry(date.toEpochDay(), e.bellSeason(), e.sharedSeason(), e.teaSeason(), e.homeSeason()));
        setDirty();
        return true;
    }

    public boolean claimBell(UUID player, LocalDate date) {
        return advance(player, date, Step.BELL);
    }

    /** Advance only from the expected step, including when two interaction callbacks arrive together. */
    public boolean advance(UUID player, LocalDate date, Step expected) {
        if (step(player, date) != expected || !players.containsKey(player)) return false;
        var e = players.get(player);
        int s = season(date);
        Entry next = switch (expected) {
            case BELL -> hasGift(player, date) ? new Entry(e.giftDay(), s, 0, 0, 0) : null;
            case SHARE -> new Entry(e.giftDay(), s, s, 0, 0);
            case TEA -> new Entry(e.giftDay(), s, s, s, 0);
            case INVITE -> new Entry(e.giftDay(), s, s, s, s);
            default -> null;
        };
        if (next == null) return false;
        players.put(player, next);
        setDirty();
        return true;
    }
}

package org.cneko.toneko.common.mod.settlement;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;
import org.cneko.toneko.common.mod.entities.CourierNekoEntity;
import org.cneko.toneko.common.mod.entities.GhostNekoEntity;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.boss.NekoBoss;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.Settlement.*;

public final class SettlementData extends SavedData {
    static final Codec<SettlementData> CODEC = Settlement.CODEC.listOf().xmap(
            SettlementData::new, data -> List.copyOf(data.villages));
    private static final SavedDataType<SettlementData> TYPE = new SavedDataType<>(
            ResourceLocationUtil.toNekoLoc("settlements"), () -> new SettlementData(List.of()), CODEC, DataFixTypes.LEVEL);
    final List<Settlement> villages;
    private final Map<UUID, Settlement> membership = new HashMap<>();

    private record CachedSurvey(long time, SettlementSurvey survey) {}
    private final LinkedHashMap<BlockPos, CachedSurvey> cache = new LinkedHashMap<>();

    SettlementSurvey survey(ServerLevel level, BlockPos center) {
        var cached = cache.get(center);
        if (cached != null && level.getGameTime() - cached.time() < 20) return cached.survey();
        var survey = SettlementSurvey.scan(level, center, villages);
        if (cache.size() >= 32) cache.pollFirstEntry();
        cache.put(center, new CachedSurvey(level.getGameTime(), survey));
        return survey;
    }

    void sitesChanged() {
        cache.clear();
        setDirty();
    }

    SettlementData(List<Settlement> entries) {
        villages = new ArrayList<>(entries);
        for (var v : villages) v.residents.keySet().forEach(id -> membership.put(id, v));
    }

    public static SettlementData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    Settlement nearby(BlockPos pos) {
        return villages.stream().filter(v -> v.contains(pos))
                .min(Comparator.comparingDouble(v -> v.center.distSqr(pos))).orElse(null);
    }

    Settlement village(UUID id) { return membership.get(id); }

    public boolean registered(UUID id) { return membership.containsKey(id); }

    public Resident resident(UUID id) {
        var v = membership.get(id);
        return v != null && v.active() ? v.residents.get(id) : null;
    }

    public BlockPos center(UUID id) { return membership.get(id).center; }

    public void worked(UUID id, long time) {
        var r = resident(id);
        if (r == null) return;
        var next = r.restock(Math.floorDiv(time, DAY));
        if (next != r) {
            membership.get(id).residents.put(id, next);
            setDirty();
        }
    }

    public void leave(UUID id) {
        Settlement v = membership.remove(id);
        if (v != null) {
            v.residents.remove(id);
            sitesChanged();
        }
    }

    static boolean eligible(NekoEntity n, Optional<UUID> manager) {
        return n.isAlive() && n.isNeko() && !n.isNekoBaby() && !(n instanceof GhostNekoEntity)
                && !(n instanceof ChristmasNekoEntity)
                && !(n instanceof CourierNekoEntity)
                && !(n instanceof NekoBoss) && (n.getOwners().isEmpty() || manager.filter(n::hasOwner).isPresent());
    }

    List<NekoEntity> candidates(ServerLevel level, BlockPos center, Optional<UUID> manager) {
        return level.getEntitiesOfClass(NekoEntity.class, new AABB(center).inflate(RADIUS),
                n -> !registered(n.getUUID()) && center.distSqr(n.blockPosition()) <= RADIUS * RADIUS
                        && eligible(n, manager)).stream()
                .sorted(Comparator.comparingDouble(n -> center.distSqr(n.blockPosition()))).limit(LIMIT).toList();
    }

    void add(Settlement village, NekoEntity n, BlockPos bed) {
        if (membership.putIfAbsent(n.getUUID(), village) != null) return;
        village.growth.dismissed.remove(n.getUUID());
        village.residents.put(n.getUUID(), new Resident(n.getUUID(), n.getName().getString(), bed));
        sitesChanged();
    }

    // Called by ticking tea tables, including those placed before this feature existed.
    public static void probe(ServerLevel level, TeaTableBlockEntity table) {
        var data = get(level);
        BlockPos pos = table.getBlockPos();
        if (data.nearby(pos) != null) return;
        var people = data.candidates(level, pos, table.manager());
        if (people.size() < 3) return;
        var survey = SettlementSurvey.scan(level, pos, data.villages);
        if (!qualifies(people.size(), survey.beds.size(), survey.crops)) return;
        var v = new Settlement(pos, table.manager());
        data.villages.add(v);
        for (int i = 0; i < Math.min(people.size(), survey.beds.size()); i++) {
            data.add(v, people.get(i), survey.beds.get(i));
        }
    }

    public static void tick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            var data = get(level);
            for (var it = data.villages.iterator(); it.hasNext();) {
                var village = it.next();
                if (Math.floorMod(level.getGameTime() + village.id.hashCode(), INTERVAL) != 0
                        || !level.isPositionEntityTicking(village.center)) continue;
                if (!data.update(level, village)) {
                    village.stores.release(level, village.center);
                    village.residents.keySet().forEach(data.membership::remove);
                    it.remove();
                    data.sitesChanged();
                }
            }
        }
    }

    private boolean update(ServerLevel level, Settlement v) {
        boolean formed = v.active();
        boolean table = level.getBlockState(v.center).is(ToNekoBlocks.TEA_TABLE);
        var survey = SettlementSurvey.scan(level, v.center, villages);
        var before = new LinkedHashMap<>(v.residents);
        for (var r : before.values()) {
            var n = level.getEntity(r.id());
            if (n instanceof NekoEntity neko && (!eligible(neko, v.manager)
                    || !formed && !v.contains(neko.blockPosition()))) {
                leave(r.id());
                continue;
            }
            if (r.bed().filter(p -> level.hasChunkAt(p) && !survey.beds.contains(p)).isPresent()) {
                r = r.home(null);
            }
            if (r.station().isPresent() && level.hasChunkAt(r.station().get())
                    && survey.stations.get(r.station().get()) != r.job()) {
                r = r.assign(Profession.NONE, null);
            }
            v.residents.put(r.id(), r);
        }
        boolean ready = table && qualifies(v.residents.size(), survey.beds.size(), survey.crops);
        int oldDecline = v.decline;
        if (!v.advance(ready, !table || v.residents.size() < 3 || survey.complete)) {
            if (formed) announce(level, v, "dissolved");
            return false;
        }
        boolean founded = !formed && v.active();
        survey.fillVacancies(v, founded);
        if (v.active() && table) {
            SettlementEvents.refresh(level, v);
            SettlementEvents.checkTea(level, v);
        }
        if (v.active()) v.growth.tick(level, this, v, survey, ready);
        if (founded) announce(level, v, "founded");
        if (oldDecline == 0 && v.decline > 0) announce(level, v, "declining");
        if (!before.equals(v.residents)) sitesChanged();
        else if (!formed || oldDecline != v.decline) setDirty();
        return true;
    }

    private void announce(ServerLevel level, Settlement v, String key) {
        for (var player : level.players()) {
            if (v.contains(player.blockPosition())) player.sendSystemMessage(Component.translatable("settlement.toneko." + key));
        }
    }
}

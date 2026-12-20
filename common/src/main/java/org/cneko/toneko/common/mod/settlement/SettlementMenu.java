package org.cneko.toneko.common.mod.settlement;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.cneko.toneko.common.mod.blocks.TeaTableBlockEntity;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.packets.SettlementActionPayload;
import org.cneko.toneko.common.mod.packets.SettlementViewPayload;
import org.cneko.toneko.common.mod.packets.SettlementViewPayload.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.Settlement.*;

/** The client selects a resident or a posted request. Prices, available sites and permissions come from the world. */
public final class SettlementMenu {
    private static final UUID EMPTY = new UUID(0, 0);

    public static void open(ServerPlayer player, TeaTableBlockEntity table) {
        if (table.manager().isEmpty()) table.setManager(player.getUUID());
        var data = SettlementData.get(player.level());
        var village = data.nearby(table.getBlockPos());
        if (village != null && village.manager.isEmpty() && table.getBlockPos().equals(village.center)) {
            village.manager = table.manager();
            data.setDirty();
        }
        send(player, table, village, "", true);
    }

    public static void handle(ServerPlayer player, SettlementActionPayload request) {
        var level = player.level();
        if (player.isSpectator() || !player.isAlive() || !player.isWithinBlockInteractionRange(request.table(), 0)
                || !level.hasChunkAt(request.table())
                || !(level.getBlockEntity(request.table()) instanceof TeaTableBlockEntity table)) return;
        var data = SettlementData.get(level);
        Settlement v = data.nearby(request.table());
        String result = "";
        if (!request.action().equals("refresh")) {
            if (v == null || !v.active() || !v.id.equals(request.village())) return;
            if (request.action().equals("submit")) {
                result = SettlementEvents.submit(player, v, request.target());
            } else if (request.action().equals("trade")) {
                result = trade(player, v, request);
                if (result.isEmpty()) data.setDirty();
            } else {
                if (v.manager.filter(player.getUUID()::equals).isEmpty()) return;
                switch (request.action()) {
                    case "deposit", "take", "farm" -> {
                        result = supplies(player, v.stores, request);
                        if (result.isEmpty()) data.setDirty();
                    }
                    default -> {
                        result = manage(level, data, v, request);
                        if (result.isEmpty()) data.sitesChanged();
                    }
                }
            }
        }
        send(player, table, v, result, false);
    }

    private static String supplies(ServerPlayer player, SettlementStores stores, SettlementActionPayload request) {
        if (request.action().equals("farm")) {
            stores.farming = request.value().equals("on");
            return "";
        }
        var good = SettlementStores.Good.find(request.value());
        if (good == null) return "unavailable";
        var inventory = player.getInventory();
        if (request.action().equals("take")) {
            if (stores.room(good) == SettlementStores.CAPACITY) return "store_empty";
            var stack = stores.withdraw(good, inventory.getNonEquipmentItems());
            if (stack.isEmpty()) return "bag_full";
            inventory.placeItemBackInInventory(stack);
        } else if (stores.deposit(good, inventory.getNonEquipmentItems()) == 0) {
            return "store_no_items";
        }
        inventory.setChanged();
        return "";
    }

    private static String manage(ServerLevel level, SettlementData data, Settlement v, SettlementActionPayload action) {
        if (action.action().equals("migration")) {
            v.growth.setOpen(action.value().equals("on"));
            return "";
        }
        if (action.action().equals("rename")) {
            String name = action.value().strip();
            if (name.isEmpty() || name.length() > 24 || name.chars().anyMatch(c -> Character.isISOControl(c) || c == '§')) {
                return "bad_name";
            }
            v.name = name;
            return "";
        }
        UUID id = action.target();
        if (action.action().equals("invite")) {
            if (v.residents.size() >= LIMIT || data.registered(id)
                    || !(level.getEntity(id) instanceof NekoEntity n)
                    || !v.contains(n.blockPosition()) || !SettlementData.eligible(n, v.manager)) return "away";
            var beds = data.survey(level, v.center).freeBeds(v);
            var bed = beds.stream().filter(p -> level.hasChunkAt(p) && SettlementSurvey.bed(level.getBlockState(p))).findFirst();
            if (bed.isEmpty()) return "no_bed";
            data.add(v, n, bed.get());
            return "";
        }
        Resident r = v.residents.get(id);
        if (r == null) return "away";
        switch (action.action()) {
            case "leave" -> {
                v.growth.dismissed.add(id);
                data.leave(id);
            }
            case "bed" -> {
                var beds = data.survey(level, v.center).beds;
                if (beds.isEmpty()) return "no_bed";
                int index = r.bed().map(beds::indexOf).orElse(-1);
                BlockPos next = beds.get((index + 1) % beds.size());
                if (!level.hasChunkAt(next) || !SettlementSurvey.bed(level.getBlockState(next))) return "no_bed";
                v.swapBed(r, next);
            }
            case "job" -> {
                var free = data.survey(level, v.center).freeStations(v);
                var next = free.entrySet().stream()
                        .filter(e -> e.getValue().ordinal() > r.job().ordinal())
                        .filter(e -> level.hasChunkAt(e.getKey()) && level.getBlockState(e.getKey()).is(e.getValue().station()))
                        .min(Map.Entry.comparingByValue());
                if (next.isEmpty() && r.job() == Profession.NONE) return "no_job";
                v.residents.put(id, next.map(e -> r.assign(e.getValue(), e.getKey()))
                        .orElseGet(() -> r.assign(Profession.NONE, null)));
            }
            default -> { return "away"; }
        }
        return "";
    }

    private static boolean present(ServerLevel level, Settlement village, Resident r) {
        return level.getEntity(r.id()) instanceof NekoEntity n && n.isAlive() && village.contains(n.blockPosition());
    }

    private static String trade(ServerPlayer player, Settlement v, SettlementActionPayload request) {
        Resident r = v.residents.get(request.target());
        if (r == null || !present(player.level(), v, r) || r.job() == Profession.NONE
                || !r.job().name().equals(request.value()) || r.stock() <= 0
                || r.station().filter(p -> player.level().hasChunkAt(p)
                && player.level().getBlockState(p).is(r.job().station())).isEmpty()) return "unavailable";
        var inventory = player.getInventory();
        if (!r.job().pay(inventory.getNonEquipmentItems())) return "poor";
        v.residents.put(r.id(), r.sold());
        inventory.placeItemBackInInventory(r.job().offer());
        inventory.setChanged();
        return "";
    }

    private static void send(ServerPlayer player, TeaTableBlockEntity table, Settlement v, String result, boolean open) {
        var level = player.level();
        var data = SettlementData.get(level);
        var center = v == null ? table.getBlockPos() : v.center;
        var survey = data.survey(level, center);
        var owner = v == null ? table.manager() : v.manager;
        boolean manager = owner.filter(player.getUUID()::equals).isPresent();
        var candidates = v == null || (v.active() && manager && v.residents.size() < LIMIT)
                ? data.candidates(level, center, owner) : List.<NekoEntity>of();
        List<Row> rows = new ArrayList<>();
        if (v != null && v.active()) {
            SettlementEvents.refresh(level, v);
            for (var r : v.residents.values()) {
                String name = level.getEntity(r.id()) instanceof NekoEntity n ? n.getName().getString() : r.name();
                rows.add(new Row(r.id(), name, true, r.bed(), r.job(), r.station(), r.stock(), present(level, v, r)));
            }
            if (manager) for (var n : candidates) {
                rows.add(new Row(n.getUUID(), n.getName().getString(), false, Optional.empty(), Profession.NONE,
                        Optional.empty(), 0, true));
            }
        }
        ServerPlayNetworking.send(player, new SettlementViewPayload(table.getBlockPos(), center, v == null ? EMPTY : v.id,
                v == null ? "" : v.name, manager, v == null ? 0 : 100 * v.progress / DAY,
                v == null || v.decline == 0 ? 0 : (GRACE - v.decline + 1199) / 1200,
                survey.beds.size(), survey.crops, v == null ? candidates.size() : v.residents.size(), rows,
                v == null ? SettlementStores.Snapshot.EMPTY : v.stores.snapshot(),
                v == null ? SettlementBoard.EMPTY : v.board,
                v == null || !v.active() ? SettlementGrowth.View.EMPTY : v.growth.view(level, v, survey),
                result.isEmpty() && !survey.complete ? "partial" : result, open));
    }
}

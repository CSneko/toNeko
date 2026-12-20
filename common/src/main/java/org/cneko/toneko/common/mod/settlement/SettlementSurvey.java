package org.cneko.toneko.common.mod.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.cneko.toneko.common.mod.settlement.Settlement.RADIUS;

/** Loaded chunks only. ChunkAccess.findBlocks first tests each section's palette. */
final class SettlementSurvey {
    final List<BlockPos> beds = new ArrayList<>();
    final Map<BlockPos, Profession> stations = new LinkedHashMap<>();
    int crops;
    boolean complete = true;

    static boolean bed(BlockState state) {
        return state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    private static boolean relevant(BlockState state) {
        return state.is(ToNekoBlocks.CATNIP) || bed(state) || Profession.at(state.getBlock()) != Profession.NONE;
    }

    static SettlementSurvey scan(ServerLevel level, BlockPos center, Collection<Settlement> all) {
        SettlementSurvey survey = new SettlementSurvey();
        for (int x = (center.getX() - RADIUS) >> 4; x <= (center.getX() + RADIUS) >> 4; x++) {
            for (int z = (center.getZ() - RADIUS) >> 4; z <= (center.getZ() + RADIUS) >> 4; z++) {
                int dx = Math.clamp(center.getX() - x * 16, 0, 15) + x * 16 - center.getX();
                int dz = Math.clamp(center.getZ() - z * 16, 0, 15) + z * 16 - center.getZ();
                if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    survey.complete = false;
                    continue;
                }
                chunk.findBlocks(SettlementSurvey::relevant, (pos, state) -> {
                    if (center.distSqr(pos) > RADIUS * RADIUS) return;
                    if (state.is(ToNekoBlocks.CATNIP)) survey.crops++;
                    else if (bed(state)) survey.beds.add(pos.immutable());
                    else survey.stations.put(pos.immutable(), Profession.at(state.getBlock()));
                });
                // Keep the beds and work sites of vanilla villagers free for their owners.
                level.getPoiManager().getInChunk(type -> true, chunk.getPos(), PoiManager.Occupancy.IS_OCCUPIED)
                        .forEach(poi -> {
                            survey.beds.remove(poi.getPos());
                            survey.stations.remove(poi.getPos());
                        });
            }
        }
        // Neighbouring settlement radii can overlap, but a bed or job site has one user.
        for (Settlement other : all) {
            if (other.center.equals(center)) continue;
            for (var r : other.residents.values()) {
                r.bed().ifPresent(survey.beds::remove);
                r.station().ifPresent(survey.stations::remove);
            }
        }
        survey.beds.sort(Comparator.comparingDouble(center::distSqr));
        return survey;
    }

    List<BlockPos> freeBeds(Settlement village) {
        List<BlockPos> free = new ArrayList<>(beds);
        for (var r : village.residents.values()) r.bed().ifPresent(free::remove);
        return free;
    }

    Map<BlockPos, Profession> freeStations(Settlement village) {
        Map<BlockPos, Profession> free = new LinkedHashMap<>(stations);
        for (var r : village.residents.values()) r.station().ifPresent(free::remove);
        return free;
    }

    void fillVacancies(Settlement village, boolean assignJobs) {
        var bedsLeft = freeBeds(village).iterator();
        var sites = freeStations(village).entrySet().iterator();
        village.residents.replaceAll((id, resident) -> {
            if (resident.bed().isEmpty() && bedsLeft.hasNext()) resident = resident.home(bedsLeft.next());
            if (assignJobs && resident.station().isEmpty() && sites.hasNext()) {
                var site = sites.next();
                resident = resident.assign(site.getValue(), site.getKey());
            }
            return resident;
        });
    }
}

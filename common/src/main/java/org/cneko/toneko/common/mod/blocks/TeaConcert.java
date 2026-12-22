package org.cneko.toneko.common.mod.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.christmas.JingleBells;
import org.cneko.toneko.common.mod.entities.AdventurerNeko;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.NoelleMaidNekoEntity;
import org.cneko.toneko.common.mod.entities.SeatEntity;

import java.util.Comparator;

import static net.minecraft.world.level.block.state.properties.NoteBlockInstrument.*;

/** One live performance per tea party. Only the table keeps time when performers step away. */
final class TeaConcert {
    private static final int RANGE = 8;
    private final TeaParty party;
    private final Vec3 center;
    private final long start;
    private NekoEntity holly;
    private NekoEntity maid;
    private NekoEntity adventurer;
    // A bell request without Holly starts at the table. Once she takes over, her absence leaves a rest.
    private boolean tableBell = true;

    TeaConcert(ServerLevel level, TeaParty party, BlockPos table) {
        this.party = party;
        center = Vec3.atCenterOf(table);
        // Allow the arrival chime and seating message to finish first.
        start = level.getGameTime() + 20;
        findMusicians(level);
    }

    boolean hasHolly() {
        return holly != null;
    }

    private boolean ready(ServerLevel level, NekoEntity neko) {
        if (neko == null || !neko.isAlive() || neko.level() != level || neko.isSleeping() || neko.isVehicle()
                || neko.getTarget() != null || neko.distanceToSqr(center) > RANGE * RANGE) return false;
        return !neko.isPassenger() || (neko.getVehicle() instanceof SeatEntity seat && party.includes(seat));
    }

    private void findMusicians(ServerLevel level) {
        var nearby = level.getEntitiesOfClass(NekoEntity.class, AABB.ofSize(center, RANGE * 2, RANGE * 2, RANGE * 2),
                neko -> ready(level, neko));
        nearby.sort(Comparator.comparingDouble(neko -> neko.distanceToSqr(center)));
        holly = maid = adventurer = null;
        for (var neko : nearby) {
            if (neko instanceof ChristmasNekoEntity || (neko instanceof AdventurerNeko && "holly".equals(neko.getSkin()))) {
                if (holly == null) holly = neko;
            } else if (neko instanceof NoelleMaidNekoEntity && maid == null) {
                maid = neko;
            } else if (neko instanceof AdventurerNeko && adventurer == null) {
                adventurer = neko;
            }
        }
        if (holly != null) tableBell = false;
    }

    /** Return false once the final bar has ended. Never replay missed beats after a pause. */
    boolean tick(ServerLevel level, long now) {
        long elapsed = now - start;
        if (elapsed >= (long) JingleBells.STEPS * JingleBells.STEP_TICKS) return false;
        if (elapsed < 0 || elapsed % JingleBells.STEP_TICKS != 0) return true;
        int step = (int) elapsed / JingleBells.STEP_TICKS;
        // Players can join on a downbeat. Signing a contract replaces Holly's entity mid-measure.
        if (step % JingleBells.BAR == 0 || (holly != null && holly.isRemoved())) findMusicians(level);
        Vec3 top = center.add(0, 0.5, 0);
        JingleBells.play(level, top, BASS, step, 0.38f);
        if (tableBell) JingleBells.play(level, top, BELL, step, 0.65f);
        else perform(level, holly, BELL, step, 0.65f);
        perform(level, maid, HARP, step, 0.45f);
        perform(level, adventurer, XYLOPHONE, step, 0.30f);
        return true;
    }

    private void perform(ServerLevel level, NekoEntity neko, NoteBlockInstrument part, int step, float volume) {
        if (!ready(level, neko)) return;
        JingleBells.play(level, neko.getEyePosition(), part, step, volume);
        if (step % (4 * JingleBells.BAR) == 2 * JingleBells.BAR && !neko.isPassenger()) {
            neko.playExpressAnim("dance");
        }
    }
}

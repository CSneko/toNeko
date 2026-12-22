package org.cneko.toneko.common.mod.christmas;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.Vec3;
import org.cneko.toneko.common.mod.entities.ChristmasNekoEntity;

import static net.minecraft.world.level.block.state.properties.NoteBlockInstrument.*;

/** G major (F means F#), 120 BPM. Each column is an eighth note. Lowercase is one octave up, '-' lets a note ring. */
public final class JingleBells {
    public static final int STEP_TICKS = 5;
    public static final int BAR = 8;
    private static final String SCALE = "-G-A-BC-D-E-Fg-a-bc-d-e-f";
    private record Measure(String bell, String bass, String harp, String wood) {}

    private static final Measure[] SCORE = {
            new Measure("B-B-B---", "g---D---", "--b---d-", "------Dg"),
            new Measure("B-B-B---", "g---D---", "--b---d-", "-----gDB"),
            new Measure("B-D-G--A", "g---D---", "--b---g-", "---B----"),
            new Measure("B-------", "g---D---", "--g-d-b-", "--DBG---"),
            new Measure("C-C-C--C", "c---g---", "--g---e-", "-----EG-"),
            new Measure("C-B-B-BB", "g---D---", "--b---d-", "---G-D--"),
            new Measure("B-A-A-B-", "a---E---", "--g---e-", "---E--G-"),
            new Measure("A---D---", "D---A---", "--a---F-", "--FA--DF"),
            new Measure("B-B-B---", "g---D---", "G-B-D-g-", "-G---BDg"),
            new Measure("B-B-B---", "E---B---", "E-g-b-g-", "-G---gEB"),
            new Measure("B-D-G--A", "g---D---", "G-B-D-b-", "---B-D--"),
            new Measure("B-------", "g---D---", "G-B-g-d-", "--gDB-G-"),
            new Measure("C-C-C--C", "c---g---", "C-E-g-c-", "-G---EG-"),
            new Measure("C-B-B-BB", "g---D---", "G-B-D-g-", "---G-D--"),
            new Measure("D-D-C-A-", "D---A---", "D-F-a-F-", "-F-A-D-F"),
            new Measure("G-------", "g-------", "G-B-D-g-", "----B-Dg")
    };
    public static final int STEPS = SCORE.length * BAR;

    private JingleBells() {}

    // Note block pitches run from F# (0) to F# (24).
    public static int pitch(NoteBlockInstrument instrument, int step) {
        Measure measure = SCORE[step / BAR];
        String part = switch (instrument) {
            case BELL -> measure.bell;
            case BASS -> measure.bass;
            case HARP -> measure.harp;
            case XYLOPHONE -> measure.wood;
            default -> throw new IllegalArgumentException(instrument.toString());
        };
        char note = part.charAt(step % BAR);
        if (note == '-') return -1;
        int pitch = SCALE.indexOf(note);
        if (pitch < 0) throw new IllegalArgumentException("Unknown note " + note);
        return pitch;
    }

    public static void play(ServerLevel level, Vec3 position, NoteBlockInstrument instrument, int step, float volume) {
        int note = pitch(instrument, step);
        if (note < 0) return;
        level.playSound(null, position.x, position.y, position.z, instrument.getSoundEvent(),
                SoundSource.RECORDS, volume, NoteBlock.getPitchFromNote(note));
        level.sendParticles(ParticleTypes.NOTE, position.x, position.y + 0.35, position.z, 0,
                note / 24.0, 0, 0, 1);
    }

    /** Just the first three beats, following Holly as she approaches with a parcel. */
    public static void arrival(ServerLevel level, ChristmasNekoEntity holly) {
        int elapsed = holly.tickCount - 1;
        if (elapsed >= 0 && elapsed < 6 * STEP_TICKS && elapsed % STEP_TICKS == 0) {
            play(level, holly.getEyePosition(), BELL, elapsed / STEP_TICKS, 0.5f);
        }
    }
}

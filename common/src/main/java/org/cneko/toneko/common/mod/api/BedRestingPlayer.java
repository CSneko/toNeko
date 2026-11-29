package org.cneko.toneko.common.mod.api;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import java.util.Optional;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

/** A synchronized, awake rest on a bed; separate from vanilla's sleeping position. */
public interface BedRestingPlayer {
    AttachmentType<BlockPos> RESTING_BED = AttachmentRegistry.create(toNekoLoc("resting_bed"),
            builder -> builder.syncWith(BlockPos.STREAM_CODEC, AttachmentSyncPredicate.all()));

    static void init() {
        // Register during common bootstrap, before either loader handles attachment synchronization.
    }

    Optional<BlockPos> toneko$getRestingBed();
    void toneko$setRestingBed(Optional<BlockPos> bed);
}

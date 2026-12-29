package org.cneko.toneko.common.mod.packets;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.mail.MailRecord;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record PostStationViewPayload(
        BlockPos stationPos,
        Optional<Integer> courierId,
        List<MailRecord> inbox,
        List<PlayerEntry> knownPlayers,
        boolean globalEnabled,
        boolean hasPaper,
        boolean isCreative,
        boolean open
) implements CustomPacketPayload {

    public record PlayerEntry(UUID uuid, String name) {
        public static final Codec<PlayerEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("uuid").forGetter(PlayerEntry::uuid),
                Codec.STRING.fieldOf("name").forGetter(PlayerEntry::name)
        ).apply(i, PlayerEntry::new));
    }

    public static final Type<PostStationViewPayload> ID =
            new Type<>(ResourceLocationUtil.toNekoLoc("post_station_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PostStationViewPayload> CODEC =
            ByteBufCodecs.fromCodecWithRegistries(RecordCodecBuilder.create(i -> i.group(
                    BlockPos.CODEC.fieldOf("station_pos").forGetter(PostStationViewPayload::stationPos),
                    Codec.INT.optionalFieldOf("courier_id").forGetter(PostStationViewPayload::courierId),
                    MailRecord.CODEC.listOf().fieldOf("inbox").forGetter(PostStationViewPayload::inbox),
                    PlayerEntry.CODEC.listOf().fieldOf("known_players").forGetter(PostStationViewPayload::knownPlayers),
                    Codec.BOOL.fieldOf("global_enabled").forGetter(PostStationViewPayload::globalEnabled),
                    Codec.BOOL.fieldOf("has_paper").forGetter(PostStationViewPayload::hasPaper),
                    Codec.BOOL.fieldOf("is_creative").forGetter(PostStationViewPayload::isCreative),
                    Codec.BOOL.fieldOf("open").forGetter(PostStationViewPayload::open)
            ).apply(i, PostStationViewPayload::new)));

    @Override
    public Type<PostStationViewPayload> type() {
        return ID;
    }
}

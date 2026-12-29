package org.cneko.toneko.common.mod.packets;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

public record MailActionPayload(
        BlockPos stationPos,
        String action,
        String mailId
) implements CustomPacketPayload {

    public static final Type<MailActionPayload> ID =
            new Type<>(ResourceLocationUtil.toNekoLoc("mail_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MailActionPayload> CODEC =
            ByteBufCodecs.fromCodecWithRegistries(RecordCodecBuilder.create(i -> i.group(
                    BlockPos.CODEC.fieldOf("station_pos").forGetter(MailActionPayload::stationPos),
                    Codec.STRING.fieldOf("action").forGetter(MailActionPayload::action),
                    Codec.STRING.optionalFieldOf("mail_id", "").forGetter(MailActionPayload::mailId)
            ).apply(i, MailActionPayload::new)));

    @Override
    public Type<MailActionPayload> type() {
        return ID;
    }
}

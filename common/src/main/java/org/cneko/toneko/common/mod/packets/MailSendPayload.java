package org.cneko.toneko.common.mod.packets;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.util.List;
import java.util.UUID;

public record MailSendPayload(
        BlockPos stationPos,
        String scope,
        List<UUID> targetUuids,
        int maxRecipients,
        boolean anonymous,
        String title,
        String body,
        int giftSlot
) implements CustomPacketPayload {

    public static final Type<MailSendPayload> ID =
            new Type<>(ResourceLocationUtil.toNekoLoc("mail_send"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MailSendPayload> CODEC =
            ByteBufCodecs.fromCodecWithRegistries(RecordCodecBuilder.create(i -> i.group(
                    BlockPos.CODEC.fieldOf("station_pos").forGetter(MailSendPayload::stationPos),
                    Codec.STRING.fieldOf("scope").forGetter(MailSendPayload::scope),
                    UUIDUtil.CODEC.listOf().optionalFieldOf("target_uuids", List.of()).forGetter(MailSendPayload::targetUuids),
                    Codec.INT.fieldOf("max_recipients").forGetter(MailSendPayload::maxRecipients),
                    Codec.BOOL.optionalFieldOf("anonymous", false).forGetter(MailSendPayload::anonymous),
                    Codec.STRING.fieldOf("title").forGetter(MailSendPayload::title),
                    Codec.STRING.fieldOf("body").forGetter(MailSendPayload::body),
                    Codec.INT.optionalFieldOf("gift_slot", -1).forGetter(MailSendPayload::giftSlot)
            ).apply(i, MailSendPayload::new)));

    @Override
    public Type<MailSendPayload> type() {
        return ID;
    }
}

package org.cneko.toneko.common.mod.packets;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

public record MailResultPayload(
        boolean success,
        String code,
        String messageKey
) implements CustomPacketPayload {

    public static final Type<MailResultPayload> ID =
            new Type<>(ResourceLocationUtil.toNekoLoc("mail_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MailResultPayload> CODEC =
            ByteBufCodecs.fromCodecWithRegistries(RecordCodecBuilder.create(i -> i.group(
                    Codec.BOOL.fieldOf("success").forGetter(MailResultPayload::success),
                    Codec.STRING.optionalFieldOf("code", "").forGetter(MailResultPayload::code),
                    Codec.STRING.optionalFieldOf("message_key", "").forGetter(MailResultPayload::messageKey)
            ).apply(i, MailResultPayload::new)));

    @Override
    public Type<MailResultPayload> type() {
        return ID;
    }
}

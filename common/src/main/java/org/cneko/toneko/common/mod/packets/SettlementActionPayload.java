package org.cneko.toneko.common.mod.packets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.util.UUID;

public record SettlementActionPayload(BlockPos table, UUID village, String action, UUID target, String value)
        implements CustomPacketPayload {
    public static final Type<SettlementActionPayload> ID = new Type<>(ResourceLocationUtil.toNekoLoc("settlement_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SettlementActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SettlementActionPayload::table,
            UUIDUtil.STREAM_CODEC, SettlementActionPayload::village,
            ByteBufCodecs.stringUtf8(12), SettlementActionPayload::action,
            UUIDUtil.STREAM_CODEC, SettlementActionPayload::target,
            ByteBufCodecs.stringUtf8(32), SettlementActionPayload::value,
            SettlementActionPayload::new);

    @Override public Type<SettlementActionPayload> type() { return ID; }
}

package org.cneko.toneko.common.mod.packets;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.cneko.toneko.common.mod.settlement.Profession;
import org.cneko.toneko.common.mod.settlement.SettlementStores;
import org.cneko.toneko.common.mod.settlement.SettlementBoard;
import org.cneko.toneko.common.mod.settlement.SettlementGrowth;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record SettlementViewPayload(BlockPos table, BlockPos center, UUID village, String name, boolean manager, int progress,
                                    int decline, int beds, int crops, int population, List<Row> rows,
                                    SettlementStores.Snapshot stores, SettlementBoard board, SettlementGrowth.View growth,
                                    String status, boolean open) implements CustomPacketPayload {
    public record Row(UUID id, String name, boolean member, Optional<BlockPos> bed, Profession job,
                      Optional<BlockPos> station, int stock, boolean present) {
        static final Codec<Row> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Row::id),
                Codec.STRING.fieldOf("name").forGetter(Row::name),
                Codec.BOOL.fieldOf("member").forGetter(Row::member),
                BlockPos.CODEC.optionalFieldOf("bed").forGetter(Row::bed),
                Codec.STRING.xmap(Profession::valueOf, Profession::name).fieldOf("job").forGetter(Row::job),
                BlockPos.CODEC.optionalFieldOf("station").forGetter(Row::station),
                Codec.INT.fieldOf("stock").forGetter(Row::stock),
                Codec.BOOL.fieldOf("present").forGetter(Row::present)
        ).apply(i, Row::new));
    }

    public static final Type<SettlementViewPayload> ID = new Type<>(ResourceLocationUtil.toNekoLoc("settlement_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SettlementViewPayload> CODEC =
            ByteBufCodecs.fromCodecWithRegistries(RecordCodecBuilder.create(i -> i.group(
                    BlockPos.CODEC.fieldOf("table").forGetter(SettlementViewPayload::table),
                    BlockPos.CODEC.fieldOf("center").forGetter(SettlementViewPayload::center),
                    UUIDUtil.CODEC.fieldOf("id").forGetter(SettlementViewPayload::village),
                    Codec.STRING.fieldOf("name").forGetter(SettlementViewPayload::name),
                    Codec.BOOL.fieldOf("manager").forGetter(SettlementViewPayload::manager),
                    Codec.INT.fieldOf("progress").forGetter(SettlementViewPayload::progress),
                    Codec.INT.fieldOf("decline").forGetter(SettlementViewPayload::decline),
                    Codec.INT.fieldOf("beds").forGetter(SettlementViewPayload::beds),
                    Codec.INT.fieldOf("crops").forGetter(SettlementViewPayload::crops),
                    Codec.INT.fieldOf("population").forGetter(SettlementViewPayload::population),
                    Row.CODEC.listOf().fieldOf("rows").forGetter(SettlementViewPayload::rows),
                    SettlementStores.Snapshot.CODEC.fieldOf("stores").forGetter(SettlementViewPayload::stores),
                    SettlementBoard.CODEC.fieldOf("board").forGetter(SettlementViewPayload::board),
                    SettlementGrowth.View.CODEC.fieldOf("growth").forGetter(SettlementViewPayload::growth),
                    Codec.STRING.fieldOf("status").forGetter(SettlementViewPayload::status),
                    Codec.BOOL.fieldOf("open").forGetter(SettlementViewPayload::open)
            ).apply(i, SettlementViewPayload::new)));

    @Override public Type<SettlementViewPayload> type() { return ID; }
}

package org.cneko.toneko.common.mod.settlement;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.cneko.toneko.common.mod.packets.SettlementActionPayload;
import org.cneko.toneko.common.mod.packets.SettlementViewPayload;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.cneko.toneko.common.mod.settlement.SettlementStores.Good;
import static org.cneko.toneko.common.mod.settlement.SettlementStores.Recipe;
import static org.cneko.toneko.common.mod.settlement.Settlement.*;
import static org.cneko.toneko.common.mod.settlement.Settlement.Activity.*;

public final class SettlementTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        check(qualifies(3, 3, 5) && !qualifies(2, 4, 6) && !qualifies(3, 2, 6) && !qualifies(4, 4, 4), "thresholds");
        var bed = Blocks.RED_BED.defaultBlockState();
        check(SettlementSurvey.bed(bed.setValue(BedBlock.PART, BedPart.HEAD))
                && !SettlementSurvey.bed(bed.setValue(BedBlock.PART, BedPart.FOOT)), "count beds once");

        var v = new Settlement(BlockPos.ZERO, Optional.of(UUID.randomUUID()));
        check(v.contains(new BlockPos(48, 0, 0)) && !v.contains(new BlockPos(48, 0, 1)), "radius");
        for (int t = INTERVAL; t < DAY; t += INTERVAL) check(v.advance(true, true) && !v.active(), "early founding");
        check(v.advance(false, false) && v.progress == DAY - INTERVAL, "pause if unloaded");
        check(v.advance(true, true) && v.active(), "founding");
        check(v.advance(false, true) && v.decline == INTERVAL, "missing center");
        check(v.advance(true, true) && v.decline == 0, "restore center");
        var preview = new Settlement(BlockPos.ZERO, Optional.empty());
        check(!preview.advance(false, true), "reset interrupted founding");
        check(activity(1999) == FREE && activity(2000) == WORK && activity(6000) == FREE
                && activity(8000) == WORK && activity(11000) == TEA && activity(13000) == SLEEP
                && activity(24000) == FREE, "schedule");

        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        v.name = "樱落村";
        v.residents.put(a, new Resident(a, "A", BlockPos.ZERO.east()));
        v.residents.put(b, new Resident(b, "B", BlockPos.ZERO.west()).home(null));
        var survey = new SettlementSurvey();
        survey.beds.addAll(List.of(BlockPos.ZERO.east(), BlockPos.ZERO.south()));
        survey.stations.put(BlockPos.ZERO, Profession.MAID);
        survey.fillVacancies(v, true);
        check(survey.freeBeds(v).isEmpty() && survey.freeStations(v).isEmpty(), "duplicate assignments");
        check(v.residents.get(a).job() == Profession.MAID && v.residents.get(b).job() == Profession.NONE, "one job per site");
        v.swapBed(v.residents.get(a), BlockPos.ZERO.south());
        check(v.residents.get(b).bed().orElseThrow().equals(BlockPos.ZERO.east())
                && v.residents.get(a).bed().orElseThrow().equals(BlockPos.ZERO.south()), "swap in full settlement");
        var data = new SettlementData(List.of(v));
        data.worked(a, 5000);
        v.residents.put(a, data.resident(a).sold());
        data.worked(a, 8000);
        check(data.resident(a).stock() == 3, "double restock");
        var nbt = SettlementData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        var loaded = SettlementData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        var village = loaded.nearby(BlockPos.ZERO);
        check(village.id.equals(v.id) && village.manager.equals(v.manager) && village.name.equals(v.name)
                && loaded.resident(a).equals(data.resident(a)), "save roundtrip");
        check(village.stores.snapshot().equals(SettlementStores.Snapshot.EMPTY), "pre-supplies save");
        village.stores.farming = true;
        check(village.stores.produce(Recipe.FISHER, 0), "fish");
        var updated = SettlementData.CODEC.encodeStart(NbtOps.INSTANCE, loaded).getOrThrow();
        var restored = SettlementData.CODEC.parse(NbtOps.INSTANCE, updated).getOrThrow().nearby(BlockPos.ZERO);
        check(restored.stores.snapshot().equals(village.stores.snapshot()), "stores roundtrip");
        loaded.worked(a, DAY + 2000);
        check(loaded.resident(a).stock() == 4 && data.resident(a).stock() == 3, "next day restock");
        loaded.leave(a);
        check(!loaded.registered(a) && village.residents.size() == 1, "move out");
        for (int t = INTERVAL; t < GRACE; t += INTERVAL) check(v.advance(false, true), "early dissolution");
        check(!v.advance(false, true), "dissolution");

        var holder = Items.EMERALD.builtInRegistryHolder();
        if (!holder.areComponentsBound()) holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        var one = new ItemStack(Items.EMERALD, 1);
        var two = new ItemStack(Items.EMERALD, 2);
        check(!Profession.ARTISAN.pay(List.of(two)) && two.getCount() == 2, "no partial charge");
        check(Profession.ARTISAN.pay(List.of(one, two)) && one.isEmpty() && two.isEmpty(), "split payment");

        var stores = new SettlementStores(new SettlementStores.Snapshot(true, Map.of(
                Good.BREAD, 1, Good.CATNIP, 3, Good.FISH, 63, Good.STRING, 4, Good.COFFEE, 1, Good.PAPER, 3)));
        var before = stores.snapshot();
        check(!stores.produce(Recipe.MAID, 0) && !stores.produce(Recipe.FISHER, 0)
                && stores.snapshot().equals(before), "no material loss on missing input or overflow");
        check(stores.produce(Recipe.EXPLORER, 0) && !stores.produce(Recipe.ARTISAN, 4)
                && stores.snapshot().count(Good.IRON) == 1 && stores.produce(Recipe.ARTISAN, 5)
                && stores.snapshot().count(Good.IRON) == 0 && stores.snapshot().count(Good.INGOT) == 1, "artisan energy");
        check(stores.produce(Recipe.TAILOR, 0) && !stores.produce(Recipe.TAILOR, 0)
                && stores.snapshot().count(Good.WOOL) == 1, "tailor costs");
        check(stores.produce(Recipe.SCHOLAR, 0) && stores.snapshot().count(Good.COFFEE) == 0
                && stores.snapshot().count(Good.PAPER) == 0 && stores.snapshot().count(Good.BOOK) == 1, "scholar costs");
        var bread = Items.BREAD.builtInRegistryHolder();
        if (!bread.areComponentsBound()) bread.bindComponents(net.minecraft.core.component.DataComponentMap.builder()
                .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build());
        var plain = new ItemStack(Items.BREAD, 64);
        var custom = new ItemStack(Items.BREAD, 5);
        custom.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Reserved"));
        check(stores.deposit(Good.BREAD, List.of(custom, plain)) == 63 && plain.getCount() == 1 && custom.getCount() == 5,
                "respect capacity and preserve custom items");
        check(stores.produce(Recipe.MAID, 0) && stores.snapshot().count(Good.CATNIP) == 2
                && stores.snapshot().count(Good.SANDWICH) == 1, "sandwich");
        check(stores.withdraw(Good.BREAD, List.of(custom)).isEmpty()
                && stores.snapshot().count(Good.BREAD) == 62, "full inventory");
        check(stores.withdraw(Good.BREAD, List.of(new ItemStack(Items.BREAD, 60))).getCount() == 4, "partial space");
        var emptyBag = List.of(ItemStack.EMPTY);
        check(stores.withdraw(Good.BREAD, emptyBag).getCount() == 58
                && stores.withdraw(Good.BREAD, emptyBag).isEmpty(), "single withdrawal");
        check(Good.find("bogus") == null && Good.find("IRON") == Good.IRON, "allowed goods");
        check(restored.board.equals(SettlementBoard.EMPTY), "pre-board save");
        var random = net.minecraft.util.RandomSource.create(1234L);
        var kitchen = new Settlement(BlockPos.ZERO, Optional.empty());
        kitchen.residents.put(a, data.resident(a));
        var board = new SettlementBoard(0, true,
                Optional.of(new SettlementBoard.Delivery(UUID.randomUUID(), a, Good.BREAD, 4)),
                Optional.of(new SettlementBoard.Gathering(UUID.randomUUID(), a, true)),
                Optional.empty(), 0).warn(b, BlockPos.ZERO, 40);
        kitchen.board = board;
        var savedBoard = Settlement.CODEC.encodeStart(NbtOps.INSTANCE, kitchen).getOrThrow();
        kitchen = Settlement.CODEC.parse(NbtOps.INSTANCE, savedBoard).getOrThrow();
        check(kitchen.board.equals(board) && board.refresh(kitchen, 11000, random).equals(board), "persistent board");
        check(board.refresh(kitchen, 13000, random).gathering().isEmpty(), "tea ends at dusk");
        check(board.warn(a, BlockPos.ZERO, 100) == board && board.clearAlert().warn(a, BlockPos.ZERO, 6039)
                .alert().isEmpty() && board.clearAlert().warn(a, BlockPos.ZERO, 6040).alert().isPresent(), "alert cooldown");
        var ticket = board.supply().orElseThrow().id();
        var spare = new ItemStack(Items.BREAD, 6);
        check(SettlementBoard.deliver(kitchen, ticket, List.of(custom, plain)).equals("need_items")
                && custom.getCount() == 5 && plain.getCount() == 1, "no custom or partial payment");
        var bag = List.of(custom, plain, spare);
        check(SettlementBoard.deliver(kitchen, b, bag).equals("expired") && spare.getCount() == 6, "wrong order");
        check(SettlementBoard.deliver(kitchen, ticket, bag).equals("delivered") && spare.getCount() == 3
                && plain.isEmpty() && custom.getCount() == 5 && kitchen.stores.snapshot().count(Good.BREAD) == 4,
                "exact split delivery");
        check(SettlementBoard.deliver(kitchen, ticket, bag).equals("expired") && spare.getCount() == 3,
                "no repeated reward");
        check(board.refresh(kitchen, 5000, random).supply().isEmpty(), "cancel restocked order");
        kitchen.board = kitchen.board.gathered();
        check(kitchen.board.refresh(kitchen, 9000, random).equals(kitchen.board), "no second daily event");
        var next = kitchen.board.refresh(kitchen, DAY + 13000, random);
        check(next.gathering().filter(g -> !g.tea()).isPresent()
                && next.supply().orElseThrow().good() == Good.CATNIP, "new day and real shortage");
        kitchen.residents.clear();
        var gone = next.refresh(kitchen, DAY + 14000, random);
        check(gone.gathering().isEmpty() && gone.supply().isEmpty(), "author left");
        var growth = testGrowth(a, b);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var req = new SettlementActionPayload(v.center, v.id, "rename", a, "樱落村");
            SettlementActionPayload.CODEC.encode(buf, req);
            check(req.equals(SettlementActionPayload.CODEC.decode(buf)), "action packet");
            var r = data.resident(a);
            var row = new SettlementViewPayload.Row(a, r.name(), true, r.bed(), r.job(), r.station(), r.stock(), true);
            var view = new SettlementViewPayload(v.center.east(), v.center, v.id, v.name, true, 100, 0, 4, 5, 3, List.of(row), stores.snapshot(), board, growth, "", true);
            SettlementViewPayload.CODEC.encode(buf, view);
            check(view.equals(SettlementViewPayload.CODEC.decode(buf)), "view packet");
        } finally {
            buf.release();
        }
    }

    private static SettlementGrowth.View testGrowth(UUID a, UUID b) {
        var v = new Settlement(BlockPos.ZERO, Optional.empty());
        var legacy = (net.minecraft.nbt.CompoundTag) Settlement.CODEC.encodeStart(NbtOps.INSTANCE, v).getOrThrow();
        legacy.remove("Growth");
        v = Settlement.CODEC.parse(NbtOps.INSTANCE, legacy).getOrThrow();
        var g = v.growth;
        check(!g.assess(v, 0, true, true).open(), "migration opt-in on old saves");
        v.residents.put(a, new Resident(a, "A", BlockPos.ZERO).assign(Profession.MAID, BlockPos.ZERO.east()).restock(1));
        v.residents.put(b, new Resident(b, "B", BlockPos.ZERO.west()).assign(Profession.GUARD, BlockPos.ZERO.south()).restock(1));
        var c = UUID.randomUUID();
        v.residents.put(c, new Resident(c, "C", BlockPos.ZERO.north()));
        g.setOpen(true);
        check(g.assess(v, 1, true, true).reason().equals("food"), "food for new resident");
        v.stores.deposit(Good.BREAD, List.of(new ItemStack(Items.BREAD, 4)));
        check(g.assess(v, 1, true, true).reason().equals("score"), "below score threshold");
        v.stores.produce(Recipe.FISHER, 0);
        var ready = g.assess(v, 1, true, true);
        check(ready.score(3) == 70 && ready.reason().equals("waiting"), "threshold reachable without requests");
        check(g.assess(v, 1, false, true).reason().equals("sites")
                && g.assess(v, 1, true, false).reason().equals("bed"), "missing facilities or free bed");
        g.helped(DAY + 5000);
        check(g.assess(v, 2, true, true).score(3) == 90 && g.assess(v, 3, true, true).score(3) == 50, "recent help and work");
        v.board = v.board.warn(UUID.randomUUID(), BlockPos.ZERO, 10);
        check(g.assess(v, 1, true, true).reason().equals("unsafe"), "alert blocks move even at 70");
        v.board = v.board.clearAlert();
        v.decline = INTERVAL;
        check(g.assess(v, 1, true, true).reason().equals("unsafe"), "decline blocks move");
        v.decline = 0;
        var visitor = UUID.randomUUID();
        for (int tick = 0; tick < 1200; tick += INTERVAL) check(!g.observe(a, tick), "not enough time");
        check(!g.observe(visitor, 1200) && !g.observe(visitor, 2400), "different visitor or chunk unloaded");
        for (int tick = 2600; tick < 3600; tick += INTERVAL) check(!g.observe(visitor, tick), "continuous visit");
        check(g.observe(visitor, 3600), "full minute");
        g.interruptVisit();
        check(!g.observe(visitor, 3800), "short alert resets the visit even between surveys");
        g.arrived(1);
        g.dismissed.add(visitor);
        var saved = Settlement.CODEC.encodeStart(NbtOps.INSTANCE, v).getOrThrow();
        var restored = Settlement.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        var next = restored.growth.assess(restored, 2, true, true);
        check(restored.growth.assess(restored, 1, true, true).reason().equals("tomorrow")
                && next.reason().equals("waiting") && restored.growth.dismissed.contains(visitor)
                && next.helped() && next.open(), "daily limit and decisions persist");
        g.setOpen(false);
        check(g.assess(v, 2, true, true).reason().equals("closed"), "manager can close");
        return next;
    }
}

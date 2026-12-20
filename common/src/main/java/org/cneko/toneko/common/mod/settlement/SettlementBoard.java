package org.cneko.toneko.common.mod.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.cneko.toneko.common.mod.settlement.SettlementStores.Good;
import org.cneko.toneko.common.mod.settlement.SettlementStores.Recipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** One public board per village. Retain the issue flag even when a shortage is resolved by production. */
public record SettlementBoard(long day, boolean issued, Optional<Delivery> supply, Optional<Gathering> gathering,
                              Optional<Alert> alert, long nextAlert) {
    public static final int DELIVERY_XP = 8, GATHERING_XP = 10, DEFENSE_XP = 15;
    public static final int FISH_COST = 2;
    public static final SettlementBoard EMPTY = new SettlementBoard(Long.MIN_VALUE, false,
            Optional.empty(), Optional.empty(), Optional.empty(), 0);

    public record Delivery(UUID id, UUID author, Good good, int count) {
        static final Codec<Delivery> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("Id").forGetter(Delivery::id),
                UUIDUtil.CODEC.fieldOf("Author").forGetter(Delivery::author),
                Codec.STRING.xmap(Good::valueOf, Good::name).fieldOf("Good").forGetter(Delivery::good),
                Codec.intRange(1, 64).fieldOf("Count").forGetter(Delivery::count)
        ).apply(i, Delivery::new));
    }

    public record Gathering(UUID id, UUID author, boolean tea) {
        static final Codec<Gathering> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("Id").forGetter(Gathering::id),
                UUIDUtil.CODEC.fieldOf("Author").forGetter(Gathering::author),
                Codec.BOOL.fieldOf("Tea").forGetter(Gathering::tea)
        ).apply(i, Gathering::new));
    }

    public record Alert(UUID target, BlockPos pos, long until) {
        static final Codec<Alert> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("Target").forGetter(Alert::target),
                BlockPos.CODEC.fieldOf("Pos").forGetter(Alert::pos),
                Codec.LONG.fieldOf("Until").forGetter(Alert::until)
        ).apply(i, Alert::new));
    }

    public static final Codec<SettlementBoard> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("Day").forGetter(SettlementBoard::day),
            Codec.BOOL.fieldOf("Issued").forGetter(SettlementBoard::issued),
            Delivery.CODEC.optionalFieldOf("Supply").forGetter(SettlementBoard::supply),
            Gathering.CODEC.optionalFieldOf("Gathering").forGetter(SettlementBoard::gathering),
            Alert.CODEC.optionalFieldOf("Alert").forGetter(SettlementBoard::alert),
            Codec.LONG.fieldOf("NextAlert").forGetter(SettlementBoard::nextAlert)
    ).apply(i, SettlementBoard::new));

    private static boolean missing(Settlement v, Settlement.Resident r, Good good) {
        if (r == null || r.station().isEmpty()) return false;
        var recipe = Recipe.forJob(r.job());
        return recipe != null && v.stores.room(recipe.result) >= recipe.count
                && recipe.costs.getOrDefault(good, 0) > SettlementStores.CAPACITY - v.stores.room(good);
    }

    SettlementBoard refresh(Settlement v, long time, RandomSource random) {
        long today = Math.floorDiv(time, Settlement.DAY);
        boolean dawn = today > day;
        boolean posted = !dawn && issued;
        var order = supply.filter(d -> !dawn && missing(v, v.residents.get(d.author), d.good));
        var event = gathering.filter(g -> !dawn && v.residents.containsKey(g.author)
                && (!g.tea || Math.floorMod(time, Settlement.DAY) < 13000));
        if (dawn && !v.residents.isEmpty()) {
            var people = List.copyOf(v.residents.keySet());
            UUID author = people.get(random.nextInt(people.size()));
            boolean tea = Math.floorMod(time, Settlement.DAY) < 12000 && random.nextBoolean();
            event = Optional.of(new Gathering(UUID.randomUUID(), author, tea));
        }
        if (!posted) {
            var choices = new ArrayList<Delivery>();
            for (var r : v.residents.values()) {
                var recipe = Recipe.forJob(r.job());
                if (recipe == null) continue;
                recipe.costs.forEach((good, cost) -> {
                    if (missing(v, r, good)) choices.add(new Delivery(UUID.randomUUID(), r.id(), good, cost * 2));
                });
            }
            if (!choices.isEmpty()) {
                posted = true;
                order = Optional.of(choices.get(random.nextInt(choices.size())));
            }
        }
        return new SettlementBoard(Math.max(today, day), posted, order, event, alert, nextAlert);
    }

    static String deliver(Settlement v, UUID id, List<ItemStack> bag) {
        var board = v.board;
        var d = board.supply.orElse(null);
        if (d == null || !id.equals(d.id) || !missing(v, v.residents.get(d.author), d.good)) return "expired";
        if (!v.stores.deliver(d.good, d.count, bag)) return "need_items";
        v.board = new SettlementBoard(board.day, true, Optional.empty(), board.gathering, board.alert, board.nextAlert);
        return "delivered";
    }

    SettlementBoard gathered() {
        return new SettlementBoard(day, issued, supply, Optional.empty(), alert, nextAlert);
    }

    SettlementBoard warn(UUID target, BlockPos pos, long now) {
        if (now < nextAlert || alert.isPresent()) return this;
        return new SettlementBoard(day, issued, supply, gathering, Optional.of(new Alert(target, pos, now + 1200)), now + 6000);
    }

    SettlementBoard clearAlert() {
        return new SettlementBoard(day, issued, supply, gathering, Optional.empty(), nextAlert);
    }
}

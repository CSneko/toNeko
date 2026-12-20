package org.cneko.toneko.common.mod.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.cneko.toneko.common.mod.items.ToNekoItems;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** A small, typed store. Only plain stacks are accepted, so no item components are lost. */
public final class SettlementStores {
    public enum Good {
        CATNIP(() -> ToNekoItems.CATNIP), COFFEE(() -> ToNekoItems.COFFEE_BEANS),
        FISH(() -> Items.COD), IRON(() -> Items.IRON_INGOT),
        BREAD(() -> Items.BREAD), PAPER(() -> Items.PAPER), STRING(() -> Items.STRING),
        SANDWICH(() -> ToNekoItems.CATNIP_SANDWICH), INGOT(() -> ToNekoItems.NEKO_INGOT),
        BOOK(() -> Items.BOOK), WOOL(() -> Items.WHITE_WOOL), SEED(() -> ToNekoItems.CATNIP_SEED);

        private final Supplier<Item> item;
        Good(Supplier<Item> item) { this.item = item; }
        public ItemStack stack(int count) { return new ItemStack(item.get(), count); }
        public static final List<Good> ALL = List.of(values());
        public static Good find(String key) {
            for (Good good : ALL) if (good.name().equals(key)) return good;
            return null;
        }
    }

    public static final int CAPACITY = 64;
    public static final String RETURNED_SUPPLIES = "toneko_returned_supplies";
    private static final Codec<Map<Good, Integer>> CONTENTS = Codec.unboundedMap(
            Codec.STRING.xmap(Good::valueOf, Good::name), Codec.intRange(0, CAPACITY));
    public record Snapshot(boolean farming, Map<Good, Integer> amounts) {
        public static final Snapshot EMPTY = new Snapshot(false, Map.of());
        public static final Codec<Snapshot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("Farming").forGetter(Snapshot::farming),
                CONTENTS.fieldOf("Amounts").forGetter(Snapshot::amounts)
        ).apply(i, Snapshot::new));
        public int count(Good good) { return amounts.getOrDefault(good, 0); }
    }

    private final EnumMap<Good, Integer> amounts = new EnumMap<>(Good.class);
    boolean farming;

    SettlementStores(Snapshot saved) {
        farming = saved.farming();
        amounts.putAll(saved.amounts());
    }

    Snapshot snapshot() { return new Snapshot(farming, Map.copyOf(amounts)); }
    int room(Good good) { return CAPACITY - amounts.getOrDefault(good, 0); }

    int deposit(Good good, List<ItemStack> stacks) {
        int taken = remove(good, room(good), stacks);
        if (taken > 0) amounts.merge(good, taken, Integer::sum);
        return taken;
    }

    boolean deliver(Good good, int count, List<ItemStack> bag) {
        if (room(good) < count || !consume(good, count, bag)) return false;
        amounts.merge(good, count, Integer::sum);
        return true;
    }

    static boolean consume(Good good, int count, List<ItemStack> bag) {
        var plain = good.stack(1);
        if (count <= 0 || bag.stream().filter(s -> ItemStack.isSameItemSameComponents(plain, s))
                .mapToInt(ItemStack::getCount).sum() < count) return false;
        remove(good, count, bag);
        return true;
    }

    private static int remove(Good good, int remaining, List<ItemStack> stacks) {
        int taken = 0;
        ItemStack plain = good.stack(1);
        for (var stack : stacks) {
            if (remaining == 0) break;
            if (!ItemStack.isSameItemSameComponents(plain, stack)) continue;
            int n = Math.min(stack.getCount(), remaining);
            stack.shrink(n);
            remaining -= n;
            taken += n;
        }
        return taken;
    }

    ItemStack withdraw(Good good, List<ItemStack> bag) {
        var plain = good.stack(1);
        int capacity = 0;
        for (var slot : bag) {
            if (slot.isEmpty()) capacity += plain.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(plain, slot)) capacity += plain.getMaxStackSize() - slot.getCount();
        }
        return withdraw(good, capacity);
    }

    private ItemStack withdraw(Good good, int capacity) {
        int count = amounts.getOrDefault(good, 0);
        if (count == 0 || capacity <= 0) return ItemStack.EMPTY;
        var stack = good.stack(count);
        stack.setCount(Math.min(capacity, Math.min(count, stack.getMaxStackSize())));
        amounts.put(good, count - stack.getCount());
        return stack;
    }

    void release(ServerLevel level, BlockPos center) {
        for (Good good : Good.ALL) {
            while (amounts.getOrDefault(good, 0) > 0) {
                var drop = new ItemEntity(level, center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5,
                        withdraw(good, CAPACITY));
                drop.addTag(RETURNED_SUPPLIES);
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
        }
    }

    enum Recipe {
        ARTISAN(Good.INGOT, 1, Map.of(Good.IRON, 1), 5),
        MAID(Good.SANDWICH, 1, Map.of(Good.CATNIP, 1, Good.BREAD, 2), 0),
        SCHOLAR(Good.BOOK, 1, Map.of(Good.COFFEE, 1, Good.PAPER, 3), 0),
        TAILOR(Good.WOOL, 1, Map.of(Good.STRING, 4), 0),
        FISHER(Good.FISH, 2, Map.of(), 0),
        EXPLORER(Good.IRON, 1, Map.of(), 0);

        final Good result;
        final int count;
        final Map<Good, Integer> costs;
        final int energy;

        Recipe(Good result, int count, Map<Good, Integer> costs, int energy) {
            this.result = result;
            this.count = count;
            this.costs = costs;
            this.energy = energy;
        }

        static Recipe forJob(Profession job) {
            return switch (job) {
                case ARTISAN -> ARTISAN;
                case MAID -> MAID;
                case SCHOLAR -> SCHOLAR;
                case TAILOR -> TAILOR;
                case FISHER -> FISHER;
                case EXPLORER -> EXPLORER;
                default -> null;
            };
        }
    }

    boolean produce(Recipe recipe, float energy) {
        if (energy < recipe.energy || room(recipe.result) < recipe.count) return false;
        for (var cost : recipe.costs.entrySet()) {
            if (amounts.getOrDefault(cost.getKey(), 0) < cost.getValue()) return false;
        }
        recipe.costs.forEach((good, count) -> amounts.merge(good, -count, Integer::sum));
        amounts.merge(recipe.result, recipe.count, Integer::sum);
        return true;
    }
}

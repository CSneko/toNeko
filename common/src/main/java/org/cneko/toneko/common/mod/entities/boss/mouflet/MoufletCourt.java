package org.cneko.toneko.common.mod.entities.boss.mouflet;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.cneko.toneko.common.mod.items.ToNekoItems;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** One queen's audience records. Only the server decides what a button can do. */
public final class MoufletCourt {
    enum Stage {
        STRANGER("stranger", 3), BARGAIN("bargain", 1), GUEST("guest", 1), SWORN("sworn", 1);

        final String key;
        final int count;

        Stage(String key, int count) {
            this.key = key;
            this.count = count;
        }

        Item icon() {
            return switch (this) {
                case STRANGER, BARGAIN -> Items.COOKED_COD;
                case GUEST -> Items.AMETHYST_SHARD;
                case SWORN -> ToNekoItems.CONTRACT;
            };
        }
    }

    enum Choice {
        HAGGLE("haggle", Stage.STRANGER),
        TRIBUTE("tribute", Stage.STRANGER, Stage.BARGAIN),
        PLEDGE("pledge", Stage.GUEST),
        DUEL("duel", Stage.values());

        final String key;
        final List<Stage> allowed;

        Choice(String key, Stage... stages) {
            this.key = key;
            this.allowed = List.of(stages);
        }
    }

    private CompoundTag guests = new CompoundTag();

    static Component line(String key, Object... args) {
        return Component.translatable("boss.toneko.mouflet.court." + key, args);
    }

    Stage stage(UUID id) {
        String key = guests.getStringOr(id.toString(), "");
        for (Stage stage : Stage.values()) if (stage.key.equals(key)) return stage;
        return Stage.STRANGER;
    }

    void forget(UUID id) {
        guests.remove(id.toString());
    }

    void save(CompoundTag tag) {
        if (!guests.isEmpty()) tag.put("Court", guests.copy());
    }

    void load(CompoundTag tag) {
        guests = tag.getCompoundOrEmpty("Court").copy();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var id = argument("queen", integer());
        for (Choice choice : Choice.values()) {
            id.then(literal(choice.key).executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                if (player.level().getEntity(getInteger(ctx, "queen")) instanceof MoufletNekoBoss boss
                        && player.isAlive() && !player.isSpectator() && player.distanceToSqr(boss) <= 36
                        && player.hasLineOfSight(boss) && boss.acceptsVisitors()) {
                    return boss.court.choose(player, boss, choice);
                }
                player.sendSystemMessage(line("away"));
                return 0;
            }));
        }
        return literal("mouflet").then(id);
    }

    void open(ServerPlayer player, MoufletNekoBoss boss) {
        player.openDialog(Holder.direct(dialog(stage(player.getUUID()), boss.getId())));
    }

    static MultiActionDialog dialog(Stage stage, int id) {
        var data = new CommonDialogData(line("title"), Optional.empty(), true, false, DialogAction.CLOSE,
                List.of(new ItemBody(new ItemStackTemplate(stage.icon(), stage.count), Optional.empty(), true, true, 32, 32),
                        new PlainMessage(line(stage.key), 300)), List.of());
        List<ActionButton> buttons = new ArrayList<>();
        for (Choice choice : Choice.values()) {
            if (!choice.allowed.contains(stage)) continue;
            var click = new ClickEvent.RunCommand("/neko mouflet " + id + " " + choice.key);
            buttons.add(new ActionButton(new CommonButtonData(line(choice.key), 230),
                    Optional.of(new StaticAction(click))));
        }
        var exit = new ActionButton(new CommonButtonData(line("leave"), 150), Optional.empty());
        return new MultiActionDialog(data, buttons, Optional.of(exit), 1);
    }

    private int choose(ServerPlayer player, MoufletNekoBoss boss, Choice choice) {
        UUID id = player.getUUID();
        Stage current = stage(id);
        if (!choice.allowed.contains(current)) return 0;
        if (choice == Choice.DUEL) {
            boss.challenge(player, "insult");
            return 1;
        }
        if (!advance(id, choice, player.getInventory().getNonEquipmentItems(), player.isCreative())) {
            player.sendSystemMessage(line(choice == Choice.TRIBUTE ? "need_fish" : "need_gem", current.count));
            return 0;
        }
        boss.react(choice == Choice.HAGGLE ? MoufletNekoBoss.Performance.PUZZLED
                : MoufletNekoBoss.Performance.PROUD, 40);
        open(player, boss);
        return 1;
    }

    boolean advance(UUID id, Choice choice, Iterable<ItemStack> items, boolean creative) {
        Stage current = stage(id);
        if (choice == Choice.DUEL || !choice.allowed.contains(current)) return false;
        Stage next;
        if (choice == Choice.HAGGLE) {
            next = Stage.BARGAIN;
        } else {
            boolean fish = choice == Choice.TRIBUTE;
            Predicate<ItemStack> payment = fish
                    ? stack -> stack.is(Items.COOKED_COD) || stack.is(Items.COOKED_SALMON)
                    : stack -> stack.is(Items.AMETHYST_SHARD);
            if (!pay(items, payment, current.count, creative)) return false;
            next = fish ? Stage.GUEST : Stage.SWORN;
        }
        guests.putString(id.toString(), next.key);
        return true;
    }

    /** Count first, so a missing item never costs the player part of a tribute. */
    static boolean pay(Iterable<ItemStack> inventory, Predicate<ItemStack> matches, int count, boolean creative) {
        if (creative) return true;
        int available = 0;
        for (ItemStack stack : inventory) if (matches.test(stack)) available += stack.getCount();
        if (available < count) return false;
        for (ItemStack stack : inventory) {
            if (!matches.test(stack)) continue;
            int used = Math.min(count, stack.getCount());
            stack.shrink(used);
            count -= used;
            if (count == 0) break;
        }
        return true;
    }
}

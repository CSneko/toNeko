package org.cneko.toneko.common.mod.christmas;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.util.AIUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Give a readable keepsake immediately, even offline. Optional generated text goes on page two. */
public final class ChristmasCard {
    private ChristmasCard() {}

    static String clean(String reply) {
        if (reply == null || reply.length() > 512) return "";
        String text = reply.strip().replaceAll("\\s+", " ");
        if (text.isBlank() || text.codePointCount(0, text.length()) > 96 || text.indexOf('§') >= 0
                || text.contains("<") || text.contains("```") || text.contains("{")) return "";
        return text;
    }

    static ItemStack book(String author, String recipient, String style, String extra) {
        var pages = new ArrayList<Filterable<Component>>();
        var page = Component.empty()
                .append(Component.translatable("book.toneko.christmas.dear", recipient).withStyle(ChatFormatting.DARK_RED))
                .append("\n\n").append(Component.translatable("book.toneko.christmas." + style))
                .append("\n\n").append(Component.literal("— " + author).withStyle(ChatFormatting.DARK_GREEN));
        pages.add(Filterable.passThrough(page));
        if (!extra.isBlank()) pages.add(Filterable.passThrough(Component.literal(extra)));
        var stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("book.toneko.christmas.title", author));
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("Christmas"), author, 0, List.copyOf(pages), true));
        return stack;
    }

    static void write(ServerPlayer player, NekoEntity neko) {
        String author = neko.getName().getString(24);
        String recipient = player.getGameProfile().name();
        String style = neko.getMoeTags().contains("tsundere") ? "shy"
                : neko.hasOwner(player.getUUID()) ? "friend" : "guest";
        var card = book(author, recipient, style, "");
        var original = card.copy();
        ChristmasEvent.give(player, card);
        var server = player.level().getServer();
        var id = player.getUUID();
        String lang = player.clientInformation().language().toLowerCase(Locale.ROOT);
        if (!lang.matches("[a-z]{2,3}_[a-z]{2,4}")) lang = "en_us";
        // Only fixed scene details, known personality tags and locale leave the server.
        var traits = neko.getMoeTags().stream().filter(NekoEntity.MOE_TAGS::contains).limit(3).toList();
        String prompt = "Write one warm Christmas thank-you sentence in " + lang
                + " as a catgirl who received a Christmas cookie. Tone: " + style + ", " + traits
                + ". Plain text, under 90 characters, no names, actions or markup.";
        AIUtil.christmasGreeting(prompt).thenAccept(reply -> {
            String text = clean(reply);
            if (text.isEmpty()) return;
            server.execute(() -> {
                var online = server.getPlayerList().getPlayer(id);
                if (online == null) return;
                var inventory = online.getInventory();
                for (ItemStack candidate : inventory.getNonEquipmentItems()) {
                    if (!ItemStack.isSameItemSameComponents(candidate, original)) continue;
                    candidate.set(DataComponents.WRITTEN_BOOK_CONTENT,
                            book(author, recipient, style, text).get(DataComponents.WRITTEN_BOOK_CONTENT));
                    inventory.setChanged();
                    online.sendOverlayMessage(Component.translatable("message.toneko.holly.postscript"));
                    break;
                }
            });
        });
    }
}

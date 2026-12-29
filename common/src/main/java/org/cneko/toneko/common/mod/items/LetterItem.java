package org.cneko.toneko.common.mod.items;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.mail.MailRecord;
import org.cneko.toneko.common.mod.misc.ToNekoComponents;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Physical keepsake letter item storing MailRecord in a network-synchronized DataComponent.
 */
public class LetterItem extends Item {
    public static final String ID = "letter";

    /**
     * Client-side opener hook registered during client initialization so this class never references
     * client-only Screen classes on dedicated servers.
     */
    public static Consumer<MailRecord> CLIENT_OPEN_READER = null;

    public LetterItem(Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        MailRecord mail = stack.get(ToNekoComponents.LETTER_CONTENT);
        if (mail != null && level.isClientSide() && CLIENT_OPEN_READER != null) {
            CLIENT_OPEN_READER.accept(mail);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack,
                                @NotNull TooltipContext context,
                                @NotNull TooltipDisplay display,
                                @NotNull Consumer<Component> adder,
                                @NotNull TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, display, adder, tooltipFlag);
        MailRecord mail = stack.get(ToNekoComponents.LETTER_CONTENT);
        if (mail == null) {
            adder.accept(Component.translatable("item.toneko.letter.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        String scopeKey = mail.isGlobal() ? "mail.toneko.scope.global_short" : "mail.toneko.scope.local_short";
        adder.accept(Component.literal("[").withStyle(ChatFormatting.GRAY)
                .append(Component.translatable(scopeKey).withStyle(mail.isGlobal() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA))
                .append(Component.literal("] ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(mail.title()).withStyle(ChatFormatting.GOLD)));
        String sender = mail.senderName().isBlank()
                ? Component.translatable("mail.toneko.anonymous").getString()
                : mail.senderName();
        adder.accept(Component.translatable("mail.toneko.from", sender).withStyle(ChatFormatting.GRAY));
        if (mail.postmark() != null) {
            adder.accept(Component.translatable("mail.toneko.postmark_short",
                    mail.postmark().biomeShortName(), mail.postmark().day()).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}

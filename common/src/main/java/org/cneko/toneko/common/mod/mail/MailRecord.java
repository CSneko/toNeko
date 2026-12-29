package org.cneko.toneko.common.mod.mail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Unified mail record shared across SavedData, network payloads, and the letter item DataComponent.
 */
public record MailRecord(
        String id,
        String scope,
        String senderName,
        String senderHash,
        String title,
        String body,
        Postmark postmark,
        long sentAt,
        ItemStack gift,
        boolean giftClaimed,
        boolean read
) {
    public static final String SCOPE_LOCAL_TARGET = "local_target";
    public static final String SCOPE_LOCAL_RANDOM = "local_random";
    public static final String SCOPE_GLOBAL_RANDOM = "global_random";

    public static final int MAX_RECIPIENTS = 5;
    public static final int MAX_TITLE_LEN = 32;
    public static final int MAX_BODY_LEN = 500;
    public static final int MAX_SENDER_LEN = 24;

    public static final Codec<MailRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(MailRecord::id),
            Codec.STRING.optionalFieldOf("scope", SCOPE_LOCAL_RANDOM).forGetter(MailRecord::scope),
            Codec.STRING.optionalFieldOf("sender_name", "").forGetter(MailRecord::senderName),
            Codec.STRING.optionalFieldOf("sender_hash", "").forGetter(MailRecord::senderHash),
            Codec.STRING.optionalFieldOf("title", "").forGetter(MailRecord::title),
            Codec.STRING.optionalFieldOf("body", "").forGetter(MailRecord::body),
            Postmark.CODEC.optionalFieldOf("postmark", Postmark.UNKNOWN).forGetter(MailRecord::postmark),
            Codec.LONG.optionalFieldOf("sent_at", 0L).forGetter(MailRecord::sentAt),
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("gift", ItemStack.EMPTY).forGetter(MailRecord::gift),
            Codec.BOOL.optionalFieldOf("gift_claimed", false).forGetter(MailRecord::giftClaimed),
            Codec.BOOL.optionalFieldOf("read", false).forGetter(MailRecord::read)
    ).apply(i, MailRecord::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MailRecord> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public boolean isGlobal() {
        return SCOPE_GLOBAL_RANDOM.equals(scope);
    }

    public boolean hasUnclaimedGift() {
        return !isGlobal() && !giftClaimed && gift != null && !gift.isEmpty();
    }

    public MailRecord withRead(boolean newRead) {
        return new MailRecord(id, scope, senderName, senderHash, title, body, postmark, sentAt,
                safeGift(gift), giftClaimed, newRead);
    }

    public MailRecord withGiftClaimed() {
        return new MailRecord(id, scope, senderName, senderHash, title, body, postmark, sentAt,
                ItemStack.EMPTY, true, read);
    }

    public MailRecord withoutGift() {
        return new MailRecord(id, scope, senderName, senderHash, title, body, postmark, sentAt,
                ItemStack.EMPTY, true, read);
    }

    public MailRecord copySanitized() {
        ItemStack copyGift = isGlobal() ? ItemStack.EMPTY : safeGift(gift).copy();
        return new MailRecord(
                id,
                scope,
                senderName == null ? "" : senderName,
                senderHash == null ? "" : senderHash,
                title == null ? "" : title,
                body == null ? "" : body,
                postmark == null ? Postmark.UNKNOWN : postmark,
                sentAt,
                copyGift,
                isGlobal() || giftClaimed || copyGift.isEmpty(),
                read
        );
    }

    private static ItemStack safeGift(ItemStack stack) {
        return stack == null ? ItemStack.EMPTY : stack;
    }

    public static String cleanText(String input, int maxCodePoints, boolean allowNewlines) {
        if (input == null) return "";
        String stripped = input.replaceAll("§.", "");
        StringBuilder sb = new StringBuilder(stripped.length());
        int count = 0;
        for (int i = 0; i < stripped.length() && count < maxCodePoints; ) {
            int cp = stripped.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\r') continue;
            if (cp == '\n') {
                if (allowNewlines) {
                    sb.append('\n');
                    count++;
                } else {
                    sb.append(' ');
                    count++;
                }
                continue;
            }
            if (Character.isISOControl(cp)) continue;
            sb.appendCodePoint(cp);
            count++;
        }
        return sb.toString().strip();
    }
}

package org.cneko.toneko.common.mod.client.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.cneko.toneko.common.mod.mail.MailRecord;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Warm stationery letter reader screen, opened from either PostStationScreen or right-clicking a LetterItem.
 */
public class LetterReadScreen extends Screen {
    private static final int PAPER_OUTER = 0xFF8C5B46;
    private static final int PAPER_BORDER = 0xFFCBA685;
    private static final int PAPER_BG = 0xFFFBF3E4;
    private static final int INK_DARK = 0xFF3E2B22;
    private static final int INK_MUTED = 0xFF7B6052;
    private static final int SEAL_PINK = 0xFFD86B8C;
    private static final int BADGE_GLOBAL = 0xFF8C57B0;
    private static final int BADGE_LOCAL = 0xFF3F8499;

    private final MailRecord mail;
    @Nullable
    private final Screen parent;
    @Nullable
    private final Runnable onClaimGift;
    private int left, top;
    private int scrollOffset = 0;
    private int maxScroll = 0;

    private static final int W = 248;
    private static final int H = 228;

    public LetterReadScreen(MailRecord mail, @Nullable Screen parent, @Nullable Runnable onClaimGift) {
        super(Component.literal(mail.title()));
        this.mail = mail;
        this.parent = parent;
        this.onClaimGift = onClaimGift;
    }

    public static void open(MailRecord mail) {
        Minecraft.getInstance().setScreen(new LetterReadScreen(mail, null, null));
    }

    @Override
    protected void init() {
        super.init();
        left = (width - W) / 2;
        top = (height - H) / 2;

        if (mail.hasUnclaimedGift() && onClaimGift != null) {
            addRenderableWidget(Button.builder(
                    Component.translatable("mail.toneko.btn.claim_gift"),
                    b -> {
                        onClaimGift.run();
                        onClose();
                    }
            ).bounds(left + 20, top + H - 28, 98, 20).build());
            addRenderableWidget(Button.builder(
                    Component.translatable("gui.done"),
                    b -> onClose()
            ).bounds(left + W - 118, top + H - 28, 98, 20).build());
        } else {
            addRenderableWidget(Button.builder(
                    Component.translatable("gui.done"),
                    b -> onClose()
            ).bounds(left + (W - 100) / 2, top + H - 28, 100, 20).build());
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(scrollY) * 14));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Warm outer frame & stationery sheet
        g.fill(left - 2, top - 2, left + W + 2, top + H + 2, PAPER_OUTER);
        g.fill(left, top, left + W, top + H, PAPER_BORDER);
        g.fill(left + 3, top + 3, left + W - 3, top + H - 3, PAPER_BG);

        // Decorative wax stamp top-right
        g.fill(left + W - 28, top + 10, left + W - 12, top + 26, SEAL_PINK);
        g.fill(left + W - 26, top + 12, left + W - 14, top + 24, 0xFFE99BB3);

        // Scope badge
        Component badge = Component.translatable(mail.isGlobal()
                ? "mail.toneko.scope.global_short" : "mail.toneko.scope.local_short");
        int badgeColor = mail.isGlobal() ? BADGE_GLOBAL : BADGE_LOCAL;
        int bw = font.width(badge) + 8;
        g.fill(left + 14, top + 11, left + 14 + bw, top + 23, badgeColor);
        g.text(font, badge, left + 18, top + 13, 0xFFFFFFFF, false);

        // Title
        String safeTitle = font.plainSubstrByWidth(mail.title(), W - 56);
        g.text(font, safeTitle, left + 14, top + 29, INK_DARK, false);
        g.fill(left + 14, top + 41, left + W - 14, top + 42, PAPER_BORDER);

        // Wrapped body inside clip box
        int bodyTop = top + 48;
        int bodyBottom = top + H - (mail.hasUnclaimedGift() ? 66 : 56);
        int visibleH = bodyBottom - bodyTop;
        List<FormattedCharSequence> lines = font.split(Component.literal(mail.body()), W - 30);
        int totalH = lines.size() * 11;
        maxScroll = Math.max(0, totalH - visibleH);
        scrollOffset = Math.min(scrollOffset, maxScroll);

        g.enableScissor(left + 12, bodyTop, left + W - 12, bodyBottom);
        int y = bodyTop - scrollOffset;
        for (FormattedCharSequence line : lines) {
            if (y + 11 >= bodyTop && y <= bodyBottom) {
                g.text(font, line, left + 15, y, INK_DARK, false);
            }
            y += 11;
        }
        g.disableScissor();

        // Scroll indicator
        if (maxScroll > 0) {
            int trackH = visibleH;
            int thumbH = Math.max(12, trackH * visibleH / totalH);
            int thumbY = bodyTop + (trackH - thumbH) * scrollOffset / maxScroll;
            g.fill(left + W - 9, bodyTop, left + W - 6, bodyBottom, 0x448C5B46);
            g.fill(left + W - 9, thumbY, left + W - 6, thumbY + thumbH, SEAL_PINK);
        }

        // Footer divider, signature, and postmark
        int footY = top + H - 52;
        g.fill(left + 14, footY - 4, left + W - 14, footY - 3, PAPER_BORDER);
        String sender = mail.senderName().isBlank()
                ? Component.translatable("mail.toneko.anonymous").getString()
                : mail.senderName();
        g.text(font, font.plainSubstrByWidth(Component.translatable("mail.toneko.from", sender).getString(), W - 30),
                left + 14, footY, INK_DARK, false);
        if (mail.postmark() != null) {
            String pm = Component.translatable("mail.toneko.postmark",
                    mail.postmark().biomeShortName(),
                    Component.translatable("mail.toneko.weather." + mail.postmark().weather()).getString(),
                    mail.postmark().day()).getString();
            g.text(font, font.plainSubstrByWidth(pm, W - 30), left + 14, footY + 11, INK_MUTED, false);
        }

        if (mail.hasUnclaimedGift()) {
            g.item(mail.gift(), left + 14, footY - 22);
            g.text(font, Component.translatable("mail.toneko.gift_attached",
                            mail.gift().getHoverName(), mail.gift().getCount()),
                    left + 34, footY - 18, 0xFF9C4D1E, false);
        }

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

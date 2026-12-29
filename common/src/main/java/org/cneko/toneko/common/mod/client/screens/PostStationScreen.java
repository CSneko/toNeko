package org.cneko.toneko.common.mod.client.screens;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.mail.MailRecord;
import org.cneko.toneko.common.mod.packets.MailActionPayload;
import org.cneko.toneko.common.mod.packets.MailResultPayload;
import org.cneko.toneko.common.mod.packets.MailSendPayload;
import org.cneko.toneko.common.mod.packets.PostStationViewPayload;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Post Station UI with two tabs: Inbox and Compose.
 */
public final class PostStationScreen extends Screen {
    private static final int W = 324;
    private static final int H = 232;
    private static final int OUTER = 0xFF9C6652;
    private static final int BG = 0xFF2D242E;
    private static final int PANEL = 0xFF201A23;
    private static final int GOLD = 0xFFFFD18B;
    private static final int CREAM = 0xFFFFF3E2;
    private static final int MINT = 0xFF8BE6BD;
    private static final int PINK = 0xFFF39CB8;
    private static final int RED = 0xFFFF7A7A;
    private static final int MUTED = 0xFFA495A6;

    private enum Tab { INBOX, COMPOSE }

    private PostStationViewPayload view;
    private Tab tab = Tab.INBOX;
    private int left, top;

    // Inbox state
    private int selectedMailIndex = 0;
    private int inboxScroll = 0;

    // Compose state (preserved across refresh updates)
    private String scope = MailRecord.SCOPE_LOCAL_RANDOM;
    private int maxRecipients = 1;
    private final Set<UUID> selectedTargets = new LinkedHashSet<>();
    private boolean anonymous = false;
    private String draftTitle = "";
    private String draftBody = "";
    private int giftSlot = -1; // inventory slot index, -1 = none
    private EditBox titleBox;
    private MultiLineEditBox bodyBox;
    private int playerPage = 0;

    // Feedback bar
    private Component statusMessage = Component.empty();
    private boolean statusOk = true;
    private int statusTimer = 0;

    private PostStationScreen(PostStationViewPayload view) {
        super(Component.translatable("mail.toneko.screen.title"));
        this.view = view;
        if (!view.globalEnabled() && MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope)) {
            scope = MailRecord.SCOPE_LOCAL_RANDOM;
        }
    }

    public static void receiveView(PostStationViewPayload view) {
        Minecraft mc = Minecraft.getInstance();
        if (view.open()) {
            mc.setScreen(new PostStationScreen(view));
        } else if (mc.screen instanceof PostStationScreen screen) {
            screen.view = view;
            if (screen.selectedMailIndex >= view.inbox().size()) {
                screen.selectedMailIndex = Math.max(0, view.inbox().size() - 1);
            }
            if (!view.globalEnabled() && MailRecord.SCOPE_GLOBAL_RANDOM.equals(screen.scope)) {
                screen.scope = MailRecord.SCOPE_LOCAL_RANDOM;
            }
            screen.rebuildWidgets();
        }
    }

    public static void receiveResult(MailResultPayload result) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PostStationScreen screen) {
            screen.statusOk = result.success();
            screen.statusMessage = Component.translatable(result.messageKey());
            screen.statusTimer = 140;
            if (result.success() && result.code().startsWith("sent_")) {
                screen.draftTitle = "";
                screen.draftBody = "";
                screen.giftSlot = -1;
                screen.selectedTargets.clear();
                screen.rebuildWidgets();
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        left = (width - W) / 2;
        top = (height - H) / 2;
        int unread = countUnread();

        // Top tabs
        Button inboxBtn = addRenderableWidget(Button.builder(
                Component.translatable("mail.toneko.tab.inbox", unread),
                b -> { tab = Tab.INBOX; rebuildWidgets(); }
        ).bounds(left + 10, top + 20, 88, 18).build());
        inboxBtn.active = tab != Tab.INBOX;

        Button composeBtn = addRenderableWidget(Button.builder(
                Component.translatable("mail.toneko.tab.compose"),
                b -> { tab = Tab.COMPOSE; rebuildWidgets(); }
        ).bounds(left + 102, top + 20, 74, 18).build());
        composeBtn.active = tab != Tab.COMPOSE;

        addRenderableWidget(Button.builder(
                Component.translatable("mail.toneko.btn.refresh"),
                b -> sendAction("refresh", "")
        ).bounds(left + W - 64, top + 20, 54, 18).build());

        if (tab == Tab.INBOX) {
            initInbox();
        } else {
            initCompose();
        }
    }

    private void initInbox() {
        List<MailRecord> inbox = view.inbox();
        int visible = 6;
        inboxScroll = Math.max(0, Math.min(inboxScroll, Math.max(0, inbox.size() - visible)));

        for (int i = 0; i < visible; i++) {
            int idx = inboxScroll + i;
            if (idx >= inbox.size()) break;
            MailRecord mail = inbox.get(idx);
            String marker = mail.read() ? "" : "● ";
            String label = font.plainSubstrByWidth(marker + mail.title(), 114);
            Button rowBtn = addRenderableWidget(Button.builder(Component.literal(label), b -> {
                selectedMailIndex = idx;
                if (!mail.read()) sendAction("mark_read", mail.id());
                rebuildWidgets();
            }).bounds(left + 10, top + 46 + i * 24, 124, 21).build());
            rowBtn.active = idx != selectedMailIndex;
        }

        if (inbox.size() > visible) {
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> {
                inboxScroll = Math.max(0, inboxScroll - 1);
                rebuildWidgets();
            }).bounds(left + 10, top + 194, 58, 16).build()).active = inboxScroll > 0;
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> {
                inboxScroll = Math.min(inbox.size() - visible, inboxScroll + 1);
                rebuildWidgets();
            }).bounds(left + 76, top + 194, 58, 16).build()).active = inboxScroll + visible < inbox.size();
        }

        if (!inbox.isEmpty()) {
            MailRecord selected = inbox.get(Math.min(selectedMailIndex, inbox.size() - 1));
            int rx = left + 146;
            addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.read"), b -> {
                if (!selected.read()) sendAction("mark_read", selected.id());
                Minecraft.getInstance().setScreen(new LetterReadScreen(
                        selected, this,
                        selected.hasUnclaimedGift() ? () -> sendAction("claim_gift", selected.id()) : null
                ));
            }).bounds(rx, top + 146, 80, 18).build());

            Button takeBtn = addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.take"), b ->
                    sendAction("take_item", selected.id())
            ).bounds(rx + 84, top + 146, 82, 18).build());
            takeBtn.active = true;

            Button giftBtn = addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.claim_gift"), b ->
                    sendAction("claim_gift", selected.id())
            ).bounds(rx, top + 168, 80, 18).build());
            giftBtn.active = selected.hasUnclaimedGift();

            addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.delete"), b ->
                    sendAction("delete", selected.id())
            ).bounds(rx + 84, top + 168, 82, 18).build());

            Button muteBtn = addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.mute"), b ->
                    sendAction("mute_sender", selected.id())
            ).bounds(rx, top + 190, 166, 18).build());
            muteBtn.active = !selected.senderHash().isEmpty();
        }
    }

    private void initCompose() {
        // Scope switcher
        addRenderableWidget(Button.builder(Component.translatable("mail.toneko.scope.local_target"), b -> {
            scope = MailRecord.SCOPE_LOCAL_TARGET;
            rebuildWidgets();
        }).bounds(left + 10, top + 44, 72, 18).build()).active = !MailRecord.SCOPE_LOCAL_TARGET.equals(scope);

        addRenderableWidget(Button.builder(Component.translatable("mail.toneko.scope.local_random"), b -> {
            scope = MailRecord.SCOPE_LOCAL_RANDOM;
            rebuildWidgets();
        }).bounds(left + 86, top + 44, 72, 18).build()).active = !MailRecord.SCOPE_LOCAL_RANDOM.equals(scope);

        Button globalBtn = addRenderableWidget(Button.builder(Component.translatable("mail.toneko.scope.global_random"), b -> {
            scope = MailRecord.SCOPE_GLOBAL_RANDOM;
            giftSlot = -1;
            rebuildWidgets();
        }).bounds(left + 162, top + 44, 76, 18).build());
        globalBtn.active = view.globalEnabled() && !MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope);

        // Anonymous toggle
        addRenderableWidget(Button.builder(
                Component.translatable(anonymous ? "mail.toneko.anonymous_on" : "mail.toneko.anonymous_off"),
                b -> { anonymous = !anonymous; rebuildWidgets(); }
        ).bounds(left + 244, top + 44, 70, 18).build());

        // Recipients area
        if (MailRecord.SCOPE_LOCAL_TARGET.equals(scope)) {
            List<PostStationViewPayload.PlayerEntry> players = view.knownPlayers();
            int perPage = 3;
            int totalPages = Math.max(1, (players.size() + perPage - 1) / perPage);
            playerPage = Math.max(0, Math.min(playerPage, totalPages - 1));
            for (int i = 0; i < perPage; i++) {
                int idx = playerPage * perPage + i;
                if (idx >= players.size()) break;
                PostStationViewPayload.PlayerEntry p = players.get(idx);
                boolean picked = selectedTargets.contains(p.uuid());
                String label = (picked ? "✓ " : "") + font.plainSubstrByWidth(p.name(), 68);
                addRenderableWidget(Button.builder(Component.literal(label), b -> {
                    if (selectedTargets.contains(p.uuid())) {
                        selectedTargets.remove(p.uuid());
                    } else if (selectedTargets.size() < MailRecord.MAX_RECIPIENTS) {
                        selectedTargets.add(p.uuid());
                    }
                    rebuildWidgets();
                }).bounds(left + 10 + i * 86, top + 66, 82, 18).build());
            }
            if (totalPages > 1) {
                addRenderableWidget(Button.builder(Component.literal("<"), b -> {
                    playerPage = (playerPage - 1 + totalPages) % totalPages;
                    rebuildWidgets();
                }).bounds(left + 272, top + 66, 20, 18).build());
                addRenderableWidget(Button.builder(Component.literal(">"), b -> {
                    playerPage = (playerPage + 1) % totalPages;
                    rebuildWidgets();
                }).bounds(left + 294, top + 66, 20, 18).build());
            }
        } else {
            for (int n = 1; n <= MailRecord.MAX_RECIPIENTS; n++) {
                final int count = n;
                Button numBtn = addRenderableWidget(Button.builder(Component.literal(String.valueOf(count)), b -> {
                    maxRecipients = count;
                    rebuildWidgets();
                }).bounds(left + 106 + (n - 1) * 26, top + 66, 22, 18).build());
                numBtn.active = maxRecipients != count;
            }
        }

        // Title EditBox
        titleBox = new EditBox(font, left + 10, top + 90, W - 20, 18, Component.translatable("mail.toneko.field.title"));
        titleBox.setMaxLength(MailRecord.MAX_TITLE_LEN);
        titleBox.setHint(Component.translatable("mail.toneko.hint.title"));
        titleBox.setValue(draftTitle);
        titleBox.setResponder(v -> draftTitle = v);
        addRenderableWidget(titleBox);

        // Body MultiLineEditBox
        bodyBox = MultiLineEditBox.builder().setX(left + 10).setY(top + 114).build(
                font, W - 20, 62, Component.translatable("mail.toneko.field.body"));
        bodyBox.setCharacterLimit(MailRecord.MAX_BODY_LEN);
        bodyBox.setValue(draftBody);
        bodyBox.setValueListener(v -> draftBody = v);
        addRenderableWidget(bodyBox);

        // Local gift slot cycler
        if (!MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope)) {
            addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.pick_gift"), b -> {
                cycleGiftSlot();
                rebuildWidgets();
            }).bounds(left + 10, top + 182, 86, 18).build());

            if (giftSlot >= 0) {
                addRenderableWidget(Button.builder(Component.translatable("mail.toneko.btn.clear_gift"), b -> {
                    giftSlot = -1;
                    rebuildWidgets();
                }).bounds(left + 100, top + 182, 48, 18).build());
            }
        }

        // Send button
        boolean canPaper = view.isCreative() || view.hasPaper();
        Button sendBtn = addRenderableWidget(Button.builder(
                Component.translatable("mail.toneko.btn.send"),
                b -> submitSend()
        ).bounds(left + W - 78, top + 182, 68, 18).build());
        sendBtn.active = canPaper;
    }

    private void cycleGiftSlot() {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        Inventory inv = player.getInventory();
        int size = inv.getContainerSize();
        int start = giftSlot < 0 ? 0 : giftSlot + 1;
        for (int offset = 0; offset < size; offset++) {
            int idx = (start + offset) % size;
            ItemStack s = inv.getItem(idx);
            if (!s.isEmpty() && !s.is(ToNekoItems.LETTER)) {
                giftSlot = idx;
                return;
            }
        }
        giftSlot = -1;
    }

    private void submitSend() {
        if (draftTitle.isBlank() || draftBody.isBlank()) {
            statusOk = false;
            statusMessage = Component.translatable("mail.toneko.error.empty_text");
            statusTimer = 100;
            return;
        }
        if (MailRecord.SCOPE_LOCAL_TARGET.equals(scope) && selectedTargets.isEmpty()) {
            statusOk = false;
            statusMessage = Component.translatable("mail.toneko.error.no_targets");
            statusTimer = 100;
            return;
        }
        int recipients = MailRecord.SCOPE_LOCAL_TARGET.equals(scope) ? selectedTargets.size() : maxRecipients;
        ClientPlayNetworking.send(new MailSendPayload(
                view.stationPos(),
                scope,
                new ArrayList<>(selectedTargets),
                recipients,
                anonymous,
                draftTitle,
                draftBody,
                MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope) ? -1 : giftSlot
        ));
    }

    private void sendAction(String action, String mailId) {
        ClientPlayNetworking.send(new MailActionPayload(view.stationPos(), action, mailId));
    }

    private int countUnread() {
        int c = 0;
        for (MailRecord m : view.inbox()) if (!m.read()) c++;
        return c;
    }

    @Override
    public void tick() {
        super.tick();
        if (statusTimer > 0) statusTimer--;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, OUTER);
        g.fill(left, top, left + W, top + H, BG);
        g.fill(left + 6, top + 41, left + W - 6, top + H - 22, PANEL);

        // Header
        g.text(font, title, left + 12, top + 7, GOLD, false);
        String paperHint = view.isCreative()
                ? Component.translatable("mail.toneko.paper_creative").getString()
                : Component.translatable(view.hasPaper() ? "mail.toneko.paper_ok" : "mail.toneko.paper_missing").getString();
        g.text(font, paperHint, left + W - font.width(paperHint) - 10, top + 7,
                (view.isCreative() || view.hasPaper()) ? MINT : RED, false);

        if (tab == Tab.INBOX) {
            drawInbox(g);
        } else {
            drawCompose(g);
        }

        // Bottom feedback / hint line
        if (statusTimer > 0 && !statusMessage.getString().isEmpty()) {
            g.centeredText(font, font.plainSubstrByWidth(statusMessage.getString(), W - 20),
                    left + W / 2, top + H - 14, statusOk ? MINT : RED);
        } else {
            g.centeredText(font, Component.translatable("mail.toneko.footer_hint"),
                    left + W / 2, top + H - 14, MUTED);
        }

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void drawInbox(GuiGraphicsExtractor g) {
        if (view.inbox().isEmpty()) {
            g.centeredText(font, Component.translatable("mail.toneko.inbox.empty"),
                    left + W / 2, top + 110, MUTED);
            return;
        }
        MailRecord m = view.inbox().get(Math.min(selectedMailIndex, view.inbox().size() - 1));
        int rx = left + 146;
        g.text(font, font.plainSubstrByWidth(m.title(), 166), rx, top + 48, GOLD, false);
        Component scopeText = Component.translatable(m.isGlobal()
                ? "mail.toneko.scope.global_short" : "mail.toneko.scope.local_short");
        String sender = m.senderName().isBlank()
                ? Component.translatable("mail.toneko.anonymous").getString()
                : m.senderName();
        g.text(font, scopeText.getString() + " · " + font.plainSubstrByWidth(sender, 110),
                rx, top + 62, m.isGlobal() ? PINK : MINT, false);
        if (m.postmark() != null) {
            String pm = Component.translatable("mail.toneko.postmark_short",
                    m.postmark().biomeShortName(), m.postmark().day()).getString();
            g.text(font, font.plainSubstrByWidth(pm, 166), rx, top + 74, MUTED, false);
        }
        // Short preview
        String preview = m.body().replace('\n', ' ');
        var lines = font.split(Component.literal(preview), 164);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            g.text(font, lines.get(i), rx, top + 90 + i * 11, CREAM, false);
        }
        if (m.hasUnclaimedGift()) {
            g.item(m.gift(), rx, top + 125);
            g.text(font, font.plainSubstrByWidth(
                    Component.translatable("mail.toneko.gift_attached", m.gift().getHoverName(), m.gift().getCount()).getString(),
                    144), rx + 20, top + 129, GOLD, false);
        }
    }

    private void drawCompose(GuiGraphicsExtractor g) {
        if (MailRecord.SCOPE_LOCAL_TARGET.equals(scope)) {
            if (view.knownPlayers().isEmpty()) {
                g.text(font, Component.translatable("mail.toneko.no_other_players"), left + 12, top + 71, MUTED, false);
            }
        } else {
            g.text(font, Component.translatable("mail.toneko.field.recipients"), left + 12, top + 71, CREAM, false);
            g.text(font, Component.literal(maxRecipients + "/5"), left + 242, top + 71, GOLD, false);
        }

        // Body character counter
        int len = draftBody.codePointCount(0, draftBody.length());
        String cnt = len + "/" + MailRecord.MAX_BODY_LEN;
        g.text(font, cnt, left + W - font.width(cnt) - 12, top + 166, MUTED, false);

        if (MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope)) {
            g.text(font, Component.translatable("mail.toneko.global_text_only"),
                    left + 12, top + 187, MUTED, false);
        } else if (giftSlot >= 0) {
            var player = Minecraft.getInstance().player;
            if (player != null && giftSlot < player.getInventory().getContainerSize()) {
                ItemStack st = player.getInventory().getItem(giftSlot);
                if (!st.isEmpty()) {
                    g.item(st, left + 154, top + 183);
                    g.text(font, font.plainSubstrByWidth("×" + st.getCount(), 70),
                            left + 172, top + 187, GOLD, false);
                }
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

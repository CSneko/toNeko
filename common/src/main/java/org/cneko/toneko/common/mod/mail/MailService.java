package org.cneko.toneko.common.mod.mail;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.cneko.toneko.common.mod.blocks.ToNekoBlocks;
import org.cneko.toneko.common.mod.entities.CourierNekoEntity;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.misc.ToNekoComponents;
import org.cneko.toneko.common.mod.packets.MailActionPayload;
import org.cneko.toneko.common.mod.packets.MailResultPayload;
import org.cneko.toneko.common.mod.packets.MailSendPayload;
import org.cneko.toneko.common.mod.packets.PostStationViewPayload;
import org.cneko.toneko.common.util.ConfigUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates local/global mail delivery, paper & gift validation, and post station UI sync.
 */
public final class MailService {
    private static final double INTERACT_RANGE_SQ = 12.0 * 12.0;
    private static final Map<UUID, Long> LAST_GLOBAL_PULL_MS = new ConcurrentHashMap<>();
    private static final Set<UUID> IN_FLIGHT_SEND = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> IN_FLIGHT_PULL = ConcurrentHashMap.newKeySet();
    private static final Random RANDOM = new Random();
    private static int tickCounter = 0;

    private MailService() {}

    public static void onPlayerJoin(ServerPlayer player) {
        if (!ConfigUtil.isMailEnabled()) return;
        MailSavedData data = MailSavedData.get(player.level());
        data.registerPlayer(player.getUUID(), player.getGameProfile().name());
        int pulled = data.tryPullLocalRandomForPlayer(player.getUUID());
        if (pulled > 0) {
            player.sendSystemMessage(Component.translatable("mail.toneko.notify.new_arrived", pulled));
        }
    }

    public static void tickServer(MinecraftServer server) {
        if (!ConfigUtil.isMailEnabled() || !ConfigUtil.isMailGlobalEnabled()) return;
        if (++tickCounter < 200) return; // every 10s
        tickCounter = 0;

        long now = System.currentTimeMillis();
        long intervalMs = ConfigUtil.getMailGlobalPullIntervalMinutes() * 60_000L;
        double chance = ConfigUtil.getMailGlobalPullChance();
        boolean crossLang = ConfigUtil.isMailCrossLanguage();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            long last = LAST_GLOBAL_PULL_MS.getOrDefault(id, 0L);
            if (now - last < intervalMs) continue;
            if (IN_FLIGHT_PULL.contains(id)) continue;

            LAST_GLOBAL_PULL_MS.put(id, now);
            if (RANDOM.nextDouble() >= chance) continue;

            MailSavedData data = MailSavedData.get(player.level());
            Set<String> muted = data.getMutedSenders(id);
            String lang = normalizeLang(player.clientInformation().language());

            IN_FLIGHT_PULL.add(id);
            MailGlobalClient.pullGlobal(id, lang, crossLang, muted).whenComplete((result, err) -> {
                IN_FLIGHT_PULL.remove(id);
                if (err != null || result == null || !result.ok() || result.letter() == null) return;
                server.execute(() -> {
                    MailSavedData ledger = MailSavedData.get(server.overworld());
                    if (ledger.isMuted(id, result.letter().senderHash())) return;
                    ledger.addToInbox(id, result.letter());
                    ServerPlayer online = server.getPlayerList().getPlayer(id);
                    if (online != null) {
                        online.sendSystemMessage(Component.translatable("mail.toneko.notify.global_arrived"));
                    }
                });
            });
        }
    }

    public static void openPostStation(ServerPlayer player, BlockPos stationPos, Optional<CourierNekoEntity> courier) {
        if (!ConfigUtil.isMailEnabled()) {
            player.sendOverlayMessage(Component.translatable("mail.toneko.disabled"));
            return;
        }
        MailSavedData data = MailSavedData.get(player.level());
        data.registerPlayer(player.getUUID(), player.getGameProfile().name());
        data.tryPullLocalRandomForPlayer(player.getUUID());
        sendView(player, stationPos, courier.map(CourierNekoEntity::getId), true);
    }

    public static void sendView(ServerPlayer player, BlockPos stationPos, Optional<Integer> courierId, boolean open) {
        MailSavedData data = MailSavedData.get(player.level());
        List<PostStationViewPayload.PlayerEntry> players = new ArrayList<>();
        for (Map.Entry<UUID, String> e : data.getKnownPlayers().entrySet()) {
            if (!e.getKey().equals(player.getUUID())) {
                players.add(new PostStationViewPayload.PlayerEntry(e.getKey(), e.getValue()));
            }
        }
        players.sort(Comparator.comparing(PostStationViewPayload.PlayerEntry::name, String.CASE_INSENSITIVE_ORDER));

        PostStationViewPayload view = new PostStationViewPayload(
                stationPos,
                courierId,
                data.getInbox(player.getUUID()),
                players,
                ConfigUtil.isMailGlobalEnabled(),
                hasPaper(player),
                player.isCreative(),
                open
        );
        ServerPlayNetworking.send(player, view);
    }

    public static void handleSend(ServerPlayer player, MailSendPayload payload) {
        if (!ConfigUtil.isMailEnabled()) {
            reply(player, false, "disabled", "mail.toneko.disabled");
            return;
        }
        if (!isNearStationOrCourier(player, payload.stationPos())) {
            reply(player, false, "too_far", "mail.toneko.error.too_far");
            return;
        }

        String scope = payload.scope();
        if (!MailRecord.SCOPE_LOCAL_TARGET.equals(scope)
                && !MailRecord.SCOPE_LOCAL_RANDOM.equals(scope)
                && !MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope)) {
            reply(player, false, "invalid_scope", "mail.toneko.error.invalid_input");
            return;
        }

        String title = MailRecord.cleanText(payload.title(), MailRecord.MAX_TITLE_LEN, false);
        String body = MailRecord.cleanText(payload.body(), MailRecord.MAX_BODY_LEN, true);
        if (title.isEmpty() || body.isEmpty()) {
            reply(player, false, "empty_text", "mail.toneko.error.empty_text");
            return;
        }

        int maxRecipients = Math.max(1, Math.min(MailRecord.MAX_RECIPIENTS, payload.maxRecipients()));
        if (!player.isCreative() && !hasPaper(player)) {
            reply(player, false, "need_paper", "mail.toneko.error.need_paper");
            return;
        }

        String senderName = payload.anonymous() ? "" : player.getGameProfile().name();
        Postmark postmark = Postmark.capture(player);
        long nowSec = System.currentTimeMillis() / 1000L;

        if (MailRecord.SCOPE_GLOBAL_RANDOM.equals(scope)) {
            if (!ConfigUtil.isMailGlobalEnabled()) {
                reply(player, false, "global_disabled", "mail.toneko.error.global_disabled");
                return;
            }
            if (payload.giftSlot() >= 0) {
                reply(player, false, "no_global_gift", "mail.toneko.error.no_global_gift");
                return;
            }
            if (!IN_FLIGHT_SEND.add(player.getUUID())) {
                reply(player, false, "busy", "mail.toneko.error.busy");
                return;
            }
            String lang = normalizeLang(player.clientInformation().language());
            MinecraftServer server = player.level().getServer();
            UUID senderId = player.getUUID();
            BlockPos stationPos = payload.stationPos();

            MailGlobalClient.sendGlobal(senderId, player.getGameProfile().name(), payload.anonymous(),
                    title, body, lang, maxRecipients, postmark).whenComplete((res, err) -> {
                IN_FLIGHT_SEND.remove(senderId);
                server.execute(() -> {
                    ServerPlayer online = server.getPlayerList().getPlayer(senderId);
                    if (online == null) return;
                    if (err != null || res == null || !res.ok()) {
                        String code = res != null ? res.code() : "network_error";
                        String key = switch (code) {
                            case "moderation_rejected" -> "mail.toneko.error.moderation_rejected";
                            case "rate_limited" -> "mail.toneko.error.rate_limited";
                            case "duplicate_content" -> "mail.toneko.error.duplicate_content";
                            case "invalid_input" -> "mail.toneko.error.invalid_input";
                            default -> "mail.toneko.error.network";
                        };
                        reply(online, false, code, key);
                        return;
                    }
                    if (!online.isCreative()) {
                        if (!consumePaper(online)) {
                            // Extremely unlikely race if player dropped paper mid-request
                            reply(online, true, "sent_global", "mail.toneko.sent.global");
                            sendView(online, stationPos, Optional.empty(), false);
                            return;
                        }
                    }
                    waveNearbyCourier(online, stationPos);
                    reply(online, true, "sent_global", "mail.toneko.sent.global");
                    sendView(online, stationPos, Optional.empty(), false);
                });
            });
            return;
        }

        // Local send (target or random)
        MailSavedData data = MailSavedData.get(player.level());
        int recipientCount;
        List<UUID> targets = List.of();
        if (MailRecord.SCOPE_LOCAL_TARGET.equals(scope)) {
            targets = payload.targetUuids().stream()
                    .distinct()
                    .filter(id -> !id.equals(player.getUUID()))
                    .filter(id -> data.getKnownPlayers().containsKey(id))
                    .limit(MailRecord.MAX_RECIPIENTS)
                    .toList();
            if (targets.isEmpty()) {
                reply(player, false, "no_targets", "mail.toneko.error.no_targets");
                return;
            }
            recipientCount = targets.size();
        } else {
            recipientCount = maxRecipients;
        }

        // Validate gift BEFORE consuming paper or items (strict anti-duplication)
        ItemStack giftPerRecipient = ItemStack.EMPTY;
        int giftSlot = payload.giftSlot();
        if (giftSlot >= 0) {
            Inventory inv = player.getInventory();
            if (giftSlot >= inv.getContainerSize()) {
                reply(player, false, "invalid_gift", "mail.toneko.error.invalid_gift");
                return;
            }
            ItemStack slotStack = inv.getItem(giftSlot);
            if (slotStack.isEmpty() || slotStack.is(ToNekoItems.LETTER)) {
                reply(player, false, "invalid_gift", "mail.toneko.error.invalid_gift");
                return;
            }
            if (recipientCount == 1) {
                if (slotStack.is(Items.PAPER) && !player.isCreative() && slotStack.getCount() < 2) {
                    // Need 1 paper for the letter itself + gift
                    reply(player, false, "need_paper", "mail.toneko.error.need_paper");
                    return;
                }
                giftPerRecipient = slotStack.copy();
            } else {
                int needed = recipientCount;
                if (slotStack.getCount() < needed) {
                    reply(player, false, "gift_not_enough", "mail.toneko.error.gift_not_enough");
                    return;
                }
                if (slotStack.is(Items.PAPER) && !player.isCreative() && slotStack.getCount() < needed + 1) {
                    reply(player, false, "need_paper", "mail.toneko.error.need_paper");
                    return;
                }
                giftPerRecipient = slotStack.copyWithCount(1);
            }
        }

        // Consume gift and paper atomically on the server thread
        if (giftSlot >= 0) {
            ItemStack slotStack = player.getInventory().getItem(giftSlot);
            if (recipientCount == 1) {
                if (slotStack.is(Items.PAPER) && !player.isCreative()) {
                    // Keep 1 paper to be consumed by letter below; send the rest
                    int sendCount = slotStack.getCount() - 1;
                    if (sendCount <= 0) {
                        reply(player, false, "need_paper", "mail.toneko.error.need_paper");
                        return;
                    }
                    giftPerRecipient = slotStack.copyWithCount(sendCount);
                    slotStack.shrink(sendCount);
                } else {
                    player.getInventory().setItem(giftSlot, ItemStack.EMPTY);
                }
            } else {
                slotStack.shrink(recipientCount);
            }
            player.getInventory().setChanged();
        }
        if (!player.isCreative()) {
            consumePaper(player);
        }

        if (MailRecord.SCOPE_LOCAL_TARGET.equals(scope)) {
            data.deliverLocalTarget(player.getUUID(), senderName, targets, title, body, postmark, nowSec, giftPerRecipient);
            for (UUID targetId : targets) {
                ServerPlayer target = player.level().getServer().getPlayerList().getPlayer(targetId);
                if (target != null && !data.isMuted(targetId, MailSavedData.hashSender(player.getUUID()))) {
                    target.sendSystemMessage(Component.translatable("mail.toneko.notify.new_arrived", 1));
                }
            }
        } else {
            data.deliverLocalRandom(player.getUUID(), senderName, recipientCount, title, body, postmark, nowSec, giftPerRecipient, RANDOM);
            for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
                if (!online.getUUID().equals(player.getUUID())) {
                    // Only notify players who actually received a new mail
                    List<MailRecord> box = data.getInbox(online.getUUID());
                    if (!box.isEmpty() && box.get(0).sentAt() == nowSec && !box.get(0).read()) {
                        online.sendSystemMessage(Component.translatable("mail.toneko.notify.new_arrived", 1));
                    }
                }
            }
        }

        waveNearbyCourier(player, payload.stationPos());
        reply(player, true, "sent_local", "mail.toneko.sent.local");
        sendView(player, payload.stationPos(), Optional.empty(), false);
    }

    public static void handleAction(ServerPlayer player, MailActionPayload payload) {
        MailSavedData data = MailSavedData.get(player.level());
        UUID id = player.getUUID();
        String action = payload.action();
        String mailId = payload.mailId();

        switch (action) {
            case "mark_read" -> data.markRead(id, mailId);
            case "claim_gift" -> {
                Optional<ItemStack> gift = data.claimGift(id, mailId);
                if (gift.isPresent()) {
                    giveOrDrop(player, gift.get());
                    reply(player, true, "gift_claimed", "mail.toneko.gift_claimed");
                }
            }
            case "take_item" -> {
                Optional<MailRecord> opt = data.removeMail(id, mailId);
                if (opt.isPresent()) {
                    MailRecord record = opt.get();
                    if (record.hasUnclaimedGift()) {
                        giveOrDrop(player, record.gift().copy());
                    }
                    ItemStack letter = new ItemStack(ToNekoItems.LETTER);
                    letter.set(ToNekoComponents.LETTER_CONTENT, record.withoutGift().withRead(true));
                    giveOrDrop(player, letter);
                    reply(player, true, "taken", "mail.toneko.taken");
                }
            }
            case "delete" -> {
                Optional<MailRecord> opt = data.findMail(id, mailId);
                if (opt.isPresent()) {
                    if (opt.get().hasUnclaimedGift()) {
                        giveOrDrop(player, opt.get().gift().copy());
                    }
                    data.removeMail(id, mailId);
                    reply(player, true, "deleted", "mail.toneko.deleted");
                }
            }
            case "mute_sender" -> {
                Optional<MailRecord> opt = data.findMail(id, mailId);
                if (opt.isPresent() && data.muteSender(id, opt.get().senderHash())) {
                    reply(player, true, "muted", "mail.toneko.muted");
                }
            }
            case "refresh" -> data.tryPullLocalRandomForPlayer(id);
            default -> {}
        }
        sendView(player, payload.stationPos(), Optional.empty(), false);
    }

    public static boolean hasPaper(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.PAPER) && !s.isEmpty()) return true;
        }
        return false;
    }

    public static boolean consumePaper(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.PAPER) && !s.isEmpty()) {
                s.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    private static boolean isNearStationOrCourier(ServerPlayer player, BlockPos pos) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= INTERACT_RANGE_SQ) {
            if (player.level().getBlockState(pos).is(ToNekoBlocks.POST_STATION)) return true;
        }
        AABB box = player.getBoundingBox().inflate(10.0);
        return !player.level().getEntitiesOfClass(CourierNekoEntity.class, box).isEmpty();
    }

    private static void waveNearbyCourier(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level();
        AABB box = new AABB(pos).inflate(10.0);
        List<CourierNekoEntity> couriers = level.getEntitiesOfClass(CourierNekoEntity.class, box);
        if (!couriers.isEmpty()) {
            couriers.get(0).playExpressAnim("wave");
        }
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static void reply(ServerPlayer player, boolean ok, String code, String messageKey) {
        ServerPlayNetworking.send(player, new MailResultPayload(ok, code, messageKey));
    }

    public static String normalizeLang(String lang) {
        if (lang == null || lang.isBlank()) return "en_us";
        String lower = lang.toLowerCase(Locale.ROOT);
        if (lower.startsWith("zh")) return "zh_cn";
        if (lower.startsWith("ja")) return "ja_jp";
        if (lower.startsWith("ko")) return "ko_kr";
        return "en_us";
    }
}

package org.cneko.toneko.common.mod.mail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.cneko.toneko.common.mod.util.ResourceLocationUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld-scoped persistent mail ledger.
 * Completed local archive entries are intentionally retained (status = "completed") instead of deleted.
 */
public final class MailSavedData extends SavedData {
    public static final int MAX_INBOX_SIZE = 100;
    public static final String STATUS_ACTIVE = "active";
    public static final String STATUS_COMPLETED = "completed";

    public record LocalArchiveEntry(
            String id,
            String scope,
            UUID senderUuid,
            String senderHash,
            String senderName,
            String title,
            String body,
            Postmark postmark,
            long sentAt,
            ItemStack giftPerRecipient,
            int maxRecipients,
            int remainingCount,
            String status,
            List<UUID> deliveredTo
    ) {
        public static final Codec<LocalArchiveEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(LocalArchiveEntry::id),
                Codec.STRING.optionalFieldOf("scope", MailRecord.SCOPE_LOCAL_RANDOM).forGetter(LocalArchiveEntry::scope),
                UUIDUtil.STRING_CODEC.fieldOf("sender_uuid").forGetter(LocalArchiveEntry::senderUuid),
                Codec.STRING.optionalFieldOf("sender_hash", "").forGetter(LocalArchiveEntry::senderHash),
                Codec.STRING.optionalFieldOf("sender_name", "").forGetter(LocalArchiveEntry::senderName),
                Codec.STRING.optionalFieldOf("title", "").forGetter(LocalArchiveEntry::title),
                Codec.STRING.optionalFieldOf("body", "").forGetter(LocalArchiveEntry::body),
                Postmark.CODEC.optionalFieldOf("postmark", Postmark.UNKNOWN).forGetter(LocalArchiveEntry::postmark),
                Codec.LONG.optionalFieldOf("sent_at", 0L).forGetter(LocalArchiveEntry::sentAt),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("gift", ItemStack.EMPTY).forGetter(LocalArchiveEntry::giftPerRecipient),
                Codec.INT.optionalFieldOf("max_recipients", 1).forGetter(LocalArchiveEntry::maxRecipients),
                Codec.INT.optionalFieldOf("remaining_count", 0).forGetter(LocalArchiveEntry::remainingCount),
                Codec.STRING.optionalFieldOf("status", STATUS_COMPLETED).forGetter(LocalArchiveEntry::status),
                UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("delivered_to", List.of()).forGetter(LocalArchiveEntry::deliveredTo)
        ).apply(i, LocalArchiveEntry::new));

        public boolean isActiveRandomPool() {
            return MailRecord.SCOPE_LOCAL_RANDOM.equals(scope)
                    && STATUS_ACTIVE.equals(status)
                    && remainingCount > 0;
        }
    }

    static final Codec<MailSavedData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING)
                    .optionalFieldOf("known_players", Map.of())
                    .forGetter(d -> d.knownPlayers),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, MailRecord.CODEC.listOf())
                    .optionalFieldOf("inboxes", Map.of())
                    .forGetter(d -> d.inboxes),
            LocalArchiveEntry.CODEC.listOf()
                    .optionalFieldOf("local_archive", List.of())
                    .forGetter(d -> d.localArchive),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING.listOf())
                    .optionalFieldOf("muted_senders", Map.of())
                    .forGetter(MailSavedData::serializeMuted)
    ).apply(i, MailSavedData::new));

    private static final SavedDataType<MailSavedData> TYPE = new SavedDataType<>(
            ResourceLocationUtil.toNekoLoc("mail"),
            MailSavedData::new,
            CODEC,
            DataFixTypes.LEVEL
    );

    private final Map<UUID, String> knownPlayers = new HashMap<>();
    private final Map<UUID, List<MailRecord>> inboxes = new HashMap<>();
    private final List<LocalArchiveEntry> localArchive = new ArrayList<>();
    private final Map<UUID, Set<String>> mutedSenders = new HashMap<>();

    public MailSavedData() {}

    MailSavedData(Map<UUID, String> knownPlayers,
                  Map<UUID, List<MailRecord>> inboxes,
                  List<LocalArchiveEntry> localArchive,
                  Map<UUID, List<String>> mutedSenders) {
        this.knownPlayers.putAll(knownPlayers);
        inboxes.forEach((id, list) -> this.inboxes.put(id, new ArrayList<>(list)));
        this.localArchive.addAll(localArchive);
        mutedSenders.forEach((id, list) -> this.mutedSenders.put(id, new HashSet<>(list)));
    }

    private Map<UUID, List<String>> serializeMuted() {
        Map<UUID, List<String>> out = new HashMap<>();
        mutedSenders.forEach((id, set) -> {
            if (!set.isEmpty()) out.put(id, new ArrayList<>(set));
        });
        return out;
    }

    public static MailSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public static String hashSender(UUID uuid) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(("toneko-local:" + uuid).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (Exception e) {
            return uuid.toString();
        }
    }

    public void registerPlayer(UUID uuid, String name) {
        String prev = knownPlayers.put(uuid, name);
        if (!name.equals(prev)) setDirty();
    }

    public Map<UUID, String> getKnownPlayers() {
        return Collections.unmodifiableMap(knownPlayers);
    }

    public List<MailRecord> getInbox(UUID playerId) {
        return List.copyOf(inboxes.getOrDefault(playerId, List.of()));
    }

    public int countUnread(UUID playerId) {
        int count = 0;
        for (MailRecord m : inboxes.getOrDefault(playerId, List.of())) {
            if (!m.read()) count++;
        }
        return count;
    }

    public Set<String> getMutedSenders(UUID playerId) {
        return Collections.unmodifiableSet(mutedSenders.getOrDefault(playerId, Set.of()));
    }

    public boolean isMuted(UUID playerId, String senderHash) {
        return senderHash != null && !senderHash.isEmpty()
                && mutedSenders.getOrDefault(playerId, Set.of()).contains(senderHash);
    }

    public boolean muteSender(UUID playerId, String senderHash) {
        if (senderHash == null || senderHash.isEmpty()) return false;
        boolean added = mutedSenders.computeIfAbsent(playerId, k -> new HashSet<>()).add(senderHash);
        if (added) setDirty();
        return added;
    }

    public List<LocalArchiveEntry> getLocalArchive() {
        return Collections.unmodifiableList(localArchive);
    }

    public void addToInbox(UUID recipient, MailRecord record) {
        List<MailRecord> box = inboxes.computeIfAbsent(recipient, k -> new ArrayList<>());
        box.add(0, record.copySanitized());
        while (box.size() > MAX_INBOX_SIZE) {
            // Drop oldest read mail without unclaimed gift first, otherwise oldest overall
            int removeIdx = box.size() - 1;
            for (int i = box.size() - 1; i >= 0; i--) {
                if (box.get(i).read() && !box.get(i).hasUnclaimedGift()) {
                    removeIdx = i;
                    break;
                }
            }
            box.remove(removeIdx);
        }
        setDirty();
    }

    /**
     * Send to 1..5 explicitly selected local players (online or offline).
     */
    public String deliverLocalTarget(UUID senderUuid,
                                     String senderDisplay,
                                     List<UUID> rawTargets,
                                     String title,
                                     String body,
                                     Postmark postmark,
                                     long sentAt,
                                     ItemStack giftPerRecipient) {
        List<UUID> targets = rawTargets.stream()
                .distinct()
                .filter(id -> !id.equals(senderUuid))
                .limit(MailRecord.MAX_RECIPIENTS)
                .toList();
        if (targets.isEmpty()) return null;

        String id = UUID.randomUUID().toString();
        String senderHash = hashSender(senderUuid);
        ItemStack giftTemplate = giftPerRecipient == null ? ItemStack.EMPTY : giftPerRecipient.copy();

        for (UUID target : targets) {
            if (isMuted(target, senderHash)) continue;
            MailRecord record = new MailRecord(
                    id + "-" + target.toString().substring(0, 8),
                    MailRecord.SCOPE_LOCAL_TARGET,
                    senderDisplay,
                    senderHash,
                    title,
                    body,
                    postmark,
                    sentAt,
                    giftTemplate.copy(),
                    giftTemplate.isEmpty(),
                    false
            );
            addToInbox(target, record);
        }

        // Retained permanently in archive as completed
        localArchive.add(new LocalArchiveEntry(
                id,
                MailRecord.SCOPE_LOCAL_TARGET,
                senderUuid,
                senderHash,
                senderDisplay,
                title,
                body,
                postmark,
                sentAt,
                giftTemplate.copy(),
                targets.size(),
                0,
                STATUS_COMPLETED,
                targets
        ));
        setDirty();
        return id;
    }

    /**
     * Send to 1..5 random local players. Unfilled slots stay in the active pool for future players,
     * and completed entries are retained forever in localArchive.
     */
    public String deliverLocalRandom(UUID senderUuid,
                                     String senderDisplay,
                                     int maxRecipients,
                                     String title,
                                     String body,
                                     Postmark postmark,
                                     long sentAt,
                                     ItemStack giftPerRecipient,
                                     Random random) {
        int clamped = Math.max(1, Math.min(MailRecord.MAX_RECIPIENTS, maxRecipients));
        String id = UUID.randomUUID().toString();
        String senderHash = hashSender(senderUuid);
        ItemStack giftTemplate = giftPerRecipient == null ? ItemStack.EMPTY : giftPerRecipient.copy();

        List<UUID> candidates = new ArrayList<>();
        for (UUID playerId : knownPlayers.keySet()) {
            if (!playerId.equals(senderUuid) && !isMuted(playerId, senderHash)) {
                candidates.add(playerId);
            }
        }
        Collections.shuffle(candidates, random);

        List<UUID> delivered = new ArrayList<>();
        for (int i = 0; i < candidates.size() && delivered.size() < clamped; i++) {
            UUID target = candidates.get(i);
            delivered.add(target);
            MailRecord record = new MailRecord(
                    id + "-" + target.toString().substring(0, 8),
                    MailRecord.SCOPE_LOCAL_RANDOM,
                    senderDisplay,
                    senderHash,
                    title,
                    body,
                    postmark,
                    sentAt,
                    giftTemplate.copy(),
                    giftTemplate.isEmpty(),
                    false
            );
            addToInbox(target, record);
        }

        int remaining = clamped - delivered.size();
        String status = remaining == 0 ? STATUS_COMPLETED : STATUS_ACTIVE;
        localArchive.add(new LocalArchiveEntry(
                id,
                MailRecord.SCOPE_LOCAL_RANDOM,
                senderUuid,
                senderHash,
                senderDisplay,
                title,
                body,
                postmark,
                sentAt,
                giftTemplate.copy(),
                clamped,
                remaining,
                status,
                delivered
        ));
        setDirty();
        return id;
    }

    /**
     * Deliver any pending local-random letters that this player has not yet received.
     */
    public int tryPullLocalRandomForPlayer(UUID playerId) {
        int count = 0;
        for (int i = 0; i < localArchive.size(); i++) {
            LocalArchiveEntry entry = localArchive.get(i);
            if (!entry.isActiveRandomPool()) continue;
            if (entry.senderUuid().equals(playerId)) continue;
            if (entry.deliveredTo().contains(playerId)) continue;
            if (isMuted(playerId, entry.senderHash())) continue;

            List<UUID> nextDelivered = new ArrayList<>(entry.deliveredTo());
            nextDelivered.add(playerId);
            int nextRemaining = Math.max(0, entry.remainingCount() - 1);
            String nextStatus = nextRemaining == 0 ? STATUS_COMPLETED : STATUS_ACTIVE;

            localArchive.set(i, new LocalArchiveEntry(
                    entry.id(), entry.scope(), entry.senderUuid(), entry.senderHash(),
                    entry.senderName(), entry.title(), entry.body(), entry.postmark(),
                    entry.sentAt(), entry.giftPerRecipient().copy(), entry.maxRecipients(),
                    nextRemaining, nextStatus, nextDelivered
            ));

            MailRecord record = new MailRecord(
                    entry.id() + "-" + playerId.toString().substring(0, 8),
                    MailRecord.SCOPE_LOCAL_RANDOM,
                    entry.senderName(),
                    entry.senderHash(),
                    entry.title(),
                    entry.body(),
                    entry.postmark(),
                    entry.sentAt(),
                    entry.giftPerRecipient().copy(),
                    entry.giftPerRecipient().isEmpty(),
                    false
            );
            addToInbox(playerId, record);
            count++;
        }
        if (count > 0) setDirty();
        return count;
    }

    public Optional<MailRecord> findMail(UUID playerId, String mailId) {
        for (MailRecord m : inboxes.getOrDefault(playerId, List.of())) {
            if (m.id().equals(mailId)) return Optional.of(m);
        }
        return Optional.empty();
    }

    public boolean markRead(UUID playerId, String mailId) {
        List<MailRecord> box = inboxes.get(playerId);
        if (box == null) return false;
        for (int i = 0; i < box.size(); i++) {
            MailRecord m = box.get(i);
            if (m.id().equals(mailId) && !m.read()) {
                box.set(i, m.withRead(true));
                setDirty();
                return true;
            }
        }
        return false;
    }

    public Optional<ItemStack> claimGift(UUID playerId, String mailId) {
        List<MailRecord> box = inboxes.get(playerId);
        if (box == null) return Optional.empty();
        for (int i = 0; i < box.size(); i++) {
            MailRecord m = box.get(i);
            if (m.id().equals(mailId) && m.hasUnclaimedGift()) {
                ItemStack gift = m.gift().copy();
                box.set(i, m.withGiftClaimed().withRead(true));
                setDirty();
                return Optional.of(gift);
            }
        }
        return Optional.empty();
    }

    public Optional<MailRecord> removeMail(UUID playerId, String mailId) {
        List<MailRecord> box = inboxes.get(playerId);
        if (box == null) return Optional.empty();
        for (int i = 0; i < box.size(); i++) {
            if (box.get(i).id().equals(mailId)) {
                MailRecord removed = box.remove(i);
                setDirty();
                return Optional.of(removed);
            }
        }
        return Optional.empty();
    }
}

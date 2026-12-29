package org.cneko.toneko.common.mod.mail;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import java.util.List;
import java.util.Random;
import java.util.UUID;

public final class MailLogicTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void checkEq(Object expected, Object actual, String reason) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(reason + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        testCleanText();
        testLocalTargetOfflineAndCapFive();
        testLocalRandomPermanentArchiveAndPull();
        testLocalMuteIsolation();
        testClampsMaxRecipients();
        System.out.println("MailLogicTest passed!");
    }

    private static void testCleanText() {
        String raw = "§cHello§l\nWorld\u0007!";
        checkEq("Hello\nWorld!", MailRecord.cleanText(raw, 50, true), "cleanText keep newlines");
        checkEq("Hello World!", MailRecord.cleanText(raw, 50, false), "cleanText strip newlines");
        checkEq("abc", MailRecord.cleanText("abcdef", 3, false), "cleanText ascii limit");
        checkEq("猫猫信", MailRecord.cleanText("猫猫信件很长", 3, false), "cleanText cjk limit");
    }

    private static void testLocalTargetOfflineAndCapFive() {
        MailSavedData data = new MailSavedData();
        UUID sender = UUID.randomUUID();
        List<UUID> many = List.of(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()
        );
        data.deliverLocalTarget(sender, "Alice", many, "Hi", "Body", Postmark.UNKNOWN, 100L, null);

        int deliveredCount = 0;
        for (UUID id : many) {
            if (!data.getInbox(id).isEmpty()) deliveredCount++;
        }
        checkEq(MailRecord.MAX_RECIPIENTS, deliveredCount, "cap at 5 recipients");
        checkEq(1, data.getLocalArchive().size(), "archive retains target letter");
        checkEq(MailSavedData.STATUS_COMPLETED, data.getLocalArchive().get(0).status(), "target letter marked completed");
        checkEq(0, data.getLocalArchive().get(0).remainingCount(), "remaining count 0");
    }

    private static void testLocalRandomPermanentArchiveAndPull() {
        MailSavedData data = new MailSavedData();
        UUID sender = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();
        UUID dave = UUID.randomUUID();
        data.registerPlayer(sender, "Alice");
        data.registerPlayer(bob, "Bob");

        data.deliverLocalRandom(sender, "Alice", 2, "Bottle", "Hello ocean!", Postmark.UNKNOWN, 200L, null, new Random(42));
        checkEq(1, data.getInbox(bob).size(), "bob receives immediately");
        checkEq(MailSavedData.STATUS_ACTIVE, data.getLocalArchive().get(0).status(), "unfilled stays active");
        checkEq(1, data.getLocalArchive().get(0).remainingCount(), "1 slot remaining");

        checkEq(0, data.tryPullLocalRandomForPlayer(sender), "sender cannot pull own letter");
        checkEq(0, data.tryPullLocalRandomForPlayer(bob), "bob cannot pull twice");

        data.registerPlayer(carol, "Carol");
        checkEq(1, data.tryPullLocalRandomForPlayer(carol), "carol pulls final slot");
        checkEq(1, data.getInbox(carol).size(), "carol inbox has letter");
        checkEq(1, data.getLocalArchive().size(), "completed archive retained, never deleted");
        checkEq(MailSavedData.STATUS_COMPLETED, data.getLocalArchive().get(0).status(), "marked completed");
        checkEq(0, data.getLocalArchive().get(0).remainingCount(), "remaining is 0");

        data.registerPlayer(dave, "Dave");
        checkEq(0, data.tryPullLocalRandomForPlayer(dave), "dave gets nothing after completion");
        check(data.getInbox(dave).isEmpty(), "dave inbox empty");
    }

    private static void testLocalMuteIsolation() {
        MailSavedData data = new MailSavedData();
        UUID sender = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();
        String senderHash = MailSavedData.hashSender(sender);

        data.muteSender(bob, senderHash);
        data.deliverLocalTarget(sender, "Alice", List.of(bob, carol), "Hey", "Test", Postmark.UNKNOWN, 300L, null);

        check(data.getInbox(bob).isEmpty(), "bob muted sender");
        checkEq(1, data.getInbox(carol).size(), "carol unaffected by bob mute");
    }

    private static void testClampsMaxRecipients() {
        MailSavedData data = new MailSavedData();
        UUID sender = UUID.randomUUID();
        data.deliverLocalRandom(sender, "Alice", 99, "Too many", "Body", Postmark.UNKNOWN, 400L, null, new Random(1));
        checkEq(5, data.getLocalArchive().get(0).maxRecipients(), "clamp high to 5");

        data.deliverLocalRandom(sender, "Alice", 0, "Too few", "Body", Postmark.UNKNOWN, 401L, null, new Random(1));
        checkEq(1, data.getLocalArchive().get(1).maxRecipients(), "clamp low to 1");
    }
}

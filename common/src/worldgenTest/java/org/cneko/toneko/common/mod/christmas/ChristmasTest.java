package org.cneko.toneko.common.mod.christmas;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.cneko.toneko.common.mod.christmas.ChristmasData.Step;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.cneko.ai.core.AIRequest;
import org.cneko.ai.core.AIResponse;
import org.cneko.toneko.common.mod.ai.AIServiceConfig;
import org.cneko.toneko.common.mod.ai.provider.AIServiceProviderRegistry;
import org.cneko.toneko.common.mod.ai.provider.impl.OllamaProvider;
import org.cneko.toneko.common.util.AIUtil;
import org.cneko.toneko.common.util.ConfigUtil;
import org.cneko.toneko.common.util.JsonConfiguration;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.world.level.block.state.properties.NoteBlockInstrument.*;

public final class ChristmasTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        checkMusic();
        LocalDate first = LocalDate.of(2026, 12, 10);
        LocalDate last = LocalDate.of(2027, 1, 10);
        check(ChristmasData.season(first.minusDays(1)) == 0, "before opening");
        for (var d = first; !d.isAfter(last); d = d.plusDays(1)) {
            check(ChristmasData.season(d) == 2026, "cross-year season on " + d);
        }
        check(ChristmasData.season(last.plusDays(1)) == 0, "after closing");

        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var data = new ChristmasData(Map.of());
        data.markVisit(a, 42);
        check(data.visited(a, 42) && !data.visited(a, 43) && !data.visited(b, 42), "individual night visits");
        data.sleep(a, 42);
        check(!data.wokeNextDay(a, 42) && !data.wokeNextDay(a, 43), "leaving bed cancels delivery");
        data.sleep(a, 42);
        check(!data.wokeNextDay(b, 43) && data.wokeNextDay(a, 43) && !data.wokeNextDay(a, 43), "wake once");

        check(!data.claimGift(a, first.minusDays(1)) && !data.claimBell(a, first), "no early rewards");
        check(data.claimGift(a, first) && !data.claimGift(a, first), "same day, two routes");
        check(data.claimGift(b, first) && !data.hasBell(b, first), "independent rewards");
        check(data.claimBell(a, first) && !data.claimBell(a, first), "one bell");
        var saved = ChristmasData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        var loaded = ChristmasData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        check(!loaded.claimGift(a, first) && !loaded.claimGift(b, first) && loaded.claimBell(b, first), "restart");
        check(loaded.claimGift(a, first.plusDays(1)) && !loaded.claimBell(a, first.plusDays(1)), "next day");
        check(loaded.claimGift(a, last) && !loaded.claimBell(a, last), "January keeps December's bell");
        check(!loaded.claimGift(b, last.plusDays(1)), "closed");
        check(loaded.claimGift(a, first.plusYears(1)) && loaded.claimBell(a, first.plusYears(1)), "new season");

        // First-release saves contain just these two fields per player.
        var old = new CompoundTag();
        var entry = new CompoundTag();
        entry.putLong("GiftDay", first.toEpochDay());
        entry.putInt("BellSeason", 2026);
        old.put(a.toString(), entry);
        var quest = ChristmasData.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow();
        check(quest.step(a, first) == Step.SHARE && !quest.claimGift(a, first), "keep old bell and gift");
        check(!quest.advance(a, first, Step.INVITE) && !quest.advance(b, first, Step.SHARE), "no shortcuts");
        check(quest.advance(a, first, Step.SHARE) && !quest.advance(a, first, Step.SHARE), "one hat per season");
        check(quest.claimGift(a, last) && quest.step(a, last) == Step.TEA, "new daily parcel retains progress");
        check(quest.advance(a, last, Step.TEA), "tea");
        check(!quest.advance(a, last.plusDays(1), Step.INVITE), "closed season");
        var tea = ChristmasData.CODEC.encodeStart(NbtOps.INSTANCE, quest).getOrThrow();
        var resumed = ChristmasData.CODEC.parse(NbtOps.INSTANCE, tea).getOrThrow();
        check(resumed.advance(a, last, Step.INVITE) && !resumed.advance(a, last, Step.INVITE), "one invitation");
        check(resumed.step(a, last) == Step.HOME && resumed.step(b, last) == Step.BELL, "independent quests");
        check(resumed.step(a, first.plusYears(1)) == Step.BELL, "new season resets progress");

        var holder = Items.WRITTEN_BOOK.builtInRegistryHolder();
        if (!holder.areComponentsBound()) holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        var card = ChristmasCard.book("Mochi", "Alex", "friend", "");
        var content = card.get(DataComponents.WRITTEN_BOOK_CONTENT);
        check(content.author().equals("Mochi") && content.pages().size() == 1, "offline letter");
        String extra = ChristmasCard.clean("  Happy\n  holidays!  ");
        check(extra.equals("Happy holidays!"), "normalise card text");
        check(ChristmasCard.book("Mochi", "Alex", "friend", extra)
                .get(DataComponents.WRITTEN_BOOK_CONTENT).pages().size() == 2, "optional postscript");
        check(ChristmasCard.clean(null).isEmpty() && ChristmasCard.clean("x".repeat(97)).isEmpty()
                && ChristmasCard.clean("<think>test").isEmpty() && ChristmasCard.clean("{action}").isEmpty(),
                "reject invalid messages");
        checkProvider();
    }

    private static void checkMusic() {
        check(JingleBells.STEPS * JingleBells.STEP_TICKS == 32 * 20, "32 second chorus");
        for (var part : java.util.List.of(BELL, BASS, HARP, XYLOPHONE)) {
            int notes = 0;
            for (int step = 0; step < JingleBells.STEPS; step++) {
                int pitch = JingleBells.pitch(part, step);
                check(pitch >= -1 && pitch <= 24, "note block range");
                if (pitch >= 0) notes++;
            }
            check(notes >= 16 && notes < JingleBells.STEPS, "notes and rests for " + part);
        }
        int[] opening = {5, -1, 5, -1, 5, -1, -1, -1};
        for (int i = 0; i < opening.length; i++) {
            check(JingleBells.pitch(BELL, i) == opening[i], "opening motif");
            check(JingleBells.pitch(BELL, i + JingleBells.BAR) == opening[i], "repeated motif");
        }
        check(JingleBells.pitch(BELL, JingleBells.STEPS - JingleBells.BAR) == 1, "resolve to G");
    }

    private static void checkProvider() {
        ConfigUtil.CONFIG = new JsonConfiguration("{}");
        ConfigUtil.CONFIG.set("ai.enable", true);
        ConfigUtil.CONFIG.set("ai.service", "test_card");
        AIServiceProviderRegistry.register(new OllamaProvider() {
            @Override public String getProviderId() { return "test_card"; }
            @Override public AIResponse processRequest(AIServiceConfig config, AIRequest request) {
                if ("failed".equals(request.getQuery())) throw new IllegalStateException("test failure");
                return new AIResponse("Happy holidays!", 200);
            }
        });
        check(AIUtil.christmasGreeting("test").join().isEmpty(), "respect proactive setting");
        ConfigUtil.CONFIG.set("ai.proactive.enable", true);
        check("Happy holidays!".equals(AIUtil.christmasGreeting("test").join()), "generated postscript");
        check(AIUtil.christmasGreeting("failed").join().isEmpty(), "preserve base card on provider failure");
    }
}

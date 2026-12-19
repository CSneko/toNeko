package org.cneko.toneko.common.mod.entities.boss.mouflet;

import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.loading.loader.GeckoLibGsonLoader;
import com.geckolib.loading.math.MathParser;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.Identifier;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.entities.ai.goal.NekoAttackGoal.CombatStrategy;

import java.nio.file.Path;
import java.io.InputStreamReader;
import java.util.Objects;
import java.util.Set;
import java.util.List;
import java.util.UUID;

import static org.cneko.toneko.common.mod.entities.boss.mouflet.MoufletCourt.Choice.*;
import static org.cneko.toneko.common.mod.entities.boss.mouflet.MoufletCourt.Stage.*;

public final class MoufletCourtTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // No datapacks in this process. Bind only the four vanilla items used as payment and icons.
        for (var item : List.of(Items.COOKED_COD, Items.COOKED_SALMON, Items.AMETHYST_SHARD, Items.PAPER)) {
            var holder = item.builtInRegistryHolder();
            if (!holder.areComponentsBound()) holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        }
        check(MoufletAttackGoal.queenStrategy(false, 49) == CombatStrategy.MELEE, "disarmed queen must pursue");
        check(MoufletAttackGoal.queenStrategy(true, 4) == CombatStrategy.MELEE, "no point-blank retreat");
        check(MoufletAttackGoal.queenStrategy(true, 25) == CombatStrategy.RANGED, "hold firing distance");
        var court = new MoufletCourt();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var cod = new ItemStack(Items.COOKED_COD);
        var salmon = new ItemStack(Items.COOKED_SALMON);
        var shard = new ItemStack(Items.AMETHYST_SHARD, 2);
        var bag = List.of(cod, salmon, shard);
        check(!court.advance(a, PLEDGE, bag, false), "skip tribute");
        check(!court.advance(a, TRIBUTE, bag, false), "underpayment");
        check(cod.getCount() == 1 && salmon.getCount() == 1, "partial consumption");
        check(court.advance(a, HAGGLE, bag, false), "haggle");
        check(court.advance(a, TRIBUTE, bag, false) && cod.isEmpty() && !salmon.isEmpty(), "one fish");
        check(!court.advance(a, TRIBUTE, bag, false), "stale payment");
        check(court.advance(a, PLEDGE, bag, false) && shard.getCount() == 1, "pledge");
        check(!court.advance(a, PLEDGE, bag, false) && shard.getCount() == 1, "duplicate pledge");
        check(court.stage(b) == STRANGER, "shared progress");
        cod = new ItemStack(Items.COOKED_COD, 2);
        check(court.advance(b, TRIBUTE, List.of(salmon, cod), false), "mixed fish");
        check(cod.isEmpty() && salmon.isEmpty(), "full price");
        CompoundTag tag = new CompoundTag();
        court.save(tag);
        var loaded = new MoufletCourt();
        loaded.load(tag);
        check(loaded.stage(a) == SWORN && loaded.stage(b) == GUEST, "save/load");
        loaded.forget(a);
        check(loaded.stage(a) == STRANGER && loaded.stage(b) == GUEST, "challenge reset");
        check(!loaded.advance(a, PLEDGE, bag, true), "creative skips sequence");
        check(loaded.advance(a, TRIBUTE, List.of(), true), "creative payment");

        // Vanilla-only registry in this standalone process.
        ToNekoItems.CONTRACT = Items.PAPER;
        for (var stage : MoufletCourt.Stage.values()) {
            var dialog = MoufletCourt.dialog(stage, 42);
            var encoded = Dialog.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, dialog).getOrThrow();
            Dialog.DIRECT_CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        }
        var courtNbt = NbtIo.readCompressed(Path.of(args[0]), NbtAccounter.unlimitedHeap());
        var entities = courtNbt.getListOrEmpty("entities");
        check(entities.size() == 1, "single queen");
        var queen = entities.getCompoundOrEmpty(0).getCompoundOrEmpty("nbt");
        check(queen.getStringOr("id", "").equals("toneko:mouflet_neko_boss")
                && queen.getBooleanOr("PersistenceRequired", false), "resident queen");
        long chests = courtNbt.getListOrEmpty("blocks").stream()
                .map(block -> ((CompoundTag) block).getCompoundOrEmpty("nbt"))
                .filter(block -> block.getStringOr("id", "").equals("minecraft:chest"))
                .filter(block -> block.getCompoundOrEmpty("CustomName").getStringOr("translate", "")
                        .equals("boss.toneko.mouflet.court.treasure")).count();
        check(chests == 3, "guarded treasure chests");
        checkAnimations();
    }

    private static com.google.gson.JsonObject asset(String path) throws Exception {
        var stream = MoufletCourtTest.class.getResourceAsStream("/assets/toneko/geckolib/" + path);
        try (var reader = new InputStreamReader(Objects.requireNonNull(stream, path), java.nio.charset.StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void checkAnimations() throws Exception {
        var loader = new GeckoLibGsonLoader();
        var id = Identifier.parse("toneko:neko/boss/mouflet");
        var model = loader.bakeGeckoLibModelFile(id, asset("models/neko/boss/mouflet.geo.json"));
        // GeckoLib's ItemArmorGeoLayer looks up each attachment and scales from cubes[0].
        for (String name : List.of("Head", "Body", "RightLeg", "LeftLeg")) {
            check(model.getBone(name).orElse(null) instanceof CuboidGeoBone bone && bone.cubes.length > 0,
                    "missing armor attachment " + name);
        }
        var body = (CuboidGeoBone) model.getBone("Body").orElseThrow();
        check(body.parent().name().equals("UpperBody") && body.pivotY() == 24, "chestplate follows shoulders");
        var bounds = body.cubes[0];
        check(bounds.size().equals(new net.minecraft.world.phys.Vec3(8, 12, 4)), "full-height chestplate");
        check(java.util.Arrays.stream(bounds.quads()).allMatch(Objects::isNull), "invisible armor attachment");
        var data = asset("animations/neko/boss/mouflet.animation.json");
        var clips = loader.bakeGeckoLibAnimationsFile(id, data, MathParser.create()).animations();
        check(clips.size() == data.getAsJsonObject("animations").size(), "all clips baked");
        for (var clip : clips.values()) {
            for (var track : clip.boneAnimations()) {
                check(model.getBone(track.boneName()).isPresent(), clip.name() + " unknown bone " + track.boneName());
            }
        }
        for (String key : asset("animations/neko/common.animation.json").getAsJsonObject("animations").keySet()) {
            check(clips.containsKey(key), "missing common action " + key);
        }
        for (var pose : MoufletNekoBoss.Performance.ALL) {
            for (var animation : List.of(pose.body, pose.face)) {
                for (var stage : animation.getAnimationStages()) {
                    check(clips.containsKey(stage.animationName()), "missing pose " + pose);
                }
            }
        }
        for (String wing : Set.of("L_Wing", "R_Wing2", "LeftWingTip", "RightWingTip")) {
            check(java.util.Arrays.stream(clips.get("queen.fly").boneAnimations())
                    .anyMatch(track -> track.boneName().equals(wing)), "flight joint " + wing);
        }
        check(model.getBone("CrookedCrown").orElseThrow().parent().name().equals("Head"), "crown moves with head");
        check(model.getBone("TailHeart").orElseThrow().parent().name().equals("TailBend"), "articulated heart");
    }
}

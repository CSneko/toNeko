package org.cneko.toneko.common.mod.mail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Lightweight, privacy-safe postmark attached when a letter is sent.
 */
public record Postmark(String biome, String weather, long day, String dimension) {
    public static final Postmark UNKNOWN = new Postmark("unknown", "clear", 0L, "minecraft:overworld");

    public static final Codec<Postmark> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("biome", "unknown").forGetter(Postmark::biome),
            Codec.STRING.optionalFieldOf("weather", "clear").forGetter(Postmark::weather),
            Codec.LONG.optionalFieldOf("day", 0L).forGetter(Postmark::day),
            Codec.STRING.optionalFieldOf("dimension", "minecraft:overworld").forGetter(Postmark::dimension)
    ).apply(i, Postmark::new));

    public static Postmark capture(ServerPlayer player) {
        ServerLevel level = player.level();
        String biome = level.getBiome(player.blockPosition()).unwrapKey()
                .map(k -> k.identifier().toString())
                .orElse("unknown");
        String weather = level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear";
        long day = Math.max(0L, level.getOverworldClockTime() / 24000L);
        String dim = level.dimension().identifier().toString();
        return new Postmark(biome, weather, day, dim);
    }

    public String biomeShortName() {
        int colon = biome.indexOf(':');
        String path = colon >= 0 ? biome.substring(colon + 1) : biome;
        return path.replace('_', ' ');
    }
}

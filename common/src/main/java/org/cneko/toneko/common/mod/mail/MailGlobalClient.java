package org.cneko.toneko.common.mod.mail;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.item.ItemStack;
import org.cneko.toneko.common.util.ConfigUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Async HTTP client talking to the toneko Cloudflare Worker /mail/* API.
 * Always runs off the server tick thread and fails gracefully on network errors.
 */
public final class MailGlobalClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("ToNekoMail");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public record SendResult(boolean ok, String code, String id, String message) {}
    public record PullResult(boolean ok, MailRecord letter, String code) {}

    private MailGlobalClient() {}

    private static String baseUrl() {
        String url = ConfigUtil.getMailGlobalApiUrl();
        if (url == null || url.isBlank()) url = "https://api.toneko.cneko.org";
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public static CompletableFuture<SendResult> sendGlobal(UUID senderUuid,
                                                           String senderName,
                                                           boolean anonymous,
                                                           String title,
                                                           String body,
                                                           String lang,
                                                           int maxRecipients,
                                                           Postmark postmark) {
        JsonObject payload = new JsonObject();
        payload.addProperty("sender_uuid", senderUuid.toString());
        payload.addProperty("sender_name", anonymous ? "" : senderName);
        payload.addProperty("anonymous", anonymous);
        payload.addProperty("title", title);
        payload.addProperty("body", body);
        payload.addProperty("lang", lang);
        payload.addProperty("max_recipients", Math.max(1, Math.min(MailRecord.MAX_RECIPIENTS, maxRecipients)));

        JsonObject pm = new JsonObject();
        pm.addProperty("biome", postmark.biome());
        pm.addProperty("weather", postmark.weather());
        pm.addProperty("day", postmark.day());
        pm.addProperty("dimension", postmark.dimension());
        payload.add("postmark", pm);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/mail/send"))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", "toNeko-mail/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build();

        return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(MailGlobalClient::parseSendResponse)
                .exceptionally(ex -> {
                    LOGGER.debug("Global mail send failed: {}", ex.toString());
                    return new SendResult(false, "network_error", "", "");
                });
    }

    private static SendResult parseSendResponse(HttpResponse<String> resp) {
        try {
            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            boolean ok = json.has("ok") && json.get("ok").getAsBoolean();
            String code = getStr(json, "code", ok ? "ok" : "server_error");
            String id = getStr(json, "id", "");
            String msg = getStr(json, "message", "");
            return new SendResult(ok && resp.statusCode() < 400, code, id, msg);
        } catch (Exception e) {
            return new SendResult(false, "server_error", "", "");
        }
    }

    public static CompletableFuture<PullResult> pullGlobal(UUID recipientUuid,
                                                           String lang,
                                                           boolean crossLang,
                                                           Collection<String> excludeSenders) {
        JsonObject payload = new JsonObject();
        payload.addProperty("recipient_uuid", recipientUuid.toString());
        payload.addProperty("lang", lang);
        payload.addProperty("cross_lang", crossLang);
        JsonArray excl = new JsonArray();
        int added = 0;
        for (String h : excludeSenders) {
            if (h != null && !h.isEmpty() && added++ < 100) {
                excl.add(h);
            }
        }
        payload.add("exclude_senders", excl);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/mail/pull"))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", "toNeko-mail/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                .build();

        return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(MailGlobalClient::parsePullResponse)
                .exceptionally(ex -> {
                    LOGGER.debug("Global mail pull failed: {}", ex.toString());
                    return new PullResult(false, null, "network_error");
                });
    }

    private static PullResult parsePullResponse(HttpResponse<String> resp) {
        if (resp.statusCode() == 204) {
            return new PullResult(true, null, "empty");
        }
        if (resp.statusCode() >= 400) {
            return new PullResult(false, null, "http_" + resp.statusCode());
        }
        try {
            JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (!json.has("ok") || !json.get("ok").getAsBoolean()) {
                return new PullResult(false, null, getStr(json, "code", "server_error"));
            }
            JsonElement letterEl = json.get("letter");
            if (letterEl == null || letterEl.isJsonNull()) {
                return new PullResult(true, null, "empty");
            }
            JsonObject l = letterEl.getAsJsonObject();
            Postmark pm = Postmark.UNKNOWN;
            if (l.has("postmark") && l.get("postmark").isJsonObject()) {
                JsonObject p = l.getAsJsonObject("postmark");
                pm = new Postmark(
                        getStr(p, "biome", "unknown"),
                        getStr(p, "weather", "clear"),
                        p.has("day") ? p.get("day").getAsLong() : 0L,
                        getStr(p, "dimension", "minecraft:overworld")
                );
            } else if (l.has("postmark") && l.get("postmark").isJsonPrimitive()) {
                try {
                    JsonObject p = JsonParser.parseString(l.get("postmark").getAsString()).getAsJsonObject();
                    pm = new Postmark(
                            getStr(p, "biome", "unknown"),
                            getStr(p, "weather", "clear"),
                            p.has("day") ? p.get("day").getAsLong() : 0L,
                            getStr(p, "dimension", "minecraft:overworld")
                    );
                } catch (Exception ignored) {}
            }
            MailRecord record = new MailRecord(
                    getStr(l, "id", UUID.randomUUID().toString()),
                    MailRecord.SCOPE_GLOBAL_RANDOM,
                    MailRecord.cleanText(getStr(l, "sender_display", ""), MailRecord.MAX_SENDER_LEN, false),
                    getStr(l, "sender_hash", ""),
                    MailRecord.cleanText(getStr(l, "title", ""), MailRecord.MAX_TITLE_LEN, false),
                    MailRecord.cleanText(getStr(l, "body", ""), MailRecord.MAX_BODY_LEN, true),
                    pm,
                    l.has("created_at") ? l.get("created_at").getAsLong() : (System.currentTimeMillis() / 1000L),
                    ItemStack.EMPTY,
                    true,
                    false
            );
            return new PullResult(true, record, "ok");
        } catch (Exception e) {
            return new PullResult(false, null, "parse_error");
        }
    }

    private static String getStr(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        return obj.get(key).getAsString();
    }
}

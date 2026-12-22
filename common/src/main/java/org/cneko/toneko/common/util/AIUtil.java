package org.cneko.toneko.common.util;

import org.cneko.ai.core.AIException;
import org.cneko.ai.core.AIHistory;
import org.cneko.ai.core.AIHistory.Content;
import org.cneko.ai.core.AIRequest;
import org.cneko.ai.core.AIResponse;
import org.cneko.ai.core.AIStreamException;
import org.cneko.ai.util.FileStorageUtil;
import org.cneko.toneko.common.mod.ai.AIServiceConfig;
import org.cneko.toneko.common.mod.ai.StreamingActionCleaner;
import org.cneko.toneko.common.mod.ai.actions.NekoActionExecutor;
import org.cneko.toneko.common.mod.ai.actions.NekoActionParser;
import org.cneko.toneko.common.mod.ai.provider.AIServiceProvider;
import org.cneko.toneko.common.mod.ai.provider.AIServiceProviderRegistry;
import org.cneko.toneko.common.mod.util.PlayerUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.cneko.toneko.common.Bootstrap.LOGGER;

public class AIUtil {
    private static final ExecutorService executor = Executors.newFixedThreadPool(100, r -> {
        Thread thread = new Thread(r);
        thread.setDaemon(true); // 将线程设为守护线程
        return thread;
    });
    /** 心跳/定时任务专用调度器（Player2 健康检查重试） */
    private static final ScheduledExecutorService scheduledExecutor = Executors.newScheduledThreadPool(1, r -> {
        Thread thread = new Thread(r);
        thread.setDaemon(true);
        return thread;
    });
    private static final int REQUEST_TIMEOUT = 60;
    /** 记录每个玩家上次发起 AI 请求的时间（毫秒），用于频率限制 */
    private static final Map<UUID, Long> lastRequestTime = new ConcurrentHashMap<>();
    /**
     * 共享会话 ID：所有玩家共用一份猫娘历史（记忆互通），
     * 历史消息以 [说话人] 前缀标注，模型能区分谁说了什么。
     */
    public static final String SESSION_ID = "shared";

    /** 配置缺失告警限流：同一原因 60s 内只打一条日志，避免每个 tick / 每次事件都刷屏 */
    private static final long CONFIG_WARN_INTERVAL_MS = 60_000L;
    private static final AtomicReference<String> lastConfigProblem = new AtomicReference<>(null);
    private static final AtomicLong lastConfigWarnAt = new AtomicLong(0L);

    public static void init(){
        // 向 Player2（Elefant）发送一个简单的get请求，发现本地 AI 服务
        if (!ConfigUtil.isAIEnabled()) {
            checkElefantOnce();
        }
        // 每 60s：未启用时重试健康检查（Player2 后启动也能自动接入）；
        // 已启用 Player2 时发送心跳（官方要求，Player2 据此累计活跃分钟数）
        scheduledExecutor.scheduleWithFixedDelay(() -> {
            if (!ConfigUtil.isAIEnabled()) {
                checkElefantOnce();
            } else if (isPlayer2Service()) {
                heartbeat();
            }
        }, 0, 60, TimeUnit.SECONDS);
    }

    /** 当前 AI/TTS 服务是否为 Player2（只有 Player2 需要/接受心跳） */
    private static boolean isPlayer2Service() {
        return "player2".equalsIgnoreCase(ConfigUtil.getAIService())
                || "player2".equalsIgnoreCase(ConfigUtil.CONFIG.getStringOr("ai.tts.service", ""));
    }

    /**
     * Player2 心跳：每 60s 一次 GET /v1/health（带 player2-game-key 来源标记 + Bearer p2Key）。
     * 与官方 chatclef 一致——Player2 按心跳累计"AI 使用分钟数"，
     * 只发 chat/completions 而不心跳的话统计不会增长。失败静默（仅 debug）。
     * <p>
     * 注意：心跳取 p2Key 必须用安静模式——本地 login 失败（App 未启动/未授权）
     * 不允许自动发起云端授权流程，否则玩家会被反复弹出验证请求。
     */
    private static void heartbeat() {
        Map<String, String> headers = new HashMap<>(TTSUtil.player2Headers());
        Player2Auth.getP2KeyQuiet().ifPresent(key -> headers.put("Authorization", "Bearer " + key));
        new HttpClient().sendGet(TTSUtil.baseUrl() + "/v1/health", null, headers, String.class)
                .whenComplete((resp, ex) -> {
                    if (ex != null) {
                        LOGGER.debug("[Player2] heartbeat failed: {}", ex.getMessage());
                    }
                });
    }

    /**
     * 探测本地 Player2 服务：通了就自动启用 AI（player2 provider + TTS）。
     * 注意用 127.0.0.1（文档明确 localhost 有 IPv6 冲突），端口走 TTSUtil 解析
     * （Player2 端口被占用时会自动换端口，写 api.port 文件）。
     * Player2Provider 每次请求动态解析端口，因此无需写死 base_url。
     * <p>
     * 只在用户"从未配置过 AI"（enable=false 且 service 还是默认值 neko）时才自动启用，
     * 避免覆盖用户的显式选择——否则用户手动关掉 AI 或换服务商后，60s 内又会被强制改回 player2。
     * p2Key 预取同样使用安静模式，探测服务不应触发云端授权弹窗。
     */
    private static void checkElefantOnce() {
        executor.submit(() -> {
            HttpClient client = new HttpClient();
            var response = client.sendGet(TTSUtil.baseUrl() + "/v1/health", null, TTSUtil.player2Headers(), String.class);
            response.whenComplete((response1, throwable) -> {
                boolean canUseElefant = throwable == null;
                // 用户显式配置过 AI（启用过其他服务商、或手动关闭过）就不自动改配置
                boolean untouchedByUser = !ConfigUtil.isAIEnabled()
                        && "neko".equalsIgnoreCase(ConfigUtil.getAIService());
                if (canUseElefant && untouchedByUser) {
                    ConfigUtil.CONFIG.set("ai.service", "player2");
                    ConfigUtil.CONFIG.set("ai.enable", true);
                    ConfigUtil.CONFIG.set("ai.tts.enable", true);
                    ConfigUtil.CONFIG.set("ai.tts.service", "player2");
                    // Player2 使用用户自选的默认模型，模型留空
                    ConfigUtil.CONFIG.set("ai.model", "");
                    ConfigUtil.CONFIG.save();
                    LOGGER.info("Found Player2 running, set AI provider to player2 ({})", TTSUtil.baseUrl());
                    // 安静预取 p2Key：已授权则直接可用；未授权也不打扰玩家
                    // （真正发 AI 请求时才会走完整授权流程）
                    Player2Auth.getP2KeyQuiet();
                }
            });
            response.join();
        });
    }

    /**
     * Map legacy service names to new provider IDs.
     */
    private static String resolveProviderId(String service) {
        if (service == null || service.isEmpty()) return null;

        // If the provider is registered directly, use it（如 player2 现在是一等 provider）
        if (AIServiceProviderRegistry.hasProvider(service)) {
            return service.toLowerCase();
        }
        // Legacy aliases
        if (service.equalsIgnoreCase("elefant")) {
            return "custom";
        }
        // If it's a URL, use the custom provider
        if (service.startsWith("http://") || service.startsWith("https://")) {
            return "custom";
        }
        // Not found
        return null;
    }

    /**
     * 发起一次真实 AI 请求所必需的最小配置是否齐备。
     * <p>
     * 主动发言、事件发言（玩家死亡、猫娘化作幽灵、猫娘间接话、交配请求等）
     * 这类"非玩家主动发起"的入口必须先过这一关：没配好 AI 时既不发网络请求，
     * 也不会把请求失败的文案当成猫娘说的话广播出去。
     */
    public static boolean isConfigured() {
        return getConfigProblem() == null;
    }

    /**
     * 返回当前无法发起请求的具体原因（英文，用于日志与命令提示）；null 表示配置可用。
     * 判定口径与 {@link #sendMessage} 构造请求时一致：
     * 总开关打开 → 服务商可解析 → 需要 Key 的服务商 Key 非空。
     */
    public static String getConfigProblem() {
        if (!ConfigUtil.isAIEnabled()) {
            return "AI is disabled (ai.enable = false)";
        }
        String rawService = ConfigUtil.getAIService();
        String providerId = resolveProviderId(rawService);
        if (providerId == null) {
            return "unsupported AI service: " + rawService;
        }
        AIServiceProvider provider = AIServiceProviderRegistry.get(providerId);
        if (provider == null) {
            return "AI provider not registered: " + providerId;
        }
        // 本地服务（ollama / player2 / 自定义地址）允许无 Key，云端服务商必须有 Key
        if (provider.requiresApiKey() && ConfigUtil.resolveAIKey(providerId).isEmpty()) {
            return "missing API key for provider " + providerId
                    + " (set ai.key or ai.providers." + providerId + ".key)";
        }
        return null;
    }

    /** 配置缺失告警：同一原因 60 秒内只警告一次 */
    private static void warnConfigProblem(String problem) {
        long now = System.currentTimeMillis();
        if (problem.equals(lastConfigProblem.get()) && now - lastConfigWarnAt.get() < CONFIG_WARN_INTERVAL_MS) {
            return;
        }
        lastConfigProblem.set(problem);
        lastConfigWarnAt.set(now);
        LOGGER.warn("[AI] request skipped, AI is not configured: {} — see {}", problem, ConfigUtil.AI_URL);
    }

    /**
     * Parse a legacy custom URL into host, port, endpoint, and tls components.
     * endpoint 语义与 OpenAI SDK 一致：路径为空或 "/" 时用默认端点，
     * 其他路径自动拼接 "/chat/completions"（除非已是完整端点）。
     */
    private static ParsedUrl parseLegacyUrl(String url) {
        ParsedUrl result = new ParsedUrl();
        if (url.startsWith("http://")) {
            url = url.substring("http://".length());
            result.tls = false;
        } else if (url.startsWith("https://")) {
            url = url.substring("https://".length());
            result.tls = true;
        }
        String[] hostPortAndPath = url.split("/", 2);
        String hostPortSection = hostPortAndPath[0];
        String path = hostPortAndPath.length > 1 ? "/" + hostPortAndPath[1] : "";
        path = path.replaceAll("/+$", "");
        if (path.isEmpty() || path.equals("/")) {
            result.endpoint = "/v1/chat/completions";
        } else if (path.endsWith("/chat/completions") || path.endsWith("/messages") || path.endsWith("/generateContent")) {
            result.endpoint = path; // 完整端点，原样使用
        } else {
            result.endpoint = path + "/chat/completions";
        }

        int colonIndex = hostPortSection.indexOf(':');
        if (colonIndex != -1) {
            result.host = hostPortSection.substring(0, colonIndex);
            try {
                result.port = Integer.parseInt(hostPortSection.substring(colonIndex + 1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid port number in URL: " + url);
            }
        } else {
            result.host = hostPortSection;
            result.port = result.tls ? 443 : 80;
        }
        return result;
    }

    private static class ParsedUrl {
        String host;
        int port;
        String endpoint;
        boolean tls;
    }

    /**
     * 猫娘实体的 UUID 可能变化（重新生成、存档迁移等），持久 AI 存储 ID 保持不变。
     * 首次为猫娘生成持久 ID 时，把旧路径（当前 UUID）下的聊天记录迁移到新路径，
     * 避免历史对话丢失。目录结构：ai/data/&lt;猫娘存储ID&gt;/&lt;玩家UUID&gt;.json
     */
    public static void migrateNekoStorage(String oldStorageId, String newStorageId) {
        try {
            Path base = Paths.get(FileStorageUtil.getBasePath());
            Path oldDir = base.resolve(oldStorageId);
            Path newDir = base.resolve(newStorageId);
            if (Files.isDirectory(oldDir) && !Files.isDirectory(newDir)) {
                Files.move(oldDir, newDir);
                LOGGER.info("Migrated AI chat history from {} to {}", oldStorageId, newStorageId);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to migrate AI chat history from {} to {}: {}", oldStorageId, newStorageId, e.getMessage());
        }
    }

    /**
     * @param nekoStorageId 猫娘的持久存储 ID（使用 {@code neko.getAIStorageId()}），
     *                      而非实体 UUID —— 实体 UUID 变化时聊天记录仍能对应
     */
    public static void sendMessage(String nekoStorageId, UUID userUuid, String prompt, String message, MessageCallback callback){
        sendMessage(nekoStorageId, userUuid, prompt, message, callback, false, null);
    }

    /**
     * @param ignoreCooldown 跳过冷却检查：用于同一条玩家消息触发的多只猫娘批次
     *                       （第一只正常检查并计时，其余跳过，避免同批请求被冷却拦截）
     */
    public static void sendMessage(String nekoStorageId, UUID userUuid, String prompt, String message, MessageCallback callback, boolean ignoreCooldown){
        sendMessage(nekoStorageId, userUuid, prompt, message, callback, ignoreCooldown, null);
    }

    /**
     * @param ignoreCooldown 跳过冷却检查（见重载说明）
     * @param historyPrefix  保存历史时的自定义前缀（替代默认的 [说话人] 前缀）。
     *                       用于猫娘主动发言/内部触发消息，例如 "[提示]对Steve："，
     *                       让模型在历史中区分"提示"与真实玩家发言；null 使用默认前缀
     */
    public static void sendMessage(String nekoStorageId, UUID userUuid, String prompt, String message, MessageCallback callback, boolean ignoreCooldown, String historyPrefix){
        // 配置不完整时直接短路：不发网络请求、不写历史，只回一条明确的提示，
        // 避免把"服务器繁忙"当成猫娘的回答（玩家死亡发言曾踩过这个坑）
        String configProblem = getConfigProblem();
        if (configProblem != null) {
            warnConfigProblem(configProblem);
            callback.execute(new AIResponse(LanguageUtil.translatable("misc.toneko.ai.not_configured"), 400));
            return;
        }

        // 同一玩家的请求冷却（防刷屏消耗API额度），配置为0或负数时禁用
        if (!ignoreCooldown) {
            long cooldownMs = ConfigUtil.getAICooldown() * 1000L;
            if (cooldownMs > 0) {
                long now = System.currentTimeMillis();
                Long last = lastRequestTime.get(userUuid);
                if (last != null && now - last < cooldownMs) {
                    callback.execute(new AIResponse(LanguageUtil.translatable("misc.toneko.ai.cooldown"), 429));
                    return;
                }
                lastRequestTime.put(userUuid, now);
            }
        }

        final boolean debug = ConfigUtil.isAIDebugEnabled();
        final long startTime = System.currentTimeMillis();
        final String msgSnippet = message.length() > 80 ? message.substring(0, 80) + "..." : message;
        // 启用 AI 动作时，把动作说明拼到 prompt 末尾（让模型知道可以输出 JSON 动作）
        final String fullPrompt = ConfigUtil.isAIActionsEnabled()
                ? prompt + "\n" + NekoActionExecutor.actionGuide()
                : prompt;
        // 说话人名字（共享会话历史标注用）：入口在主线程解析，玩家离线时用 UUID 缩写兜底
        String resolvedSpeaker;
        try {
            net.minecraft.world.entity.player.Player speaker = PlayerUtil.getPlayerByUUID(userUuid);
            resolvedSpeaker = speaker != null ? speaker.getName().getString() : userUuid.toString().substring(0, 8);
        } catch (Exception e) {
            resolvedSpeaker = userUuid.toString().substring(0, 8);
        }
        final String speakerName = resolvedSpeaker;

        // 回调幂等保护：正常完成、失败、超时兜底三者只会触发一次真实回调，
        // 防止超时兜底响应后，迟到的请求结果再重复回调一次
        final AtomicBoolean responded = new AtomicBoolean(false);
        final MessageCallback guardedCallback = new MessageCallback() {
            @Override
            public void execute(AIResponse response) {
                if (responded.compareAndSet(false, true)) {
                    callback.execute(response);
                }
            }
        };
        var future = executor.submit(()->{
            try{
                String rawService = ConfigUtil.getAIService();
                String providerId = resolveProviderId(rawService);

                if (providerId == null) {
                    LOGGER.warn("Unsupported AI service: {}, please read the docs: https://s.cneko.org/toNekoAI", rawService);
                    guardedCallback.execute(new AIResponse("Unsupported AI service: " + rawService + ", please read the docs: https://s.cneko.org/toNekoAI", 400));
                    return;
                }

                AIServiceProvider provider = AIServiceProviderRegistry.get(providerId);
                if (provider == null) {
                    LOGGER.warn("AI provider not found: {}", providerId);
                    guardedCallback.execute(new AIResponse("AI provider not found: " + providerId, 400));
                    return;
                }

                // Build config
                AIServiceConfig serviceConfig;
                if (rawService.startsWith("http://") || rawService.startsWith("https://")) {
                    ParsedUrl parsed = parseLegacyUrl(rawService);
                    serviceConfig = AIServiceConfig.builder("custom")
                            .apiKey(ConfigUtil.getAIKey())
                            .model(ConfigUtil.getAIModel())
                            .host(parsed.host)
                            .port(parsed.port)
                            .endpoint(parsed.endpoint)
                            .tls(parsed.tls)
                            .prompt(fullPrompt)
                            .showThink(ConfigUtil.isAIShowThink())
                            .build();
                    provider = AIServiceProviderRegistry.get("custom");
                } else {
                    serviceConfig = ConfigUtil.buildAIServiceConfig(providerId);
                    serviceConfig = AIServiceConfig.builder(providerId)
                            .apiKey(serviceConfig.getApiKey())
                            .model(serviceConfig.getModel())
                            .host(serviceConfig.getHost())
                            .port(serviceConfig.getPort())
                            .endpoint(serviceConfig.getEndpoint())
                            .tls(serviceConfig.isTls())
                            .proxy(serviceConfig.getProxy())
                            .prompt(fullPrompt)
                            .showThink(ConfigUtil.isAIShowThink())
                            .build();
                }

                if (debug) {
                    String keyPreview = serviceConfig.getApiKey().isEmpty() ? "(none)"
                            : serviceConfig.getApiKey().substring(0, Math.min(8, serviceConfig.getApiKey().length())) + "***";
                    LOGGER.info("[AI-DEBUG] >>> REQUEST | provider={} model={} host={}:{} endpoint={} tls={} key={} msg({}c)=\"{}\"",
                            providerId, serviceConfig.getModel(),
                            serviceConfig.getHost(), serviceConfig.getPort(), serviceConfig.getEndpoint(),
                            serviceConfig.isTls(), keyPreview, msgSnippet.length(), msgSnippet);
                }

                String uuidStr = nekoStorageId;
                // 共享会话：所有玩家共用一份历史（记忆互通），消息带说话人前缀
                String userUuidStr = SESSION_ID;

                // NekoAI v0.2.0: AIRequest 只承载对话内容，会话存储由调用方负责
                AIHistory history = FileStorageUtil.readConversation(uuidStr, userUuidStr);
                // 长对话自动总结：历史达到最大会话长度时，把最早的对话总结为一条摘要（保留关键信息）
                history = summarizeHistory(uuidStr, userUuidStr, history);
                // 按配置的最大会话长度裁剪历史（保留最近N条），并写回文件控制存储大小
                history = trimHistory(uuidStr, userUuidStr, history);
                AIRequest request = new AIRequest.Builder()
                        .query(message)
                        .prompt(fullPrompt)
                        .history(history)
                        .build();

                AIResponse response = provider.processRequest(serviceConfig, request);

                long elapsed = System.currentTimeMillis() - startTime;

                if (response == null) {
                    LOGGER.warn("[AI-DEBUG] <<< NULL | provider={} time={}ms - AI provider returned null response", providerId, elapsed);
                    guardedCallback.execute(new AIResponse("AI service returned no response.", 500));
                    return;
                }

                if (!response.isSuccess()){
                    if (debug) {
                        LOGGER.warn("[AI-DEBUG] <<< FAILED | provider={} code={} time={}ms response=\"{}\"",
                                providerId, response.getCode(), elapsed,
                                response.getResponse() != null ? response.getResponse().substring(0, Math.min(200, response.getResponse().length())) : "(null)");
                    }
                    guardedCallback.execute(new AIResponse("服务器繁忙，请稍后再试。", response.getCode()));
                    return;
                }

                // 保存对话历史（统一由调用方落盘，所有 provider 一致）：
                // 存剥离动作 JSON 后的文本——动作已在响应处理时执行，历史只留对话内容，
                // 避免 ```json 块显示在聊天屏，也避免动作块作为上下文回喂模型诱导其继续输出动作
                // 主动发言/内部触发消息用自定义前缀（如 [提示]对X：），普通玩家消息用 [说话人] 前缀
                // 猫娘回复加 [对X] 标记：聊天屏据此过滤出"当前玩家与猫娘的对话"（模型上下文同理受益）
                String historyMsg = historyPrefix != null
                        ? historyPrefix + message
                        : "[" + speakerName + "] " + message;
                // 回复里模型自带的 [对X] 多个合并为一个；已以 [对X] 开头时不重复加系统前缀
                String replyText = cleanReplyPrefixes(stripActions(response.getResponse()));
                if (!replyText.startsWith("[对")) {
                    replyText = "[对" + speakerName + "] " + replyText;
                }
                FileStorageUtil.saveConversation(uuidStr, userUuidStr, historyMsg, replyText);

                if (debug) {
                    String respPreview = response.getResponse();
                    if (respPreview != null && respPreview.length() > 150) {
                        respPreview = respPreview.substring(0, 150) + "...";
                    }
                    LOGGER.info("[AI-DEBUG] <<< SUCCESS | provider={} code={} time={}ms resp({}c)=\"{}\"",
                            providerId, response.getCode(), elapsed,
                            response.getResponse() != null ? response.getResponse().length() : 0,
                            respPreview);
                }
                guardedCallback.execute(response);
            }catch (AIException e){
                // 库层统一错误：超时/认证/限流/网络/解析等
                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.warn("[AI-DEBUG] <<< AI ERROR | type={} code={} time={}ms error=\"{}\"",
                        e.getType(), e.getStatusCode(), elapsed, e.getMessage());
                if (debug) {
                    LOGGER.error("[AI-DEBUG] AI exception details:", e);
                }
                guardedCallback.execute(new AIResponse("服务器繁忙，请稍后再试。",
                        e.getStatusCode() != 0 ? e.getStatusCode() : 500));
            }catch (Exception e){
                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.warn("[AI-DEBUG] <<< EXCEPTION | time={}ms error=\"{}\"", elapsed, e.toString());
                if (debug) {
                    LOGGER.error("[AI-DEBUG] Exception details:", e);
                }
                guardedCallback.execute(new AIResponse("AI request failed: " + e.getMessage(), 500));
            }
        });

        // 设置超时机制
        executor.submit(() -> {
            try {
                future.get(REQUEST_TIMEOUT, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
                LOGGER.warn("[AI-DEBUG] <<< TIMEOUT | exceeded {}s for msg=\"{}\"", REQUEST_TIMEOUT, msgSnippet);
                // 超时也必须通知调用方，否则玩家消息石沉大海（幂等保护保证不会与迟到结果重复回调）
                guardedCallback.execute(new AIResponse("AI request timed out.", 504));
            } catch (Exception e) {
                LOGGER.error("Unexpected error during message sending task.", e);
            }
        });
    }


    /** Text only. No dialogue history, action execution, or TTS for a keepsake. */
    public static CompletableFuture<String> christmasGreeting(String prompt) {
        if (!ConfigUtil.isAIProactiveEnabled() || !isConfigured()) return CompletableFuture.completedFuture("");
        return CompletableFuture.supplyAsync(() -> {
            try {
                String id = resolveProviderId(ConfigUtil.getAIService());
                if (id == null) return "";
                var provider = AIServiceProviderRegistry.get(id);
                if (provider == null) return "";
                var request = new AIRequest.Builder().query(prompt).build();
                var response = provider.processRequest(ConfigUtil.buildAIServiceConfig(id), request);
                if (response == null || !response.isSuccess() || response.getResponse() == null) return "";
                return removeReplyPrefixes(stripActions(response.getResponse()));
            } catch (Exception ignored) {
                return "";
            }
        }, executor).completeOnTimeout("", 15, TimeUnit.SECONDS);
    }

    /**
     * 长对话自动总结：当历史条数达到最大会话长度（ai.max_history）时，
     * 把最早的 N 条（ai.summary.count）对话发送给 AI 总结为一条摘要，
     * 替换进历史并写回文件。例如 max_history=70、count=50 时：
     * 70 条历史 → 1 条摘要 + 保留后 20 条。
     * 总结失败时静默跳过，不阻塞本次请求。
     */
    private static AIHistory summarizeHistory(String nekoStorageId, String userUuidStr, AIHistory history) {
        if (!ConfigUtil.isAISummaryEnabled() || history == null) return history;
        int maxHistory = ConfigUtil.getAIMaxHistory();
        int count = ConfigUtil.getAISummaryCount();
        List<Content> contents = history.getContents();
        if (maxHistory <= 0 || count < 2 || contents.size() < maxHistory) return history;

        List<Content> toSummarize = new ArrayList<>(contents.subList(0, Math.min(count, contents.size())));
        String summary = requestSummary(toSummarize);
        if (summary == null || summary.isEmpty()) return history;

        // 新历史 = 摘要 + 剩余对话
        List<Content> remaining = contents.size() > count
                ? new ArrayList<>(contents.subList(count, contents.size()))
                : new ArrayList<>();
        List<Content> newContents = new ArrayList<>();
        newContents.add(Content.create(Content.Role.USER,
                LanguageUtil.translatable("misc.toneko.ai.summary.prefix") + summary));
        newContents.addAll(remaining);
        history.setContents(newContents);

        // 写回存储文件
        try {
            Path file = Paths.get(FileStorageUtil.getBasePath(), nekoStorageId, userUuidStr + ".json");
            Files.writeString(file, history.toJson());
            LOGGER.info("[AI-SUMMARY] summarized {} messages for {}", count, userUuidStr);
        } catch (IOException e) {
            LOGGER.warn("Failed to save summarized AI history for {}: {}", userUuidStr, e.getMessage());
        }
        return history;
    }

    /**
     * 请求 AI 对指定对话片段生成摘要（使用当前配置的 provider，不保存到会话历史）。
     */
    private static String requestSummary(List<Content> toSummarize) {
        try {
            String providerId = resolveProviderId(ConfigUtil.getAIService());
            if (providerId == null) return null;
            AIServiceProvider provider = AIServiceProviderRegistry.get(providerId);
            if (provider == null) return null;
            AIServiceConfig serviceConfig = ConfigUtil.buildAIServiceConfig(providerId);

            // 把对话片段按角色拼成文本
            StringBuilder sb = new StringBuilder();
            for (Content c : toSummarize) {
                String role = c.getRole() == Content.Role.MODEL
                        ? LanguageUtil.translatable("misc.toneko.ai.summary.role.neko")
                        : LanguageUtil.translatable("misc.toneko.ai.summary.role.player");
                String text = c.getParts() != null
                        ? c.getParts().stream().map(Content.Part::getText).reduce("", String::concat)
                        : "";
                sb.append(role).append(": ").append(text).append('\n');
            }

            AIRequest request = new AIRequest.Builder()
                    .query(LanguageUtil.translatable("misc.toneko.ai.summary.prompt") + "\n" + sb)
                    .build();
            AIResponse response = provider.processRequest(serviceConfig, request);
            if (response != null && response.isSuccess()) {
                return response.getResponse().trim();
            }
            LOGGER.warn("[AI-SUMMARY] request failed: code={}",
                    response != null ? response.getCode() : "null");
        } catch (Exception e) {
            LOGGER.warn("[AI-SUMMARY] exception: {}", e.toString());
        }
        return null;
    }

    /**
     * 按配置的最大会话长度裁剪历史：保留最近 N 条消息，超出部分移除，
     * 并把裁剪结果写回存储文件（同时控制请求体与文件大小）。
     * 配置为 0 或负数时不裁剪。
     */
    private static AIHistory trimHistory(String nekoStorageId, String userUuidStr, AIHistory history) {
        int maxCount = ConfigUtil.getAIMaxHistory();
        if (maxCount <= 0 || history == null) return history;
        List<Content> contents = history.getContents();
        if (contents.size() <= maxCount) return history;

        contents.subList(0, contents.size() - maxCount).clear();
        try {
            Path file = Paths.get(FileStorageUtil.getBasePath(), nekoStorageId, userUuidStr + ".json");
            Files.writeString(file, history.toJson());
        } catch (IOException e) {
            LOGGER.warn("Failed to trim AI history for {}: {}", userUuidStr, e.getMessage());
        }
        return history;
    }


    /**
     * 历史存储用文本：剥离动作 JSON 代码块。
     * 动作已在响应处理时执行，历史只留对话内容，避免 ```json 块
     * 显示在聊天屏/作为上下文回喂模型诱导其继续输出动作。
     * 与 {@link org.cneko.toneko.common.mod.client.screens.ChatWithNekoScreen}
     * 流式显示的清理语义一致（NekoActionParser 规则）。
     */
    private static String stripActions(String text) {
        return NekoActionParser.parse(text).cleanedText();
    }

    /** 模型误输出的 [对X] 标记（历史格式被模型模仿）；名字最长 16 字符、不含换行 */
    private static final java.util.regex.Pattern REPLY_PREFIX =
            java.util.regex.Pattern.compile("\\[对[^\\]\\n]{1,16}\\]\\s*");

    /**
     * 清理回复中模型自己输出的 [对X] 标记：多个合并为一个（保留第一个）。
     * 保存历史前调用——系统前缀之外，模型自带的 [对X] 至多保留一个，避免重复前缀。
     */
    public static String cleanReplyPrefixes(String text) {
        if (text == null || text.isEmpty()) return text;
        java.util.regex.Matcher m = REPLY_PREFIX.matcher(text);
        boolean first = true;
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            if (first) {
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(m.group()));
                first = false;
            } else {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 移除回复中所有 [对X] 标记（显示给玩家的文本不含内部格式标记） */
    public static String removeReplyPrefixes(String text) {
        if (text == null || text.isEmpty()) return text;
        return REPLY_PREFIX.matcher(text).replaceAll("");
    }

    @FunctionalInterface
    public interface MessageCallback {
        void execute(AIResponse message);
    }

    /**
     * 流式响应回调：三个阶段按序调用（onChunk 可能多次，然后 onFinished 或 onError 之一）。
     * 回调在 AI 工作线程执行，Minecraft 世界/实体操作需自行切回服务器主线程。
     */
    public interface StreamCallback {
        /** 干净文本增量（动作 JSON 已被剥离，可直接展示；可为空串） */
        default void onChunk(String chunk) {}
        /** 完整响应（增量拼接后的全文，含 think；动作解析/历史保存基于此） */
        void onFinished(AIResponse full);
        /** 失败（冷却/连接/流中段/超时等），error 与现有错误 AIResponse 同构 */
        void onError(AIResponse error);
    }

    /**
     * 流式聊天入口（默认不忽略冷却、默认历史前缀）。
     * 与 {@link #sendMessage} 的区别：provider 流式能力可用时逐 chunk 回调 {@link StreamCallback#onChunk}，
     * 完成后回调 {@link StreamCallback#onFinished}（全文）；非流式 provider 自动回退为"单元素流"（一个 chunk + 立即完成），
     * 视觉与一次性显示一致。历史保存与动作解析始终基于完整原始文本。
     */
    public static void sendMessageStream(String nekoStorageId, UUID userUuid, String prompt, String message, StreamCallback callback){
        sendMessageStream(nekoStorageId, userUuid, prompt, message, callback, false, null);
    }

    /**
     * @param ignoreCooldown 跳过冷却检查（见 {@link #sendMessage} 重载说明）
     * @param historyPrefix  保存历史时的自定义前缀（如 "[提示]对Steve："），null 使用默认 [说话人] 前缀
     */
    public static void sendMessageStream(String nekoStorageId, UUID userUuid, String prompt, String message, StreamCallback callback, boolean ignoreCooldown, String historyPrefix){
        // 配置不完整时直接短路（与 sendMessage 同一口径），不建流、不发请求
        String configProblem = getConfigProblem();
        if (configProblem != null) {
            warnConfigProblem(configProblem);
            callback.onError(new AIResponse(LanguageUtil.translatable("misc.toneko.ai.not_configured"), 400));
            return;
        }

        // 同一玩家的请求冷却（防刷屏消耗API额度），配置为0或负数时禁用
        if (!ignoreCooldown) {
            long cooldownMs = ConfigUtil.getAICooldown() * 1000L;
            if (cooldownMs > 0) {
                long now = System.currentTimeMillis();
                Long last = lastRequestTime.get(userUuid);
                if (last != null && now - last < cooldownMs) {
                    callback.onError(new AIResponse(LanguageUtil.translatable("misc.toneko.ai.cooldown"), 429));
                    return;
                }
                lastRequestTime.put(userUuid, now);
            }
        }

        final boolean debug = ConfigUtil.isAIDebugEnabled();
        final long startTime = System.currentTimeMillis();
        final String msgSnippet = message.length() > 80 ? message.substring(0, 80) + "..." : message;
        // 启用 AI 动作时，把动作说明拼到 prompt 末尾（让模型知道可以输出 JSON 动作）
        final String fullPrompt = ConfigUtil.isAIActionsEnabled()
                ? prompt + "\n" + NekoActionExecutor.actionGuide()
                : prompt;
        // 说话人名字（共享会话历史标注用）：入口在主线程解析，玩家离线时用 UUID 缩写兜底
        String resolvedSpeaker;
        try {
            net.minecraft.world.entity.player.Player speaker = PlayerUtil.getPlayerByUUID(userUuid);
            resolvedSpeaker = speaker != null ? speaker.getName().getString() : userUuid.toString().substring(0, 8);
        } catch (Exception e) {
            resolvedSpeaker = userUuid.toString().substring(0, 8);
        }
        final String speakerName = resolvedSpeaker;
        final AtomicReference<Stream<AIResponse>> streamRef = new AtomicReference<>();

        var future = executor.submit(()->{
            try{
                String rawService = ConfigUtil.getAIService();
                String providerId = resolveProviderId(rawService);

                if (providerId == null) {
                    LOGGER.warn("Unsupported AI service: {}, please read the docs: https://s.cneko.org/toNekoAI", rawService);
                    callback.onError(new AIResponse("Unsupported AI service: " + rawService + ", please read the docs: https://s.cneko.org/toNekoAI", 400));
                    return;
                }

                AIServiceProvider provider = AIServiceProviderRegistry.get(providerId);
                if (provider == null) {
                    LOGGER.warn("AI provider not found: {}", providerId);
                    callback.onError(new AIResponse("AI provider not found: " + providerId, 400));
                    return;
                }

                // Build config
                AIServiceConfig serviceConfig;
                if (rawService.startsWith("http://") || rawService.startsWith("https://")) {
                    ParsedUrl parsed = parseLegacyUrl(rawService);
                    serviceConfig = AIServiceConfig.builder("custom")
                            .apiKey(ConfigUtil.getAIKey())
                            .model(ConfigUtil.getAIModel())
                            .host(parsed.host)
                            .port(parsed.port)
                            .endpoint(parsed.endpoint)
                            .tls(parsed.tls)
                            .prompt(fullPrompt)
                            .showThink(ConfigUtil.isAIShowThink())
                            .build();
                    provider = AIServiceProviderRegistry.get("custom");
                } else {
                    serviceConfig = ConfigUtil.buildAIServiceConfig(providerId);
                    serviceConfig = AIServiceConfig.builder(providerId)
                            .apiKey(serviceConfig.getApiKey())
                            .model(serviceConfig.getModel())
                            .host(serviceConfig.getHost())
                            .port(serviceConfig.getPort())
                            .endpoint(serviceConfig.getEndpoint())
                            .tls(serviceConfig.isTls())
                            .proxy(serviceConfig.getProxy())
                            .prompt(fullPrompt)
                            .showThink(ConfigUtil.isAIShowThink())
                            .build();
                }

                if (debug) {
                    String keyPreview = serviceConfig.getApiKey().isEmpty() ? "(none)"
                            : serviceConfig.getApiKey().substring(0, Math.min(8, serviceConfig.getApiKey().length())) + "***";
                    LOGGER.info("[AI-DEBUG] >>> REQUEST(stream) | provider={} model={} host={}:{} endpoint={} tls={} key={} msg({}c)=\"{}\"",
                            providerId, serviceConfig.getModel(),
                            serviceConfig.getHost(), serviceConfig.getPort(), serviceConfig.getEndpoint(),
                            serviceConfig.isTls(), keyPreview, msgSnippet.length(), msgSnippet);
                }

                String uuidStr = nekoStorageId;
                // 共享会话：所有玩家共用一份历史（记忆互通），消息带说话人前缀
                String userUuidStr = SESSION_ID;

                AIHistory history = FileStorageUtil.readConversation(uuidStr, userUuidStr);
                history = summarizeHistory(uuidStr, userUuidStr, history);
                history = trimHistory(uuidStr, userUuidStr, history);
                // 流式关键：.stream(true) 让库发送 stream:true 并解析 SSE 增量
                AIRequest request = new AIRequest.Builder()
                        .query(message)
                        .prompt(fullPrompt)
                        .history(history)
                        .stream(true)
                        .build();

                Stream<AIResponse> stream = provider.processStream(serviceConfig, request);
                streamRef.set(stream);

                StringBuilder rawFull = new StringBuilder();
                StringBuilder thinkFull = new StringBuilder();
                StreamingActionCleaner cleaner = new StreamingActionCleaner();
                try (stream) {
                    Iterator<AIResponse> it = stream.iterator();
                    while (it.hasNext()) {
                        AIResponse chunk = it.next();
                        if (chunk == null) continue;
                        String text = chunk.getResponse();
                        if (text != null && !text.isEmpty()) {
                            rawFull.append(text);
                            String clean = removeReplyPrefixes(cleaner.feed(text));
                            if (!clean.isEmpty()) callback.onChunk(clean);
                        }
                        String think = chunk.getThink();
                        if (think != null && !think.isEmpty()) thinkFull.append(think);
                    }
                } catch (AIStreamException e) {
                    // 流中段错误（断连/解析失败）：还原 AIException 走统一错误路径
                    throw e.getAIException();
                }
                String rest = cleaner.finish();
                if (!rest.isEmpty()) callback.onChunk(rest);

                long elapsed = System.currentTimeMillis() - startTime;

                if (rawFull.length() == 0) {
                    LOGGER.warn("[AI-DEBUG] <<< NULL | provider={} time={}ms - AI provider returned empty stream", providerId, elapsed);
                    callback.onError(new AIResponse("AI service returned no response.", 500));
                    return;
                }

                if (debug) {
                    String respPreview = rawFull.toString();
                    if (respPreview.length() > 150) {
                        respPreview = respPreview.substring(0, 150) + "...";
                    }
                    LOGGER.info("[AI-DEBUG] <<< SUCCESS | provider={} code=200 time={}ms resp({}c)=\"{}\"",
                            providerId, elapsed, rawFull.length(), respPreview);
                }

                // 保存对话历史（统一由调用方落盘）：存剥离动作 JSON 后的文本（与 sendMessage 一致），
                // 动作解析基于 rawFull 原文，已在 onFinished 由调用方执行
                // 猫娘回复加 [对X] 标记：聊天屏据此过滤出"当前玩家与猫娘的对话"
                String historyMsg = historyPrefix != null
                        ? historyPrefix + message
                        : "[" + speakerName + "] " + message;
                // 回复里模型自带的 [对X] 多个合并为一个；已以 [对X] 开头时不重复加系统前缀
                String replyText = cleanReplyPrefixes(stripActions(rawFull.toString()));
                if (!replyText.startsWith("[对")) {
                    replyText = "[对" + speakerName + "] " + replyText;
                }
                FileStorageUtil.saveConversation(uuidStr, userUuidStr, historyMsg, replyText);

                String think = thinkFull.length() > 0 ? thinkFull.toString() : null;
                callback.onFinished(new AIResponse(rawFull.toString(), think, 200));
            }catch (AIException e){
                // 库层统一错误：超时/认证/限流/网络/解析等（含流中段错误还原）
                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.warn("[AI-DEBUG] <<< AI ERROR | type={} code={} time={}ms error=\"{}\"",
                        e.getType(), e.getStatusCode(), elapsed, e.getMessage());
                if (debug) {
                    LOGGER.error("[AI-DEBUG] AI exception details:", e);
                }
                callback.onError(new AIResponse("服务器繁忙，请稍后再试。",
                        e.getStatusCode() != 0 ? e.getStatusCode() : 500));
            }catch (Exception e){
                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.warn("[AI-DEBUG] <<< EXCEPTION | time={}ms error=\"{}\"", elapsed, e.toString());
                if (debug) {
                    LOGGER.error("[AI-DEBUG] Exception details:", e);
                }
                callback.onError(new AIResponse("AI request failed: " + e.getMessage(), 500));
            }
        });

        // 设置超时机制：先关闭流（归还 HTTP 连接）再取消任务
        executor.submit(() -> {
            try {
                future.get(REQUEST_TIMEOUT, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                Stream<AIResponse> stream = streamRef.get();
                if (stream != null) {
                    try {
                        stream.close();
                    } catch (Exception ignored) {
                        // 挂起错误已在 onClose 时抛出，忽略
                    }
                }
                future.cancel(true);
                LOGGER.warn("[AI-DEBUG] <<< TIMEOUT | exceeded {}s for msg=\"{}\"", REQUEST_TIMEOUT, msgSnippet);
                callback.onError(new AIResponse("AI request timed out.", 500));
            } catch (Exception e) {
                LOGGER.error("Unexpected error during message sending task.", e);
            }
        });
    }

    /**
     * 播放语音：委托给 {@link TTSUtil#playTTS}（自动打断旧语音 + 动态端口发现）。
     * 保留此方法供旧调用方使用（客户端 TTS 接收处等）。
     */
    public static void playTTS(String text, String voice) {
        TTSUtil.playTTS(text, voice);
    }
}

package org.cneko.toneko.common.mod.events;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import org.cneko.toneko.common.mod.abilities.CauldronScentHandler;
import org.cneko.toneko.common.mod.abilities.CatnipAromaHandler;
import org.cneko.toneko.common.mod.abilities.CharmAffectionHandler;
import org.cneko.toneko.common.mod.abilities.ScentAreaHandler;
import org.cneko.toneko.common.mod.abilities.CharmBlushHandler;
import org.cneko.toneko.common.mod.abilities.ClimbWallHandler;
import org.cneko.toneko.common.mod.abilities.PounceHandler;
import org.cneko.toneko.common.mod.abilities.LegwearSagHandler;
import org.cneko.toneko.common.mod.abilities.ScentAccumulationHandler;
import org.cneko.toneko.common.mod.abilities.ScentDetectionHandler;
import org.cneko.toneko.common.mod.abilities.ScentEcologyHandler;
import org.cneko.toneko.common.mod.abilities.ScentNekoSniffHandler;
import org.cneko.toneko.common.mod.abilities.ScentWolfTrackingHandler;
import org.cneko.toneko.common.mod.abilities.WetnessHandler;
import org.cneko.toneko.common.mod.abilities.ZettaiRyouikiAuraHandler;
import org.cneko.toneko.common.mod.api.NekoLevelRegistry;
import org.cneko.toneko.common.mod.api.StompSessionManager;
import org.cneko.toneko.common.mod.api.events.WorldEvents;
import org.cneko.toneko.common.mod.ai.actions.NekoActionExecutor;
import org.cneko.toneko.common.mod.ai.proactive.NekoProactiveManager;
import org.cneko.toneko.common.mod.entities.INeko;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.items.NekoEnergyBatteryItem;
import org.cneko.toneko.common.mod.items.NekoEnergyBurstItem;
import org.cneko.toneko.common.mod.items.NineLivesCharmItem;
import org.cneko.toneko.common.mod.items.GuideBookItem;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.mail.MailService;
import org.cneko.toneko.common.mod.misc.Messaging;
import org.cneko.toneko.common.mod.quirks.ModQuirk;
import org.cneko.toneko.common.mod.util.EntityUtil;
import org.cneko.toneko.common.mod.util.TextUtil;
import org.cneko.toneko.common.mod.quirks.Quirk;
import org.cneko.toneko.common.util.AIUtil;
import org.cneko.toneko.common.util.ConfigUtil;
import org.cneko.toneko.common.util.LanguageUtil;

import java.util.List;
import org.cneko.toneko.common.util.LanguageUtil;

public class ToNekoEvents {
    public static void init() {
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            if (ConfigUtil.isChatEnable()) {
                CommonChatEvent.onChatMessage(message, sender, params);
                return false;
            }
                return true;
        });
        ServerPlayConnectionEvents.JOIN.register(ToNekoEvents::onPlayerJoin);
        ServerPlayConnectionEvents.DISCONNECT.register(ToNekoEvents::onPlayerQuit);
        UseEntityCallback.EVENT.register(CommonPlayerInteractionEvent::useEntity);
        UseBlockCallback.EVENT.register(CommonPlayerInteractionEvent::useBlock);
        AttackBlockCallback.EVENT.register((player, level, hand, pos, face) ->
                CommonPlayerInteractionEvent.guardTreasury(player, level, pos));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(CommonPlayerInteractionEvent::onDamage);
        // 扑跃加成：首次近战命中后结束。放在伤害结算之后，保证这一下能吃到 +6；
        // 只认直接造成伤害的实体，弓箭/投掷物（directEntity 是弹射物）不消耗。
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (blocked || damageTaken <= 0) return;
            if (source.getEntity() instanceof ServerPlayer attacker
                    && source.getDirectEntity() == attacker) {
                PounceHandler.consumeDamageBonus(attacker);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof INeko || !(entity instanceof Monster)) return;
            Entity killer = source.getEntity();
            if (killer instanceof INeko neko && neko.isNeko()) {
                double xp = Math.max(1, entity.getMaxHealth() / 2.0);
                NekoLevelRegistry.combat().addRaw(neko, xp);
            }
        });
        // 被踩者死亡：清理踩踏会话，避免其姿态被强制保持
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> StompSessionManager.onTargetDeath(entity));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            // 玩家死亡：附近猫娘（主人优先）触发一次 AI 发言
            if (entity instanceof ServerPlayer player) {
                triggerNekoMourn(player);
            }
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) {
                return NineLivesCharmItem.tryPreventDeath(player, source);
            }
            return true;
        });
        AttackEntityCallback.EVENT.register(CommonPlayerInteractionEvent::onAttackEntity);
        ServerTickEvents.START_SERVER_TICK.register(CommonPlayerEvent::startTick);
        ServerTickEvents.START_SERVER_TICK.register(NekoEnergyBurstItem::tickComboBossBars);
        ServerTickEvents.START_SERVER_TICK.register(NekoEnergyBatteryItem::dischargeAllPlayers);
        ServerTickEvents.START_SERVER_TICK.register(ClimbWallHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(PounceHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(CatnipAromaHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ZettaiRyouikiAuraHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(LegwearSagHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(CharmAffectionHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(CharmBlushHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(WetnessHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(CauldronScentHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentAreaHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentAccumulationHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentNekoSniffHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentDetectionHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentWolfTrackingHandler::onServerTick);
        ServerTickEvents.START_SERVER_TICK.register(ScentEcologyHandler::onServerTick);
        ServerLevelEvents.UNLOAD.register(CommonWorldEvent::onWorldUnLoad);
        WorldEvents.ON_WEATHER_CHANGE.register(CommonWorldEvent::onWeatherChange);
        EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
            CommonPlayerEvent.startSleep(entity, pos);
            if (entity instanceof INeko neko && neko.isNeko()) {
                NekoLevelRegistry.homestead().addRaw(neko, 50.0);
            }
        });
        EntitySleepEvents.STOP_SLEEPING.register(CommonPlayerEvent::stopSleep);
        NekoMultiToolEvents.init();
        // TODO: Fabric API 26.2 已移除 TradeOfferHelper；农民村民出售猫薄荷种子的
        // 交易需要改用 Minecraft 26.x 的 TradeSet / 数据包注册后恢复。
    }

    /**
     * 玩家死亡时，附近猫娘（该玩家的主人猫娘优先，否则最近）触发一次 AI 发言；
     * 概率开关 ai.proactive.trigger.player_death.chance（0 = 关闭）。
     */
    private static void triggerNekoMourn(ServerPlayer player) {
        // AI 没配置好就不触发：否则每次死亡都会发起一次必然失败的请求，
        // 失败的提示文案还会被当成猫娘的话广播出去
        if (!AIUtil.isConfigured()) return;
        float chance = NekoProactiveManager.getChance("player_death");
        if (chance <= 0 || player.getRandom().nextFloat() >= chance) return;
        Level level = player.level();
        // 16 格内猫娘：主人关系优先，其次最近（findNekoEntitiesInRange 含幽灵猫娘）
        List<NekoEntity> nekos = EntityUtil.findNekoEntitiesInRange(player, level, 16);
        NekoEntity chosen = nekos.stream()
                .filter(n -> n.hasOwner(player.getUUID()))
                .findFirst()
                .orElse(nekos.stream().findFirst().orElse(null));
        if (chosen == null) return;

        // 主人死亡 vs 普通玩家死亡：只陈述事实，不写死情绪——说什么由 AI 根据自身人设自由决定；
        // 发言广播到 64 格内（消息无目标）；文案本地化
        boolean isOwner = chosen.hasOwner(player.getUUID());
        String message = LanguageUtil.translatable(isOwner
                        ? "misc.toneko.ai.player_death.owner"
                        : "misc.toneko.ai.player_death.other",
                new Object[]{player.getName().getString()});
        String hintPrefix = LanguageUtil.translatable("misc.toneko.ai.history.hint",
                new Object[]{player.getName().getString()});
        final NekoEntity neko = chosen;

        AIUtil.sendMessage(neko.getAIStorageId(), player.getUUID(),
                neko.generateAIPrompt(player), message, response -> {
            player.level().getServer().execute(() -> {
                if (neko.isRemoved()) return;
                String displayText = NekoActionExecutor.process(neko, player, response.getResponse());
                Messaging.sendNekoChatInRange(neko, neko, displayText, 64.0);
            });
        }, true, hintPrefix);
    }



    public static void onPlayerJoin(ServerGamePacketListenerImpl serverPlayNetworkHandler, PacketSender sender, MinecraftServer server) {
        ServerPlayer player = serverPlayNetworkHandler.getPlayer();

        INeko nekoPlayer = (INeko) player;
        giveGuideBookOnJoin(player, nekoPlayer);
        MailService.onPlayerJoin(player);

        if(((INeko) player).isNeko()){
            // 修复quirks
            ((INeko) player).fixQuirks();
            String name = TextUtil.getPlayerName(player);
            for (Quirk quirk : ((INeko) player).getQuirks()){
                if (quirk instanceof ModQuirk mq){
                    mq.onJoin((INeko) player);
                }
            }
            // Welcome broadcast
            if (ConfigUtil.isWelcomeMessageEnabled()) {
                String nick = ((INeko) player).getNickName().isEmpty() ? name : ((INeko) player).getNickName();
                String msg = ConfigUtil.getWelcomeMessage().replace("%s", nick);
                server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
            }
        }
    }

    /** 每个存档每人只发一次，背包满时下次加入再尝试。 */
    private static void giveGuideBookOnJoin(ServerPlayer player, INeko nekoPlayer) {
        if (!ConfigUtil.isGuideBookAutoGiveEnabled() || nekoPlayer.hasReceivedGuideBook()) {
            return;
        }
        if (hasOurGuideBook(player)) {
            nekoPlayer.setReceivedGuideBook(true);
            return;
        }
        if (player.getInventory().getFreeSlot() < 0) {
            return;
        }
        ItemStack guideBook = GuideBookItem.createGuideBookStack();
        if (!guideBook.isEmpty() && player.getInventory().add(guideBook)) {
            nekoPlayer.setReceivedGuideBook(true);
        }
    }

    /** 玩家背包（含副手/装备栏）里是否已经有本模组的猫猫手册 */
    private static boolean hasOurGuideBook(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (GuideBookItem.isOurGuideBook(player.getInventory().getItem(i))) {
                return true;
            }
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (GuideBookItem.isOurGuideBook(player.getItemBySlot(slot))) {
                return true;
            }
        }
        return false;
    }

    public static void onPlayerQuit(ServerGamePacketListenerImpl serverPlayNetworkHandler, MinecraftServer server) {
        ServerPlayer player = serverPlayNetworkHandler.getPlayer();
        // 清理踩踏会话：若该玩家正在踩别人，恢复被踩者姿态
        StompSessionManager.onPlayerQuit(player);
        if(((INeko) player).isNeko()){
            String name = TextUtil.getPlayerName(player);
        }
    }



}

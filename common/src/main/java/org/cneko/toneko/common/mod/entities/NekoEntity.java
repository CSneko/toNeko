package org.cneko.toneko.common.mod.entities;

import lombok.Getter;
import org.cneko.toneko.common.mod.settlement.SettlementData;
import org.cneko.toneko.common.mod.entities.ai.goal.NekoSettlementGoal;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.Filterable;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import org.cneko.toneko.common.mod.ai.NekoDiary;
import org.cneko.toneko.common.mod.ai.NekoTriggerManager;
import org.cneko.toneko.common.mod.ai.actions.NekoActionExecutor;
import org.cneko.toneko.common.mod.ai.proactive.NekoProactiveManager;
import org.cneko.toneko.common.mod.advencements.ToNekoCriteria;
import org.cneko.toneko.common.mod.ai.PromptRegistry;
import org.cneko.toneko.common.mod.api.NekoLevelRegistry;
import org.cneko.toneko.common.mod.api.NekoNameRegistry;
import org.cneko.toneko.common.mod.api.NekoSkinRegistry;
import org.cneko.toneko.common.mod.entities.ai.NekoBrain;
import org.cneko.toneko.common.mod.entities.ai.NekoLookController;
import org.cneko.toneko.common.mod.entities.ai.goal.*;
import org.cneko.toneko.common.mod.genetics.ToNekoLocus;
import org.cneko.toneko.common.mod.genetics.api.*;
import org.cneko.toneko.common.mod.items.LegwearItem;
import org.cneko.toneko.common.mod.items.ToNekoItems;
import org.cneko.toneko.common.mod.misc.ToNekoAttributes;
import org.cneko.toneko.common.mod.misc.ToNekoSoundEvents;
import org.cneko.toneko.common.mod.packets.interactives.NekoEntityInteractivePayload;
import org.cneko.toneko.common.mod.quirks.Quirk;
import org.cneko.toneko.common.mod.misc.Messaging;
import org.cneko.toneko.common.mod.util.EntityUtil;
import org.cneko.toneko.common.util.AIUtil;
import org.cneko.toneko.common.util.ConfigUtil;
import org.cneko.toneko.common.util.LanguageUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.constant.DefaultAnimations;
import com.geckolib.util.GeckoLibUtil;

import java.util.*;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;
import static org.cneko.toneko.common.mod.util.TextUtil.randomTranslatabledComponent;

public abstract class NekoEntity extends AgeableMob implements GeoEntity, INeko, IGeneticEntity {
    public static final TagKey<Item> NEKO_ARMOR = TagKey.create(Registries.ITEM,toNekoLoc("neko/armor"));
    public static double DEFAULT_FIND_RANGE = 16.0D;
    public static float DEFAULT_RIDE_RANGE = 3f;
    public static final List<String> MOE_TAGS = List.of(
            "tsundere", // 傲娇
            "baka", // 笨蛋
            "mesugaki", // 雌小鬼
            "yowaki", // 弱气
            "dojikko", // 冒失
            "yandere", // 病娇
            "tennen_boke", // 天然呆
            "haraguro", // 腹黑
            "gentleness", // 温柔
            "shoakuma", // 小恶魔
            "chunibyo", // 中二病
            "shizukana", // 文静
            "narenareshi", // 自来熟
            "paranoia", // 偏执
            "yuri" // 百合
    );

    // 萌属性缓存
    private String lastMoeTagsStringCache = null;
    private List<String> cachedMoeTagsList = null;

    // 被动回血
    protected static final int PASSIVE_HEAL_INTERVAL = 600; // 30秒回血一次
    private int passiveHealTimer = 0;

    // 战斗中自动吃食物回血冷却（防止每次受伤都吃）
    private int lastFoodHealTick = 0;
    private static final int FOOD_HEAL_COOLDOWN = 200; // 10秒 = 200 ticks

    // 受伤求救冷却时间，避免被连击时疯狂扫描附近实体
    private long lastHelpCallTime = 0;
    // ====== 通用仇恨系统（绕过GoalSystem，直接在tick中处理）=======
    protected static final Identifier HATRED_ATTACK_BOOST_ID = toNekoLoc("hatred_attack_boost");
    protected static final double HATRED_ATTACK_BOOST = 0.2; // 攻击力倍率（×1.2）
    protected static final double HATRED_ATTACK_RANGE = 4.0; // 攻击距离（平方根后为2格）
    protected static final int HATRED_ATTACK_COOLDOWN = 20; // 攻击间隔（tick）
    protected static final int HATRED_DEFAULT_DURATION = 600; // 默认追击持续时间
    @Nullable
    protected LivingEntity hatredTarget = null;
    protected int hatredCooldown = 0;
    protected int hatredAttackCooldown = 0;
    protected int hatredMessageCooldown = 0;

    // 用于动画渲染的客户端状态缓存，避免每帧都去查方块状态
    private boolean clientIsInLiquid = false;
    private boolean clientIsEyeInWater = false;
    // 服务端液体状态缓存，避免 canMove() 被高频率调用时反复查方块状态
    private boolean serverIsInLiquid = false;

    // 遗传
    private Genome genome = new Genome();
    private final CompoundTag geneticData = new CompoundTag();
    private final List<ExpressedTrait> activeTraits = new ArrayList<>();
    private final List<Goal> activeGeneticGoals = new ArrayList<>();

    public NekoFollowOwnerGoal nekoFollowOwnerGoal;
    public NekoMateGoal nekoMateGoal;
    private final NekoBrain nekoBrain;
    private final AnimatableInstanceCache cache;
    @Getter
    private boolean isSitting = false;
    final NekoInventory inventory = new NekoInventory(this);

    /** 显式公开访问器（原 Lombok 包私有 getter 无法被 ai.goal 子包访问） */
    public NekoInventory getInventory() {
        return this.inventory;
    }
    private short slowTimer = 20;
    private CompoundTag nekoLevelFactorData = new CompoundTag();

    public static final EntityDataAccessor<String> SKIN_DATA_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> MOE_TAGS_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Integer> GATHERING_POWER_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Float> NEKO_ENERGY_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> CHEST_SCALE_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> AGE_SCALE_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.FLOAT);

    public NekoEntity(EntityType<? extends NekoEntity> entityType, Level level) {
        super(entityType, level);
        this.nekoBrain = new NekoBrain(this);
        this.nekoBrain.enableFullArbitration();
        this.lookControl = new NekoLookController(this);
        this.cache = GeckoLibUtil.createInstanceCache(this);
    }

    public NekoBrain getNekoBrain() {
        return nekoBrain;
    }


    public void randomize(){
        // 设置名字（如果没有）
        if (!this.hasCustomName()) {
            this.setCustomName(Component.literal(NekoNameRegistry.getRandomName()));
        }

        EntityUtil.randomizeAttributeValue(this, Attributes.SCALE,1,0.65,1.05); // 实体的体型为0.65~1.05间
        EntityUtil.randomizeAttributeValue(this, Attributes.MOVEMENT_SPEED,0.7,0.5,0.6); // 实体速度为0.5~0.6间

        // 随机皮肤（仅在未被基因系统等修改过时生效）
        if (this.getSkin().equals(this.getDefaultSkin())) {
            this.setSkin(NekoSkinRegistry.getRandomSkin(getType()));
        }
        // 萌属性不再随机生成：完全由基因表达决定（见 expressTraits）

        // 随机初始能量：上限的 40%~100%，避免新猫娘默认空能量显得疲惫（恢复机制很慢）
        this.setNekoEnergy(this.getMaxNekoEnergy() * (0.4f + this.random.nextFloat() * 0.6f));
    }


    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN_DATA_ID, this.getDefaultSkin());
        builder.define(MOE_TAGS_ID, "");
        builder.define(GATHERING_POWER_ID, 0);
        builder.define(NEKO_ENERGY_ID, 0f);
        builder.define(NEKO_LEVEL_ID, 0f);
        builder.define(NICKNAME_ID, "");
        builder.define(CHEST_SCALE_ID, 1.0f);
        builder.define(AGE_SCALE_ID, 1.0f);
    }



    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput out) {
        super.addAdditionalSaveData(out);
        CompoundTag data = new CompoundTag();
        this.writeExtraData(data);
        org.cneko.toneko.common.mod.util.NbtBridge.store(data, out);
    }

    private void writeExtraData(@NotNull CompoundTag compound) {
        compound.putString("Skin", this.getSkin());
        compound.put("Inventory", this.inventory.save(new ListTag()));
        compound.putInt("SelectedItemSlot", this.inventory.selected);
        compound.putInt("GatheringPower", this.getGatheringPower());
        compound.putString("MoeTags", String.join(":", this.getMoeTags()));
        this.saveNekoNBTData(compound);
        // 持久化 AI 存储 ID：实体 UUID 变化时聊天记录仍能对应
        if (aiStorageId != null) {
            compound.putString(AI_STORAGE_ID_TAG, aiStorageId);
        }
        // 持久化日记条目与上次写日记时间（游戏 tick）
        if (!diaryEntries.isEmpty()) {
            ListTag diaryList = new ListTag();
            for (String entry : diaryEntries) {
                diaryList.add(StringTag.valueOf(entry));
            }
            compound.put(DIARY_ENTRIES_TAG, diaryList);
        }
        compound.putLong(LAST_DIARY_WRITE_TIME_TAG, lastDiaryWriteTime);
        compound.putLong(LAST_AFFECTION_CHANGE_TIME_TAG, lastAffectionChangeTime);
        compound.put("Genome", this.genome.save());
        compound.put("GeneticData", this.geneticData);
        compound.putInt("LastFoodHealTick", this.lastFoodHealTick);
        if (lastSettlementOutput != Long.MIN_VALUE) compound.putLong("LastSettlementOutput", lastSettlementOutput);
    }

    // Keep the daily production limit through job changes, moves and chunk reloads.
    private long lastSettlementOutput = Long.MIN_VALUE;

    public long lastSettlementOutput() { return lastSettlementOutput; }
    public void recordSettlementOutput(long day) { lastSettlementOutput = day; }

    private boolean loadedSleeping;

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput in) {
        super.readAdditionalSaveData(in);
        // Vanilla saves the bed, but the running Goal is transient. Release it once before rescheduling.
        loadedSleeping = getSleepingPos().isPresent();
        this.readExtraData(org.cneko.toneko.common.mod.util.NbtBridge.read(in));
    }

    private void readExtraData(@NotNull CompoundTag compound) {
        lastSettlementOutput = compound.getLongOr("LastSettlementOutput", Long.MIN_VALUE);
        if (compound.contains("Skin")) {
            this.setSkin(compound.getStringOr("Skin", ""));
        }
        if (compound.contains("LastFoodHealTick")) {
            this.lastFoodHealTick = compound.getIntOr("LastFoodHealTick", 0);
        }
        if (compound.contains("Inventory")) {
            ListTag listTag = compound.getListOrEmpty("Inventory");
            this.inventory.load(listTag);
            if (compound.contains("SelectedItemSlot")) {
                this.inventory.selected = compound.getIntOr("SelectedItemSlot", 0);
            }
        }
        if (compound.contains("GatheringPower")){
            this.setGatheringPower(compound.getIntOr("GatheringPower", 0));
        }
        if (compound.contains("MoeTags")) {
            this.entityData.set(MOE_TAGS_ID, compound.getStringOr("MoeTags", ""));
        }
        // 无 MoeTags 时不再随机生成：萌属性完全由基因表达决定（见 expressTraits）
        this.loadNekoNBTData(compound);
        // 读取持久化的 AI 存储 ID
        if (compound.contains(AI_STORAGE_ID_TAG)) {
            this.aiStorageId = compound.getStringOr(AI_STORAGE_ID_TAG, "");
        }
        // 读取日记条目（限配置上限防旧数据超限）与上次写日记时间
        if (compound.contains(DIARY_ENTRIES_TAG)) {
            this.diaryEntries.clear();
            ListTag diaryList = compound.getListOrEmpty(DIARY_ENTRIES_TAG);
            int max = NekoDiary.maxDiaryEntries();
            for (int i = 0; i < diaryList.size() && this.diaryEntries.size() < max; i++) {
                this.diaryEntries.add(diaryList.getStringOr(i, ""));
            }
        }
        if (compound.contains(LAST_DIARY_WRITE_TIME_TAG)) {
            this.lastDiaryWriteTime = compound.getLongOr(LAST_DIARY_WRITE_TIME_TAG, 0);
        }
        if (compound.contains(LAST_AFFECTION_CHANGE_TIME_TAG)) {
            this.lastAffectionChangeTime = compound.getLongOr(LAST_AFFECTION_CHANGE_TIME_TAG, 0);
        }
        if (compound.contains("Genome")) {
            this.genome.load(compound.getCompoundOrEmpty("Genome"));
        }
        if (compound.contains("GeneticData")) {
            this.geneticData.merge(compound.getCompoundOrEmpty("GeneticData"));
        }

        // 载入完成后必须表达基因
        this.expressTraits();
    }

    @Override
    public void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(8, new org.cneko.toneko.common.mod.entities.ai.goal.NekoChunibyoGoal(this));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.3, 1));
        this.goalSelector.addGoal(6, new org.cneko.toneko.common.mod.entities.ai.goal.NekoSelfPreservationGoal(this));
        this.goalSelector.addGoal(6, new org.cneko.toneko.common.mod.entities.ai.goal.NekoLivelyGoal(this));
        this.goalSelector.addGoal(5, new BreathAirGoal(this));
        this.goalSelector.addGoal(5, new NekoPickupItemGoal(this));
        this.goalSelector.addGoal(5, new TemptGoal(this, 0.5D,
                stack -> this.getMoeTags().contains("narenareshi") || this.isFavoriteItem(stack), false));
        nekoFollowOwnerGoal = new NekoFollowOwnerGoal(this, null, 30, Math.min(0.1, this.followLeashSpeed() / 1.5));
        this.goalSelector.addGoal(4, nekoFollowOwnerGoal);
        this.goalSelector.addGoal(4, new org.cneko.toneko.common.mod.entities.ai.goal.NekoHealGoal(this));
        nekoMateGoal = new NekoMateGoal(this, null, 30, this.followLeashSpeed() / 2);
        this.goalSelector.addGoal(3, nekoMateGoal);
        this.goalSelector.addGoal(5, new NekoSettlementGoal(this));
        this.goalSelector.addGoal(2, new org.cneko.toneko.common.mod.entities.ai.goal.NekoParanoiaGoal(this));
        this.goalSelector.addGoal(1, new NekoEscapeDangerGoal(this));
        this.goalSelector.addGoal(1, new org.cneko.toneko.common.mod.entities.ai.goal.NekoYandereDefenseGoal(this));
    }

    public void followOwner(Player followingOwner,double maxDistance, double followSpeed) {
        if (nekoFollowOwnerGoal !=null) {
            nekoFollowOwnerGoal.setTarget(followingOwner);
            nekoFollowOwnerGoal.setMaxDistance(maxDistance);
            nekoFollowOwnerGoal.setFollowSpeed(followSpeed);
            nekoFollowOwnerGoal.start();
        }

    }
    public void followOwner(Player followingOwner) {
        followOwner(followingOwner, this.getAttributeValue(Attributes.FOLLOW_RANGE),this.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }
    public @Nullable NekoFollowOwnerGoal getFollowingOwner() {
        return this.nekoFollowOwnerGoal;
    }

    public GoalSelector getGoalSelector() {
        return this.goalSelector;
    }

    public String getSkin(){
        if (this.entityData.get(SKIN_DATA_ID)== null || this.entityData.get(SKIN_DATA_ID).isEmpty()) {
            this.setSkin(getRandomSkin());
        }
        return this.entityData.get(SKIN_DATA_ID);
    }
    public void setSkin(String skin) {
        //noinspection ConstantValue
        if (this.entityData != null && skin != null && !skin.isEmpty()) {
            this.entityData.set(SKIN_DATA_ID, skin);
        }
    }
    public String getRandomSkin(){
        return NekoSkinRegistry.getRandomSkin(this.getType());
    }
    public String getDefaultSkin(){
        return "aquarter";
    }

    public List<String> getMoeTags(){
        String moeTagsString = this.entityData.get(MOE_TAGS_ID);
        // 如果同步数据没有变，直接返回缓存的 List
        if (cachedMoeTagsList == null || !moeTagsString.equals(lastMoeTagsStringCache)) {
            lastMoeTagsStringCache = moeTagsString;
            cachedMoeTagsList = moeTagsString.isEmpty() ? List.of() : List.of(moeTagsString.split(":"));
        }
        return cachedMoeTagsList;
    }



    // 翻译后的String的萌属性
    public String getMoeTagsString(){
        List<Component> tags = new ArrayList<>();
        StringBuilder result = new StringBuilder();
        this.getMoeTags().forEach(moeTag -> tags.add(Component.translatable("moe.toneko."+moeTag)));
        for (Component tag : tags) {
            result.append(tag.getString()).append(",");
        }
        if (!result.isEmpty()){
            result.deleteCharAt(result.length() - 1);
        }
        return result.toString();
    }

    public boolean hasAnyMoeTags(){
        return !this.getMoeTags().isEmpty();
    }
    public void setMoeTags(List<String> moeTags){
        String tags = moeTags != null ? String.join(":", moeTags) : "";
        this.entityData.set(MOE_TAGS_ID, tags);
    }

    public float getNekoEnergy() {
        return this.entityData.get(NEKO_ENERGY_ID);
    }

    @Override
    public void setNekoEnergy(float energy) {
        this.entityData.set(NEKO_ENERGY_ID, Mth.clamp(energy, 0,this.getMaxNekoEnergy()));
    }



    // 获取采集动力
    public int getGatheringPower() {
        return this.entityData.get(GATHERING_POWER_ID);
    }

    // 设置采集动力
    public void setGatheringPower(int power) {
        this.entityData.set(GATHERING_POWER_ID, Mth.clamp(power, 0, Integer.MAX_VALUE));
    }

    // 增大
    public void addGatheringPower(int power) {
        this.setGatheringPower(this.getGatheringPower() + power);
    }

    public void consumeGatheringPower(int amount) {
        this.setGatheringPower(Math.max(0, this.getGatheringPower() - amount));
    }


    // 最喜欢的物品
    public boolean isFavoriteItem(ItemStack stack){
        return stack.is(ToNekoItems.CATNIP_TAG);
    }
    // 是否喜欢这个物品
    public boolean isLikedItem(ItemStack stack){
        return isFavoriteItem(stack)
                || stack.has(DataComponents.FOOD)
                || stack.is(NEKO_ARMOR)
                || stack.is(Items.TOTEM_OF_UNDYING);
    }
    // 是否需要这个物品
    public boolean isNeededItem(ItemStack stack){
        return isLikedItem(stack);
    }

    public boolean giftItem(Player player, int slot){
        return giftItem(player, player.getInventory().getItem(slot));
    }
    // 赠送物品
    public boolean giftItem(Player player, ItemStack stack){
        // 设置持久性
        this.setPersistenceRequired();
        // 如果是喜欢的物品
        if (this.isLikedItem(stack) && player instanceof ServerPlayer sp){
            if (this.getLastHurtByMob()==player){
                // 消除仇恨
                this.setLastHurtByMob(null);
            }
            // 增长动力
            this.addGatheringPower(10);
            if (this.equipArmors(stack)){
                // 装备成功也要从玩家手上扣掉一个：equipArmors 复制的是 stack.copy().split(1)，
                // 不扣就会复制物品（#123）
                if (!player.isCreative()) {
                    stack.shrink(1);
                }
                return true;
            }
            // 达成进度
            ToNekoCriteria.GIFT_NEKO.trigger(sp);
            if (this.getInventory().canAdd()) {
                ItemStack s = stack.copy();
                s.setCount(1);
                this.addItem(s);

                if (!player.isCreative()) {
                    stack.shrink(1);
                }
            }else {
                player.sendSystemMessage(randomTranslatabledComponent("message.toneko.neko.gift_full",2, Objects.requireNonNull(this.getCustomName()).getString()));
                return false;
            }
            // 播放爱心粒子
            this.level().addParticle(ParticleTypes.HEART,this.getX()+1.8, this.getY(), this.getZ(),1,1,1);
            // 发送给客户端
            ClientboundLevelParticlesPacket packet = new ClientboundLevelParticlesPacket(ParticleTypes.HEART, true, true, this.getX() + 1.8, this.getY(), this.getZ(), 2, 2, 2, 1, 1);
            sp.connection.send(packet);
            // 随机发送感谢消息
            sendGiftMessageToPlayer(player);

            if (this.hasOwner(player.getUUID())){
                // 如果是主人，则添加好感
                this.setXpWithOwner(player.getUUID(), this.getXpWithOwner(player.getUUID()) + 20);
                // 1%的几率掉落唱片
                if (player.getRandom().nextInt(100) == 0) {
                    player.drop(new ItemStack(ToNekoItems.MUSIC_DISC_KAWAII),false);
                }
            }
            // 增加互动等级因子
            NekoLevelRegistry.interaction().addRaw(this, 15.0);
            if (((INeko) player).isNeko()) {
                NekoLevelRegistry.interaction().addRaw((org.cneko.toneko.common.mod.entities.INeko) player, 15.0);
            }
            return true;
        }else {
            if (player instanceof ServerPlayer) {
                player.sendSystemMessage(randomTranslatabledComponent("message.toneko.neko.gift_fail", 3, Objects.requireNonNull(this.getCustomName()).getString()));
            }
            return false;
        }
    }
    public void sendGiftMessageToPlayer(Player player){
        player.sendSystemMessage(randomTranslatabledComponent("message.toneko.neko.gift_success",3, Objects.requireNonNull(this.getCustomName()).getString()));
    }

    @Override
    public void setLastHurtByPlayer(@Nullable Player player, int memoryTime) {
        // EntityReference.of(UUID) accepts null but stores an invalid Either.Left(null).
        // Clearing the reference itself avoids a later NPE in vanilla damage attribution.
        if (player == null || this.hasOwner(player.getUUID()))
            super.setLastHurtByPlayer((Player) null, 0);
        else super.setLastHurtByPlayer(player, memoryTime);
    }

    public @NotNull ItemStack getItemBySlot(@NotNull EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            return this.inventory.getSelected();
        } else if (slot == EquipmentSlot.OFFHAND) {
            return this.inventory.offhand.getFirst();
        } else {
            return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR ? this.inventory.armor.get(slot.getIndex()) : ItemStack.EMPTY;
        }
    }

    public void setItemSlot(@NotNull EquipmentSlot slot, @NotNull ItemStack stack) {
        if (slot == EquipmentSlot.MAINHAND) {
            this.onEquipItem(slot, this.inventory.items.set(this.inventory.selected, stack), stack);
        } else if (slot == EquipmentSlot.OFFHAND) {
            this.onEquipItem(slot, this.inventory.offhand.set(0, stack), stack);
        } else if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            this.onEquipItem(slot, this.inventory.armor.set(slot.getIndex(), stack), stack);
        }

    }

    public @NotNull ItemStack getItemInHand() {
        return this.inventory.getSelected();
    }

    public void selectItem(ItemStack stack) {
        this.inventory.selected = this.inventory.findSlotMatchingItem(stack);
    }

    public boolean addItem(ItemStack stack) {
        // 先尝试装备防具
        if (this.equipArmors(stack)) {
            return true;
        }
        // 如果是食物，则吃掉回血并获取对应的效果
        FoodProperties food = stack.getItem().components().get(DataComponents.FOOD);
        if (food!=null && (this.getHealth() < this.getMaxHealth() )){
            // 回血
            this.heal(food.nutrition());
            stack.finishUsingItem(this.level(), this);
        }
        // 否则放入背包
        return this.inventory.add(stack);
    }
    public @NotNull Iterable<ItemStack> getArmorSlots() {
        java.util.List<ItemStack> armor = new java.util.ArrayList<>();
        for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[]{
                net.minecraft.world.entity.EquipmentSlot.FEET,
                net.minecraft.world.entity.EquipmentSlot.LEGS,
                net.minecraft.world.entity.EquipmentSlot.CHEST,
                net.minecraft.world.entity.EquipmentSlot.HEAD}) {
            ItemStack stack = this.getItemBySlot(slot);
            if (!stack.isEmpty()) armor.add(stack);
        }
        return armor;
    }

    public boolean equipArmors(ItemStack stack) {
        // 检查是否为防具
        if (!stack.is(NEKO_ARMOR)) {
            return false;
        }

        // 获取防具类型对应的槽位
        EquipmentSlot slot = null;
        if (stack.is(Items.LEATHER_HELMET) || stack.is(Items.CHAINMAIL_HELMET) ||
                stack.is(Items.IRON_HELMET) || stack.is(Items.GOLDEN_HELMET) ||
                stack.is(Items.DIAMOND_HELMET) || stack.is(Items.NETHERITE_HELMET)) {
            slot = EquipmentSlot.HEAD;
        } else if (stack.is(Items.LEATHER_CHESTPLATE) || stack.is(Items.CHAINMAIL_CHESTPLATE) ||
                stack.is(Items.IRON_CHESTPLATE) || stack.is(Items.GOLDEN_CHESTPLATE) ||
                stack.is(Items.DIAMOND_CHESTPLATE) || stack.is(Items.NETHERITE_CHESTPLATE)) {
            slot = EquipmentSlot.CHEST;
        } else if (stack.is(Items.LEATHER_LEGGINGS) || stack.is(Items.CHAINMAIL_LEGGINGS) ||
                stack.is(Items.IRON_LEGGINGS) || stack.is(Items.GOLDEN_LEGGINGS) ||
                stack.is(Items.DIAMOND_LEGGINGS) || stack.is(Items.NETHERITE_LEGGINGS) ||
                stack.getItem() instanceof LegwearItem) {
            slot = EquipmentSlot.LEGS;
        } else if (stack.is(Items.LEATHER_BOOTS) || stack.is(Items.CHAINMAIL_BOOTS) ||
                stack.is(Items.IRON_BOOTS) || stack.is(Items.GOLDEN_BOOTS) ||
                stack.is(Items.DIAMOND_BOOTS) || stack.is(Items.NETHERITE_BOOTS)) {
            slot = EquipmentSlot.FEET;
        }

        if (slot == null) return false;

        // 获取当前装备
        ItemStack currentArmor = this.getItemBySlot(slot);

        // 丝袜是观赏性穿搭（防御只有 1），不参与防御比较，直接换穿
        boolean isLegwear = stack.getItem() instanceof LegwearItem;

        // 计算防御值比较
        int newDefense = calculateDefenseValue(stack);
        int currentDefense = calculateDefenseValue(currentArmor);

        // 如果新防具更好则替换（丝袜直接换穿）
        if (isLegwear || newDefense > currentDefense) {
            // 替换装备
            this.setItemSlot(slot, stack.copy().split(1)); // 只装备一个

            // 丢弃旧装备（如果存在）
            if (!currentArmor.isEmpty()) {
                this.drop(currentArmor, false, false);
            }
            return true;
        }
        return false;
    }

    // 计算防具的防御值
    private int calculateDefenseValue(ItemStack stack) {
        if (stack.isEmpty()) return 0;

        // 26.x：ArmorItem 已移除，防御值在物品的 ATTRIBUTE_MODIFIERS 组件中
        ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers == null) return 0;
        final double[] defense = {0};
        modifiers.forEach(EquipmentSlotGroup.ANY, (attribute, modifier) -> {
            if (attribute == Attributes.ARMOR) {
                defense[0] += switch (modifier.operation()) {
                    case ADD_VALUE -> modifier.amount();
                    case ADD_MULTIPLIED_BASE, ADD_MULTIPLIED_TOTAL -> 0;
                };
            }
        });
        return (int) Math.round(defense[0]);
    }

    /**
     * 获取当前装备的所有防具
     * @return 包含四个ItemStack的列表，顺序为：头盔、胸甲、护腿、靴子
     */
    public List<ItemStack> getCurrentArmors() {
        List<ItemStack> armors = new ArrayList<>(4);
        armors.add(this.getItemBySlot(EquipmentSlot.HEAD));
        armors.add(this.getItemBySlot(EquipmentSlot.CHEST));
        armors.add(this.getItemBySlot(EquipmentSlot.LEGS));
        armors.add(this.getItemBySlot(EquipmentSlot.FEET));
        return armors;
    }

    /**
     * 获取指定槽位的防具
     * @param slot 装备槽位
     * @return 对应槽位的防具ItemStack
     */
    public ItemStack getArmorInSlot(EquipmentSlot slot) {
        if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
            return ItemStack.EMPTY;
        }
        return this.getItemBySlot(slot);
    }

    /**
     * 获取当前装备的总防御值
     * @return 所有防具的防御值总和
     */
    public int getTotalArmorValue() {
        int total = 0;
        for (ItemStack armor : getCurrentArmors()) {
            total += calculateDefenseValue(armor);
        }
        return total;
    }

    /**
     * 获取当前装备的防御值百分比（0.0-1.0）
     * @return 伤害减免百分比（0.0表示无减免，1.0表示完全免疫）
     */
    public float getArmorProtectionPercentage() {
        int totalDefense = getTotalArmorValue();
        float reduction = totalDefense * 0.04f;
        return Math.min(reduction, 0.8f); // 最高80%减免
    }

    /**
     * 检查是否有穿戴任何防具
     * @return 如果至少穿戴一件防具则返回true
     */
    public boolean isWearingAnyArmor() {
        for (ItemStack armor : getCurrentArmors()) {
            if (!armor.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return this.getOwners().isEmpty() && super.removeWhenFarAway(distanceToClosestPlayer);
    }

    /**
     * 聊过 AI 的猫娘不会被自然刷掉（远离玩家/长时间无动作的 checkDespawn）：
     * 拥有持久 AI 存储 ID（{@link #getAIStorageId()} 首次被 AI 调用时生成，NBT 持久化）
     * 即代表与玩家有过 AI 互动，保持在场以免聊天记忆丢失。
     * 未聊过 AI 的野生猫娘保持原版行为。
     */
    @Override
    public void checkDespawn() {
        if (this.aiStorageId != null || (level() instanceof ServerLevel server
                && SettlementData.get(server).registered(getUUID()))) {
            return;
        }
        super.checkDespawn();
    }

    @Override
    public void remove(RemovalReason reason) {
        if ((reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION)
                && level() instanceof ServerLevel server) {
            SettlementData.get(server).leave(getUUID());
        }
        super.remove(reason);
    }

    @Override
    public void die(@NotNull DamageSource damageSource) {
        // 尝试使用不死图腾阻止死亡
        if (tryUseTotem(damageSource)) {
            return;
        }
        super.die(damageSource);
        Level world = this.level();
        if (world instanceof ServerLevel serverLevel) {
            this.dropAllDeathLoot(serverLevel, damageSource);
            this.getInventory().dropAll();

            // 掉落猫娘日记：有 AI 写的日记数据时 100% 掉落（用数据生成），无数据时 30% 概率随机
            if (!diaryEntries.isEmpty() || random.nextFloat() < 0.30f) {
                this.drop(createNekoDiary(), false, false);
            }

            // 聊过 AI 或有主人的猫娘，死后化作幽灵保留记忆（幽灵不再变幽灵）。
            // 转化放在掉落之后：背包/装备已清空，幽灵天然不带物品副本
            if (this.isNeko() && !(this instanceof GhostNekoEntity)
                    && (this.aiStorageId != null || !this.getOwners().isEmpty())) {
                GhostNekoEntity ghost = GhostNekoEntity.createGhostFrom(this);
                if (ghost != null) {
                    serverLevel.addFreshEntity(ghost);
                    this.notifyOwnersBecameGhost(serverLevel);
                    // 触发一次幽灵的 AI 主动发言（含死因）
                    this.triggerGhostDeathSpeak(ghost, damageSource, serverLevel);
                }
            }
        }
    }

    /** 猫娘化作幽灵后触发一次 AI 主动发言（含死因）；概率开关 ai.proactive.trigger.death.chance */
    private void triggerGhostDeathSpeak(GhostNekoEntity ghost, DamageSource damageSource, ServerLevel level) {
        // AI 没配置好就不发言：否则会发起一次必然失败的请求，并把报错文案广播到 64 格内
        if (!AIUtil.isConfigured()) return;
        float chance = NekoProactiveManager.getChance("death");
        if (chance <= 0 || ghost.getRandom().nextFloat() >= chance) return;
        // 发言目标：攻击者玩家 → 在线主人 → 16 格内最近玩家
        ServerPlayer target = null;
        if (damageSource.getEntity() instanceof ServerPlayer killer) target = killer;
        if (target == null) {
            for (UUID uuid : ghost.getOwners().keySet()) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(uuid);
                if (p != null && p.isAlive()) { target = p; break; }
            }
        }
        if (target == null) target = (ServerPlayer) level.getNearestPlayer(ghost, 64.0);
        if (target == null) return;

        // 死因文本（本地化）：有攻击者用模板拼攻击者名，环境伤害回退到服务端死因文本
        String deathCause;
        Entity attacker = damageSource.getEntity();
        if (attacker != null) {
            deathCause = LanguageUtil.translatable("misc.toneko.ai.ghost.death.attacker",
                    new Object[]{attacker.getName().getString()});
        } else {
            deathCause = LanguageUtil.translatable("misc.toneko.ai.ghost.death.cause",
                    new Object[]{damageSource.getLocalizedDeathMessage(this).getString()});
        }
        // 只陈述事实：说什么由 AI 根据自身人设自由决定；发言广播到 64 格内
        String message = LanguageUtil.translatable("misc.toneko.ai.ghost.death_message",
                new Object[]{deathCause});
        String hintPrefix = LanguageUtil.translatable("misc.toneko.ai.history.hint",
                new Object[]{target.getName().getString()});
        final ServerPlayer speakTarget = target;

        AIUtil.sendMessage(ghost.getAIStorageId(), speakTarget.getUUID(),
                ghost.generateAIPrompt(speakTarget), message, response -> {
            speakTarget.level().getServer().execute(() -> {
                if (ghost.isRemoved()) return;
                String displayText = NekoActionExecutor.process(ghost, speakTarget, response.getResponse());
                Messaging.sendNekoChatInRange(ghost, ghost, displayText, 64.0);
            });
        }, true, hintPrefix);
    }

    /** 猫娘化作幽灵后，给所有在线主人发通知 */
    private void notifyOwnersBecameGhost(ServerLevel serverLevel) {
        String name = this.getCustomName() != null
                ? this.getCustomName().getString() : this.getName().getString();
        Component msg = Component.translatable("message.toneko.neko.become_ghost", name);
        for (UUID uuid : this.getOwners().keySet()) {
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(uuid);
            if (player != null) {
                player.sendSystemMessage(msg);
            }
        }
    }

    /**
     * 生成一本随机猫娘日记（底层使用原版成书），兼容旧调用方。
     * @param nekoName 猫娘的名字
     * @return 写好的日记 ItemStack
     */
    public static ItemStack createNekoDiary(String nekoName) {
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.toneko.neko_diary"));
        Random random = new Random();
        int count = 2 + random.nextInt(3);
        List<Filterable<Component>> pages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int idx = random.nextInt(80);
            pages.add(Filterable.passThrough(
                    Component.translatable("diary.toneko.entry." + idx, nekoName)));
        }

        WrittenBookContent content = new WrittenBookContent(
                Filterable.passThrough(Component.translatable("diary.toneko.title", nekoName).getString()),
                nekoName, 0, pages, false
        );
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT, content);
        return stack;
    }

    /**
     * 生成猫娘的日记成书：有 AI 写的日记数据时每篇一页（含天气/心情/位置元数据行），
     * 无数据时回退随机生成。标题用 {@code diary.toneko.title} 翻译。
     */
    public ItemStack createNekoDiary() {
        String nekoName = this.getCustomName() != null
                ? this.getCustomName().getString()
                : this.getName().getString();
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.toneko.neko_diary"));
        List<Filterable<Component>> pages = new ArrayList<>();
        if (!diaryEntries.isEmpty()) {
            // AI 写的日记：每篇一页
            for (String entry : diaryEntries) {
                pages.add(Filterable.passThrough(Component.literal(entry)));
            }
        } else {
            // 无日记数据：回退随机生成（与静态版一致）
            Random random = new Random();
            int count = 2 + random.nextInt(3);
            for (int i = 0; i < count; i++) {
                int idx = random.nextInt(80);
                pages.add(Filterable.passThrough(
                        Component.translatable("diary.toneko.entry." + idx, nekoName)));
            }
        }
        WrittenBookContent content = new WrittenBookContent(
                Filterable.passThrough(Component.translatable("diary.toneko.title", nekoName).getString()),
                nekoName, 0, pages, false
        );
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT, content);
        return stack;
    }

    /**
     * 尝试消耗不死图腾来阻止死亡。
     * 搜索顺序：主手 → 副手 → 背包。
     * @return true 如果图腾被消耗且死亡被阻止
     */
    private boolean tryUseTotem(DamageSource damageSource) {
        ItemStack totem = null;

        // 1. 检查主手
        ItemStack mainHand = this.getItemInHand();
        if (mainHand.is(Items.TOTEM_OF_UNDYING)) {
            totem = mainHand;
        }
        // 2. 检查副手
        if (totem == null) {
            ItemStack offhand = this.inventory.offhand.get(0);
            if (offhand.is(Items.TOTEM_OF_UNDYING)) {
                totem = offhand;
            }
        }
        // 3. 搜索背包
        if (totem == null) {
            for (ItemStack stack : this.inventory.items) {
                if (stack.is(Items.TOTEM_OF_UNDYING)) {
                    totem = stack;
                    break;
                }
            }
        }

        if (totem == null) return false;

        // 消耗图腾
        totem.shrink(1);

        // 复活效果（参照原版玩家图腾行为）
        this.setHealth(1.0f);
        this.removeAllEffects();
        this.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));     // 生命恢复 II, 45秒
        this.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 3));       // 伤害吸收 IV, 5秒
        this.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));  // 抗火, 40秒

        // 视觉 & 音效
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                    this.getX(), this.getY() + this.getBbHeight() / 2, this.getZ(),
                    100, 0.5, 0.8, 0.5, 0.05);
            serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.TOTEM_USE, this.getSoundSource(), 1.0f, 1.0f);
        }

        return true;
    }

    @Override
    public void travel(@NotNull Vec3 travelVector) {
        if (this.isInWater()) {
            this.setDeltaMovement(this.getDeltaMovement().add(0, 0.02, 0)); // 增加上浮力
        }
        super.travel(travelVector);
    }

    @Override
    public void baseTick() {
        super.baseTick();
        if (!this.level().isClientSide() && this.getMoeTags().contains("baka")
                && this.random.nextFloat() < 0.002f) {
            // baka: occasionally get distracted —— 通过大脑提交干扰意图
            // 仅在无更高优先级行为时生效
            double lookX = this.getX() + this.random.nextGaussian() * 3;
            double lookY = this.getY() + this.random.nextFloat() * 2;
            double lookZ = this.getZ() + this.random.nextGaussian() * 3;
            nekoBrain.submitDistraction(20, new net.minecraft.world.phys.Vec3(lookX, lookY, lookZ));
        }
        slowTimer++;
        if (slowTimer >= 20){
            slowTimer = 0;
            slowTick();
        }
    }
    public void slowTick(){
        if (!this.level().isClientSide()){
            // 猫娘主动发言调度（每秒检查一次，由注册的触发器按概率触发）
            tickProactiveSpeech();
            this.setMoeTags(this.getMoeTags());
            this.setSkin(this.getSkin());
            this.serverNekoSlowTick();
            // 先同步年龄缩放再更新 modifier，保证 getNekoAgeScale() 读到最新值
            this.entityData.set(AGE_SCALE_ID, (float) computeAgeScale());
            this.updateNekoLevelModifiers();
            this.entityData.set(NEKO_LEVEL_ID, this.getNekoLevel());
            this.updateMoeTagAwareGoals();
            // dojikko: 0.5% chance per second to drop a random item
            if (this.getMoeTags().contains("dojikko") && this.random.nextFloat() < 0.005f) {
                ItemStack dropped = this.getRandomInventoryItem();
                if (!dropped.isEmpty()) {
                    this.drop(dropped.split(1), false, false);
                }
            }
            // 被动回血：缓慢自然恢复
            passiveHealTimer++;
            if (passiveHealTimer >= PASSIVE_HEAL_INTERVAL) {
                passiveHealTimer = 0;
                float amount = getPassiveHealAmount();
                if (amount > 0 && this.getHealth() < this.getMaxHealth()) {
                    this.heal(amount);
                }
            }
        }
    }

    protected void tickProactiveSpeech() { NekoProactiveManager.tick(this); }

    /** 每次被动回血的量，子类可重写以改变回血速度 */
    protected float getPassiveHealAmount() {
        return 1.0f;
    }

    private void updateMoeTagAwareGoals() {
        if (nekoFollowOwnerGoal == null) return;
        List<String> tags = this.getMoeTags();
        double dist = 30;
        double speed = Math.min(0.1, this.followLeashSpeed() / 1.5);
        if (tags.contains("yandere")) {
            dist = 40;
            speed *= 1.5;
        } else if (tags.contains("yowaki")) {
            dist = 15;
            speed *= 0.9;
        } else if (tags.contains("shizukana")) {
            speed *= 0.7;
        }
        nekoFollowOwnerGoal.setMaxDistance(dist);
        nekoFollowOwnerGoal.setFollowSpeed(speed);
    }

    public ItemStack getRandomInventoryItem() {
        for (int i = 0; i < this.inventory.getContainerSize(); i++) {
            ItemStack stack = this.inventory.getItem(i);
            if (!stack.isEmpty()) return stack.copy();
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    public ItemEntity drop(ItemStack itemStack, boolean includeThrowerName) {
        return this.drop(itemStack, false, includeThrowerName);
    }

    @Nullable
    public ItemEntity drop(ItemStack droppedItem, boolean dropAround, boolean includeThrowerName) {
        if (droppedItem.isEmpty()) {
            return null;
        } else {
            if (this.level().isClientSide()) {
                this.swing(InteractionHand.MAIN_HAND);
            }

            double d = this.getEyeY() - 0.30000001192092896;
            ItemEntity itemEntity = new ItemEntity(this.level(), this.getX(), d, this.getZ(), droppedItem);
            itemEntity.setPickUpDelay(40);
            if (includeThrowerName) {
                itemEntity.setThrower(this);
            }

            float f;
            float g;
            if (dropAround) {
                f = this.random.nextFloat() * 0.5F;
                g = this.random.nextFloat() * 6.2831855F;
                itemEntity.setDeltaMovement(-Mth.sin(g) * f, 0.20000000298023224, Mth.cos(g) * f);
            } else {
                g = Mth.sin(this.getXRot() * 0.017453292F);
                float h = Mth.cos(this.getXRot() * 0.017453292F);
                float i = Mth.sin(this.getYRot() * 0.017453292F);
                float j = Mth.cos(this.getYRot() * 0.017453292F);
                float k = this.random.nextFloat() * 6.2831855F;
                float l = 0.02F * this.random.nextFloat();
                itemEntity.setDeltaMovement((double)(-i * h * 0.3F) + Math.cos(k) * (double)l, -g * 0.3F + 0.1F + (this.random.nextFloat() - this.random.nextFloat()) * 0.1F, (double)(j * h * 0.3F) + Math.sin(k) * (double)l);
            }

            this.level().addFreshEntity(itemEntity);
            return itemEntity;
        }
    }

    public void tryMating(ServerLevel level, INeko mate) {
        if (!supportsSexualBreeding() || !mate.supportsSexualBreeding() || this.isNekoBaby() || mate.isNekoBaby()) {
            systemMsg(mate.getEntity(), Component.translatable("message.toneko.neko.mate.fail",this.getName(), mate.getEntity().getName()).withStyle(ChatFormatting.RED));
            return;
        }
        if (this.canMate(mate)) {
            this.nekoMateGoal.setTarget(mate);
            systemMsg(mate.getEntity(), Component.translatable("message.toneko.neko.mate.start",this.getName(), mate.getEntity().getName()).withStyle(ChatFormatting.GREEN));
        }else {
            systemMsg(mate.getEntity(), Component.translatable("message.toneko.neko.mate.fail",this.getName(), mate.getEntity().getName()).withStyle(ChatFormatting.RED));
        }
    }
    public void afterMate() {
        this.nekoMateGoal.mating = 0;
    }
    public boolean canMate(INeko other){
        if (!supportsSexualBreeding() || !other.supportsSexualBreeding() || this.isNekoBaby() || other.isNekoBaby()) return false;
        return (other.isNeko() || other.allowMateIfNotNeko()) && !this.hasEffect(MobEffects.WEAKNESS) && !other.getEntity().hasEffect(MobEffects.WEAKNESS);
    }

    public void breed(ServerLevel level, INeko mate) {
        if (!supportsSexualBreeding() || !mate.supportsSexualBreeding()) return;
        // 冒爱心
        level.addParticle(ParticleTypes.HEART, this.getX(), this.getY(), this.getZ(), 1, 1, 1);
        Packet<?> packet = new ClientboundLevelParticlesPacket(ParticleTypes.HEART, true, true, this.getX(), this.getY(), this.getZ(), 3f, 3f, 3f, 0.2f, 25);
        if (mate instanceof ServerPlayer sp){
            sp.connection.send(packet);
        }

        // 生成配子
        Gamete paternalGamete = this.getGenome().createGamete(this.getRandom());
        Gamete maternalGamete;

        // 如果另一半也实现了遗传接口
        if (mate.getEntity() instanceof IGeneticEntity geneticMate) {
            maternalGamete = geneticMate.getGenome().createGamete(mate.getEntity().getRandom());
        } else {
            // 对另一半进行随机降级处理
            maternalGamete = Genome.generateFallbackGamete(mate.getEntity().getRandom(), ToNekoLocus.NEKO_KARYOTYPE);
        }

        // 基因组合并
        Genome childGenome = Genome.combine(paternalGamete, maternalGamete,ToNekoLocus.NEKO_KARYOTYPE);

        // 生成子代实体
        NekoEntity child = this.spawnChildFromBreeding(level, mate);
        if (child != null) {
            child.setGenome(childGenome);
            child.expressTraits(); // 让基因立刻生效，改变属性和外观
        }

        // 分别给予虚弱效果
        this.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 3000, 0));
        mate.getEntity().addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 3000, 0));
    }
    public NekoEntity spawnChildFromBreeding(ServerLevel level, INeko mate) {
        if (!supportsSexualBreeding() || !mate.supportsSexualBreeding()) return null;
        NekoEntity child = this.getBreedOffspring(level, mate);
        if (child != null) {
            child.setNekoBaby(true);
            child.moveTo(this.getX(), this.getY(), this.getZ(), 0.0F, 0.0F);
            this.finalizeSpawnChildFromBreeding(level, mate, child);
            level.addFreshEntityWithPassengers(child);

            // 触发成就：新生命（父母中任意一方是玩家）
            if (mate.getEntity() instanceof ServerPlayer sp) {
                ToNekoCriteria.NEKO_BREED.trigger(sp);
            }
            if (this.getEntity() instanceof ServerPlayer sp) {
                ToNekoCriteria.NEKO_BREED.trigger(sp);
            }
        }
        return child;
    }
    public void finalizeSpawnChildFromBreeding(ServerLevel level, INeko mate, NekoEntity child) {
        level.broadcastEntityEvent(this, (byte)18);
        child.setNekoBaby(true); // 使用 INeko 统一的 MaxAge 机制
        child.randomize(); // 随机化名字、皮肤、体型、速度、萌属性
        if (level.getGameRules().get(GameRules.MOB_DROPS)) {
            level.addFreshEntity(new ExperienceOrb(level, this.getX(), this.getY(), this.getZ(), this.getRandom().nextInt(7) + 1));
        }
    }
    @Nullable
    public abstract NekoEntity getBreedOffspring(ServerLevel level, INeko otherParent);
    @Nullable
    @Override
    public AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob otherParent) {
        if (supportsSexualBreeding() && otherParent instanceof INeko neko && neko.supportsSexualBreeding()){
            NekoEntity child = this.getBreedOffspring(level, neko);
            if (child != null) {
                // 分配随机基因（兼容刷怪蛋、繁殖等不走finalizeSpawn的路径）
                Gamete gamete1 = Genome.generateFallbackGamete(child.random, ToNekoLocus.NEKO_KARYOTYPE);
                Gamete gamete2 = Genome.generateFallbackGamete(child.random, ToNekoLocus.NEKO_KARYOTYPE);
                child.setGenome(Genome.combine(gamete1, gamete2, ToNekoLocus.NEKO_KARYOTYPE));
                child.expressTraits();
                // 强制随机化名字、皮肤（萌属性由基因表达决定，不在此随机）
                child.setCustomName(Component.literal(NekoNameRegistry.getRandomName()));
                child.setSkin(NekoSkinRegistry.getRandomSkin(child.getType()));
                EntityUtil.randomizeAttributeValue(child, Attributes.SCALE,1,0.65,1.05);
                EntityUtil.randomizeAttributeValue(child, Attributes.MOVEMENT_SPEED,0.7,0.5,0.6);
            }
            return child;
        }
        return null;
    }

    // 当玩家右键
    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        // shift+右键：贴脸（≤3 格）时是拥抱（hug 交互），否则打开互动菜单（按距离分流，互不冲突）
        if (hand.equals(InteractionHand.MAIN_HAND) && player.isShiftKeyDown() && player instanceof ServerPlayer sp){
            if (player.distanceToSqr(this) <= HUG_RANGE_SQ) {
                playHugEffect();
                return InteractionResult.SUCCESS;
            }
            openInteractiveMenu(sp);
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    /** 拥抱表现的贴脸判定距离（≤1 格，与动作系统的"走到贴脸"一致） */
    public static final double HUG_RANGE_SQ = 1.0 * 1.0;

    /**
     * 动画速度随心情变化（客户端每 tick 由 GeckoLib 调用）：
     * 心情 = (精力比例 + 健康比例) / 2，越好越快——尾巴摇得更欢、动作更活泼（0.6 ~ 1.8）。
     */
    public double tailSpeedByMood() {
        float energyRatio = this.getMaxNekoEnergy() > 0 ? this.getNekoEnergy() / this.getMaxNekoEnergy() : 1.0f;
        float healthRatio = this.getMaxHealth() > 0 ? this.getHealth() / this.getMaxHealth() : 1.0f;
        float mood = (energyRatio + healthRatio) / 2;
        return 0.6 + mood * 1.2;
    }

    /** 拥抱表现：拥抱动画 + 爱心粒子 + 呼噜音效（服务端调用，动画经发包同步客户端） */
    public void playHugEffect() {
        this.playExpressAnim("hug");
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HEART,
                    this.getX(), this.getY() + 1.0, this.getZ(), 8, 0.5, 0.5, 0.5, 0.1);
            level.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.CAT_PURR_BABY, this.getSoundSource(), 1.0f, 1.0f);
        }
    }

    public void openInteractiveMenu(ServerPlayer player) {
        ServerPlayNetworking.send(player, new NekoEntityInteractivePayload(this.getUUID().toString()));
    }

    @Override
    public boolean startRiding(@NotNull Entity vehicle, boolean force, boolean emitGameEvent) {
        this.isSitting = super.startRiding(vehicle, force, emitGameEvent);
        return this.isSitting;
    }

    @Override
    public void stopRiding() {
        super.stopRiding();
        this.isSitting = false;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        AnimationController<NekoEntity> main = new AnimationController<>("main", 4, state -> {
            // 保留心情对节奏的影响，避免满精力时步态和眨眼加速到 1.8 倍。
            state.setControllerSpeed((float) (0.7 + state.animatable().tailSpeedByMood() * 0.2));
            if (this.isSitting() || this.getVehicle() instanceof SeatEntity seat && seat.isTeaSeat()) {
                return state.setAndContinue(SIT_ANIMATION);
            }
            // 地上趴着
            if (this.getPose() == Pose.SWIMMING && !this.clientIsInLiquid){
                return state.setAndContinue(DefaultAnimations.CRAWL);
            }
            // 在水里
            if (this.clientIsInLiquid && this.clientIsEyeInWater){
                if (state.isMoving()) {
                    return state.setAndContinue(DefaultAnimations.SWIM);
                }else {
                    return state.setAndContinue(DefaultAnimations.CRAWL);
                }
            }
            if (!state.isMoving()) return state.setAndContinue(DefaultAnimations.IDLE);
            return state.setAndContinue(this.getDeltaMovement().lengthSqr() > 0.04
                    ? DefaultAnimations.RUN : DefaultAnimations.WALK);
        });
        controllers.add(main);
        // 未触发表情时让主控制器独占骨骼，防止待机动作覆盖跑步、坐姿等。
        registerExpressions(controllers, new AnimationController<>("express", 3, state -> PlayState.STOP));
    }

    private static final RawAnimation SIT_ANIMATION = RawAnimation.begin().thenLoop("misc.sit");

    /** Share the expression keys used by NekoExpressAnimPayload across different rigs. */
    protected void registerExpressions(AnimatableManager.ControllerRegistrar controllers,
                                       AnimationController<NekoEntity> express) {
        controllers.add(express.triggerableAnim("wave", RawAnimation.begin().thenPlay("express.wave"))
                .triggerableAnim("hug", RawAnimation.begin().thenPlay("express.hug"))
                .triggerableAnim("pet_request", RawAnimation.begin().thenPlay("express.pet_request"))
                .triggerableAnim("happy_jump", RawAnimation.begin().thenPlay("express.happy_jump"))
                .triggerableAnim("purr", RawAnimation.begin().thenPlay("express.purr"))
                .triggerableAnim("nuzzle", RawAnimation.begin().thenPlay("express.nuzzle"))
                .triggerableAnim("bow", RawAnimation.begin().thenPlay("express.bow"))
                .triggerableAnim("dance", RawAnimation.begin().thenPlay("express.dance"))
                .triggerableAnim("yawn", RawAnimation.begin().thenPlay("express.yawn"))
                .triggerableAnim("shy", RawAnimation.begin().thenPlay("express.shy"))
                .triggerableAnim("trip", RawAnimation.begin().thenPlay("express.trip"))
                .triggerableAnim("think", RawAnimation.begin().thenPlay("express.think"))
                .triggerableAnim("angry", RawAnimation.begin().thenPlay("express.angry")));
    }

    /**
     * 播放一次性表现动画（服务端入口）：发 NekoExpressAnimPayload 给 64 格内玩家客户端，
     * 客户端 GeckoLib triggerAnim("express", name) 实际播放。动画名必须是
     * registerControllers 中 triggerableAnim 注册过的键。
     */
    public void playExpressAnim(String animName) {
        if (this.level() == null || this.level().isClientSide()) return;
        org.cneko.toneko.common.mod.packets.NekoExpressAnimPayload payload =
                new org.cneko.toneko.common.mod.packets.NekoExpressAnimPayload(this.getId(), animName);
        for (net.minecraft.server.level.ServerPlayer player :
                this.level().getServer().getPlayerList().getPlayers()) {
            if (player.distanceToSqr(this) <= 4096) { // 64 格内可见
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    @Override
    public void tick() {
        if (loadedSleeping && level() instanceof ServerLevel) {
            loadedSleeping = false;
            if (isNeko() && getSleepingPos().isPresent()) stopSleeping();
        }
        super.tick();
        this.inventory.tick();
        // 在 tick() 中缓存流体状态，避免 AI/动画每帧都查方块状态
        if (this.level().isClientSide()) {
            this.clientIsInLiquid = this.isInLiquid();
            this.clientIsEyeInWater = this.isEyeInFluid(FluidTags.WATER);
        } else {
            this.serverIsInLiquid = this.isInLiquid();
            // ====== 通用仇恨系统（子类可重写此方法来自定义攻击行为）=======
            tickHatred();

            // ====== AI 大脑：统一仲裁所有移动意图 ======
            nekoBrain.tick();

            // 环境粒子效果（每5秒一次）
            if (this.tickCount % 100 == 0) {
                spawnAmbientParticles();
            }
            // 萝莉防狼警报仅在主动被攻击时触发（见 hurt），接近/旁观不再警报
        }
    }

    /**
     * 环境粒子效果，每5秒调用一次（仅服务端）。
     * 子类可重写以实现自定义粒子。
     * 默认：在主人附近时偶尔冒出爱心，体现猫娘的依恋。
     */
    protected void spawnAmbientParticles() {
        if (!(this.level() instanceof ServerLevel serverLevel)) return;

        // 当前面无主人时跳过
        boolean hasOwnerNearby = false;
        for (var entry : this.getOwners().entrySet()) {
            Player owner = this.level().getPlayerByUUID(entry.getKey());
            if (owner != null && owner.isAlive() && this.distanceToSqr(owner) < 100.0) { // 10格内
                hasOwnerNearby = true;
                break;
            }
        }
        if (!hasOwnerNearby) return;

        // 15% 概率冒出爱心
        if (this.random.nextFloat() < 0.15f) {
            serverLevel.sendParticles(ParticleTypes.HEART,
                    this.getX(), this.getY() + this.getBbHeight(), this.getZ(),
                    1, 0.3, 0.2, 0.3, 0.02);
        }
    }

    @Override
    public void move(@NotNull MoverType type, @NotNull Vec3 pos) {
        // 仅阻止 AI 驱动的移动（SELF），不阻止物理推送（PISTON、WATER 等）
        if (type == MoverType.SELF && !this.canMove()) {
            if (this instanceof MushroomGirlEntity) pos = new Vec3(0, pos.y, 0);
            else return;
        }
        super.move(type, pos);
    }

    public void moveTo(double x, double y, double z, float yRot, float xRot) {
        // 26.x：Entity.moveTo 已改名为 snapTo
        this.snapTo(x, y, z, yRot, xRot);
    }

    public boolean canMove() {
        return !this.isSitting() || this.serverIsInLiquid;
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel serverLevel, @NotNull DamageSource source, float amount) {
        if (source.getEntity() instanceof Player player){
            // 栓住玩家
            if (player.getMainHandItem().is(Items.LEAD)){
                if (((Leashable) player).isLeashed()){
                    ((Leashable) player).dropLeash();
                }else {
                    ((Leashable) player).setLeashedTo(this, true);
                    // 减少栓绳
                    player.getMainHandItem().setCount(player.getMainHandItem().getCount() - 1);
                }
                return false;
            }
        }

        // 萝莉猫娘防狼警报：被玩家空手攻击才警报（持武器攻击是正常战斗，不再构成威胁）
        if (this.isNeko() && source.getEntity() instanceof Player player && this.isNekoBaby()
                && player.getMainHandItem().isEmpty()) {
            triggerLoliAlarm(player);
        }

        boolean result = super.hurtServer(serverLevel, source, amount);

        if (!result) return false;
        // 触发型行为反应（害怕逃跑/装死等，本地行为不烧 token；消息已由 on_hurt 按萌属性发送）
        NekoTriggerManager.onNekoHurt(this, source, amount);
        if (source.getEntity() instanceof Player player){
            hurtByPlayer(player);
        }
        // 被攻击时对攻击者产生仇恨（不攻击主人）
        if (source.getEntity() instanceof LivingEntity attacker
                && !this.hasOwner(attacker.getUUID())) {
            this.setHatredTarget(attacker, HATRED_DEFAULT_DURATION);
        }
        // 寻找回血食物（每 10 秒最多触发一次，防止每次都吃食物回血）
        int currentTick = (int) this.level().getGameTime();
        if (currentTick - this.lastFoodHealTick >= FOOD_HEAL_COOLDOWN) {
            for (ItemStack stack : this.getInventory().items){
                // 如果是食物，则吃掉回血并获取对应的效果
                FoodProperties food = stack.getItem().components().get(DataComponents.FOOD);
                if (food!=null && (this.getHealth() < this.getMaxHealth() )){
                    // 回血
                    this.heal(food.nutrition());
                    // eat() 内部已消耗 1 个（LivingEntity.eat → ItemStack.consume），无需再 shrink
                    stack.finishUsingItem(this.level(), this);
                    this.lastFoodHealTick = currentTick;
                    break; // 一次只吃一个
                }
            }
        }
        // 召集附近猫娘共同作战（40tick冷却）
        // 只在攻击者是生物实体且不是主人的情况下召集
        if (this.isNeko() && source.getEntity() instanceof LivingEntity attacker
                && !this.hasOwner(attacker.getUUID())) {
            long currentTime = this.level().getGameTime();
            if (currentTime - this.lastHelpCallTime > 40) {
                this.lastHelpCallTime = currentTime;
                // 寻找附近所有猫娘（不限于FightingNeko）
                List<NekoEntity> nearbyNekos = this.level().getEntitiesOfClass(NekoEntity.class,
                        this.getBoundingBox().inflate(DEFAULT_FIND_RANGE), LivingEntity::isAlive
                );
                // 设置仇恨（如果攻击者是某只猫娘的主人，则该猫娘不参与反击）
                for (NekoEntity neko : nearbyNekos) {
                    if (neko != this && !neko.hasOwner(attacker.getUUID())) {
                        neko.setLastHurtByMob(attacker);
                        neko.setHatredTarget(attacker, HATRED_DEFAULT_DURATION);
                    }
                }
            }
        }
        return true;
    }

    // ====== 通用仇恨系统 API ========

    /**
     * 设置仇恨目标（通用接口）
     * @param target 要攻击的目标
     * @param duration 持续tick数
     */
    protected void setHatredTarget(LivingEntity target, int duration) {
        this.hatredTarget = target;
        this.hatredCooldown = duration;
        this.hatredAttackCooldown = 0;
        this.setTarget(target);
        this.setAggressive(true);
        // 伤害加成
        this.addEffect(new MobEffectInstance(MobEffects.STRENGTH, duration, 1, false, false));
        AttributeInstance attr = this.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attr != null && attr.getModifier(HATRED_ATTACK_BOOST_ID) == null) {
            attr.addTransientModifier(new AttributeModifier(
                    HATRED_ATTACK_BOOST_ID,
                    HATRED_ATTACK_BOOST,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
    }

    /**
     * 尝试对当前仇恨目标发动攻击
     * @return 是否成功造成伤害
     */
    protected boolean tryHatredAttack() {
        if (this.hatredTarget == null || !this.hatredTarget.isAlive()) return false;
        if (this.distanceToSqr(this.hatredTarget) > HATRED_ATTACK_RANGE) return false;
        if (this.hatredAttackCooldown > 0) {
            this.hatredAttackCooldown--;
            return false;
        }

        equipBestMeleeWeapon();
        // 标准mob攻击
        boolean damaged = this.doHurtTarget((net.minecraft.server.level.ServerLevel) this.level(), this.hatredTarget);
        if (!damaged) {
            // 备用方案：使用通用伤害类型（绕过可能的mobAttack免疫）
            damaged = org.cneko.toneko.common.mod.util.EntityHurtUtil.hurt(this.hatredTarget, this.damageSources().generic(), 4.0f);
        }
        if (damaged) {
            this.hatredAttackCooldown = HATRED_ATTACK_COOLDOWN;
            // 攻击粒子效果（愤怒村民粒子）
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER,
                        this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(),
                        1, 0.2, 0.2, 0.2, 0);
            }
        }
        return damaged;
    }

    /**
     * 仇恨系统tick处理（protected以便子类重写自定义攻击行为）
     * 在super.tick()之后运行，默认提供导航追击+近战攻击，
     * 子类（如FightingNeko）可重写此方法使用自己的攻击AI
     */
    protected void tickHatred() {
        if (this.hatredTarget == null) return;
        if (!this.hatredTarget.isAlive() || this.hatredCooldown <= 0) {
            clearHatred();
            return;
        }
        this.hatredCooldown--;
        // 通过大脑提交战斗移动意图，由大脑统一仲裁
        nekoBrain.submitMove(this.hatredTarget,
                this.getAttributeValue(Attributes.MOVEMENT_SPEED) * 1.2,
                org.cneko.toneko.common.mod.entities.ai.BehaviorPriority.COMBAT, this);
        tryHatredAttack();
        trySendHatredMessage();
    }

    /**
     * 战斗中向仇恨目标发送消息，群殴时自动降低频率避免刷屏
     */
    protected void trySendHatredMessage() {
        if (this.level().isClientSide()) return;
        if (!(this.hatredTarget instanceof Player player)) return;
        if (this.getCustomName() == null || this.getName().getString().equals("null")) {
            this.setCustomName(Component.literal(NekoNameRegistry.getRandomName()));
        }
        if (hatredMessageCooldown > 0) {
            hatredMessageCooldown--;
            return;
        }
        // 统计附近同样在攻击该玩家的猫娘数量，越多则每只发消息间隔越长
        long attackingNekos = this.level().getEntitiesOfClass(NekoEntity.class,
                this.getBoundingBox().inflate(20),
                n -> n != this && player.equals(n.hatredTarget) && n.isAlive()
        ).size();
        hatredMessageCooldown = 60 + (int)(attackingNekos * 30);
        int i = this.random.nextInt(15);
        player.sendSystemMessage(Component.translatable("message.toneko.neko.hatred_attack." + i, this.getName()));
    }

    /**
     * 清除仇恨状态
     */
    protected void clearHatred() {
        this.hatredTarget = null;
        this.hatredAttackCooldown = 0;
        this.setTarget(null);
        this.setAggressive(false);
        // 移除攻击力加成
        AttributeInstance attr = this.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attr != null) {
            attr.removeModifier(HATRED_ATTACK_BOOST_ID);
        }
        this.removeEffect(MobEffects.STRENGTH);
    }

    /**
     * 是否有活跃的仇恨目标
     */
    private boolean hasHatredTarget() {
        return this.hatredTarget != null && this.hatredTarget.isAlive() && this.hatredCooldown > 0;
    }

    /**
     * 触发萝莉防狼警报：播放警报声音，并使周围所有Neko对攻击者产生攻击欲望
     */
    public void triggerLoliAlarm(Player attacker) {
        if (!this.level().isClientSide()) {
            // 播放警报声音
            this.level().playSound(
                    null,
                    this.blockPosition(),
                    ToNekoSoundEvents.NEKO_ALARM,
                    SoundSource.HOSTILE,
                    1.0F,
                    1.0F
            );

            // 使周围所有Neko对攻击者产生攻击欲望（20格范围）
            List<NekoEntity> nearbyNekos = this.level().getEntitiesOfClass(NekoEntity.class,
                    this.getBoundingBox().inflate(20), LivingEntity::isAlive);
            boolean hasFightingNeko = false;
            for (NekoEntity neko : nearbyNekos) {
                if (neko.hasOwner(attacker.getUUID())) continue; // 不攻击自己的主人
                if (neko instanceof FightingNekoEntity) hasFightingNeko = true;
                // 使用通用仇恨系统设置追击
                neko.setLastHurtByMob(attacker);
                neko.setHatredTarget(attacker, HATRED_DEFAULT_DURATION);
                // 立即发动一次攻击，确保即时反馈
                neko.equipBestMeleeWeapon();
                neko.doHurtTarget((net.minecraft.server.level.ServerLevel) neko.level(), attacker);
            }
            // 附近有FightingNeko时，召唤一道纯视觉闪电劈向玩家，伤害仅对玩家生效
            if (hasFightingNeko) {
                LightningBolt lightning = new LightningBolt((net.minecraft.world.entity.EntityType<LightningBolt>) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("lightning_bolt")), this.level());
                lightning.setPos(attacker.getX(), attacker.getY(), attacker.getZ());
                lightning.setVisualOnly(true);
                this.level().addFreshEntity(lightning);
                org.cneko.toneko.common.mod.util.EntityHurtUtil.hurt(attacker, this.damageSources().lightningBolt(), 5.0f);
            }
        }
    }

    /**
     * 判断物品是否为武器（剑、斧、远程武器等）
     */
    private boolean isWeapon(ItemStack stack) {
        return stack.is(net.minecraft.tags.ItemTags.SWORDS)
                || stack.is(net.minecraft.tags.ItemTags.AXES)
                || stack.is(Items.BOW)
                || stack.is(Items.CROSSBOW)
                || stack.is(Items.TRIDENT);
    }

    /**
     * 在背包中寻找攻击伤害最高的近战武器并切换到该武器
     */
    protected void equipBestMeleeWeapon() {
        int bestSlot = -1;
        double bestDamage = 0.0;

        for (int i = 0; i < this.inventory.items.size(); i++) {
            ItemStack stack = this.inventory.items.get(i);
            if (!stack.isEmpty()) {
                double damage = getMeleeWeaponDamage(stack);
                if (damage > bestDamage) {
                    bestDamage = damage;
                    bestSlot = i;
                }
            }
        }

        if (bestSlot >= 0) {
            this.inventory.selected = bestSlot;
            this.setItemSlot(EquipmentSlot.MAINHAND, this.inventory.items.get(bestSlot));
        }
    }

    /**
     * 计算物品作为近战武器的攻击伤害，非近战武器返回0
     */
    protected double getMeleeWeaponDamage(ItemStack stack) {
        if (!stack.is(net.minecraft.tags.ItemTags.SWORDS)
                && !stack.is(net.minecraft.tags.ItemTags.AXES)
                && !stack.is(Items.TRIDENT)
                && !stack.is(Items.MACE)) {
            return 0.0;
        }
        double[] damage = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE)) {
                damage[0] += modifier.amount();
            }
        });
        return damage[0];
    }

    /**
     * 吃掉或存起一份食物。
     * <p>契约：方法成功返回 true 时，传入的 stack 恰好被消耗 1 个——
     * 饥饿分支由 {@code eat()} 内部消耗；饱腹分支存入背包副本后显式 shrink(1)。
     * 调用方无需再对同一 stack 执行 shrink/removeItem。</p>
     */
    public boolean eatOrStoreFood(ItemStack stack){
        if (stack.isEmpty() || !stack.has(DataComponents.FOOD)) {
            // 不处理
            return false;
        }
        FoodProperties food = stack.getItem().components().get(DataComponents.FOOD);
        if (food != null){
            if(this.getHealth() < this.getMaxHealth() ){
                this.heal(food.nutrition());
                stack.finishUsingItem(this.level(), this);
            }else {
                if (this.getInventory().isFull()) return false;
                this.getInventory().add(stack.copy());
                stack.shrink(1); // 维持"成功即消耗 1 个"的契约
            }
            return true;
        }
        return false;
    }



    public void hurtByPlayer(Player player){
        if (this.isAlive()) {
            sendHurtMessageToPlayer(player);
        }
    }

    public void sendHurtMessageToPlayer(Player player){
        if (player instanceof ServerPlayer) {
            var moe = this.getMoeTags();
            var name = this.getName();
            if (moe.contains("yandere")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.yandere",15,name));
            }else if (moe.contains("chunibyo")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.chunibyo",5,name));
            }else if (moe.contains("mesugaki")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.mesugaki",14,name));
            }else if (moe.contains("tsundere")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.tsundere",5,name));
            } else if (moe.contains("tennen_boke")) {
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.tennen_boke",5,name));
            }else if (moe.contains("shoakuma")) {
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.shoakuma",14,name));
            }else if (moe.contains("haraguro")) {
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.haraguro",13,name));
            }else if (moe.contains("narenareshi")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.narenareshi",15,name));
            }else if (moe.contains("shizukana")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.shizukana",15,name));
            }else if (moe.contains("gentleness")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.gentleness",15,name));
            }else if (moe.contains("baka")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.baka",13,name));
            }else if (moe.contains("dojikko")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.dojikko",12,name));
            }else if (moe.contains("yowaki")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.yowaki",14,name));
            }else if (moe.contains("paranoia")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.paranoia",15,name));
            }else if (moe.contains("yuri")){
                player.sendSystemMessage(randomTranslatabledComponent(random,"message.toneko.neko.on_hurt.yuri",12,name));
            }
            else {
                int r = random.nextInt(6);
                player.sendSystemMessage(Component.translatable("message.toneko.neko.on_hurt." + r, this.getName()));
            }
        }
    }

    public String generateAIPrompt(Player player) {
        return PromptRegistry.generatePrompt(this,(INeko) player,ConfigUtil.getAIPrompt());
    }

    @Override
    public @NotNull Component getTypeName() {return super.getTypeName();}

    public String getDescription() {
        return Component.translatable(getType().getDescriptionId()+".des").getString();
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public LivingEntity getEntity() {
        return this;
    }

    @Override
    public boolean isPlayer() {
        return false;
    }

    @Override
    public boolean isNeko() {
        return true;
    }

    /**
     * 是否因萌属性（yowaki/paranoia）而逃离陌生人。
     * 子类可重写以定制行为（如诺艾尔是陪伴型，不应逃离）。
     */
    public boolean shouldFleeFromStrangers() {
        return this.getMoeTags().contains("yowaki") || this.getMoeTags().contains("paranoia");
    }

    @Override
    public int getNekoAge() {
        return this.getAge();
    }

    @Override
    public void setNekoAge(int age) {
        this.setAge(age);
    }

    public static final EntityDataAccessor<Float> NEKO_LEVEL_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.FLOAT);
    @Override
    public float getNekoLevel() {
        if (this.level() != null && this.level().isClientSide()) {
            return entityData.get(NEKO_LEVEL_ID);
        }
        return (float) NekoLevelRegistry.computeTotal(this);
    }

    @Override
    @Deprecated
    public void setNekoLevel(float nekoLevel) {
        // no-op — retained for binary compatibility only
    }

    @Override
    public CompoundTag getNekoLevelFactorData() {
        return nekoLevelFactorData;
    }

    @Override
    public void setNekoLevelFactorData(CompoundTag data) {
        this.nekoLevelFactorData = data;
    }

    private Map<UUID,Owner> owners = new HashMap<>();
    @Override
    public Map<UUID, Owner> getOwners() {
        return owners;
    }

    /** 持久化的 AI 聊天存储 ID（实体 UUID 变化时保持不变，NBT 持久化） */
    private String aiStorageId;
    private static final String AI_STORAGE_ID_TAG = "AIStorageId";
    /** AI 写的日记条目（每篇一个完整字符串：元数据行+正文），NBT 持久化，上限 {@link NekoDiary#MAX_DIARY_ENTRIES} 篇删最旧 */
    private final List<String> diaryEntries = new ArrayList<>();
    private long lastDiaryWriteTime;
    /** 上次通过 AI 动作改变好感度的游戏 tick（0 = 从未改变过），用于 change_affection 冷却 */
    private long lastAffectionChangeTime;
    private static final String DIARY_ENTRIES_TAG = "DiaryEntries";
    private static final String LAST_DIARY_WRITE_TIME_TAG = "LastDiaryWriteTime";
    private static final String LAST_AFFECTION_CHANGE_TIME_TAG = "LastAffectionChangeTime";
    @Override
    public String getAIStorageId() {
        if (aiStorageId == null) {
            aiStorageId = UUID.randomUUID().toString();
            // 首次生成时把旧路径（当前 UUID）下的聊天记录迁移到新路径，避免历史丢失
            AIUtil.migrateNekoStorage(this.getUUID().toString(), aiStorageId);
        }
        return aiStorageId;
    }

    /** 日记条目（不可修改视图；每篇 = 元数据行 + 换行 + 正文） */
    public List<String> getDiaryEntries() {
        return Collections.unmodifiableList(diaryEntries);
    }

    /** 追加一篇日记，超出配置上限删最旧 */
    public void appendDiaryEntry(String entry) {
        diaryEntries.add(entry);
        int max = NekoDiary.maxDiaryEntries();
        while (diaryEntries.size() > max) {
            diaryEntries.remove(0);
        }
    }

    /** 上次写日记的游戏 tick（0 = 从未写过） */
    public long getLastDiaryWriteTime() {
        return lastDiaryWriteTime;
    }

    public void setLastDiaryWriteTime(long ticks) {
        this.lastDiaryWriteTime = ticks;
    }

    /** 上次通过 AI 动作改变好感度的游戏 tick（0 = 从未改变过） */
    public long getLastAffectionChangeTime() {
        return lastAffectionChangeTime;
    }

    public void setLastAffectionChangeTime(long ticks) {
        this.lastAffectionChangeTime = ticks;
    }

    private List<BlockedWord> blockedWords = new ArrayList<>();
    @Override
    public List<BlockedWord> getBlockedWords() {
        return blockedWords;
    }

    public static final EntityDataAccessor<String> NICKNAME_ID = SynchedEntityData.defineId(NekoEntity.class, EntityDataSerializers.STRING);
    @Override
    public @NotNull String getNickName() {
        return entityData.get(NICKNAME_ID);
    }
    @Override
    public void setNickName(String name) {
        this.entityData.set(NICKNAME_ID, name != null ? name : "");
    }

    private List<Quirk> quirks = new ArrayList<>();
    @Override
    public List<Quirk> getQuirks() {
        return quirks;
    }

    @Override
    public boolean checkSpawnRules(@NotNull LevelAccessor level, @NotNull EntitySpawnReason reason) {
        return true;
    }

    @SuppressWarnings("unchecked")
    @Override
    public @NotNull EntityType<? extends NekoEntity> getType() {
        return (EntityType<? extends NekoEntity>) super.getType();
    }

    // ------------------------------- 遗传系统相关 -------------------------------

    @Override
    public Genome getGenome() { return this.genome; }

    @Override
    public void setGenome(Genome genome) { this.genome = genome; }

    @Override
    public CompoundTag getGeneticData() { return this.geneticData; }

    @Override
    public List<ExpressedTrait> getActiveTraits() { return this.activeTraits; }

    @Override
    public List<Goal> getActiveGeneticGoals() { return this.activeGeneticGoals; }

    @Override
    public void expressTraits() {
        if (!this.level().isClientSide()) {
            // 萌属性完全由基因决定：先清空旧值（包括历史上随机生成的残留），再按基因表达
            this.setMoeTags(List.of());
            this.genome.express(this);

            // 同步胸部大小缩放值到客户端
            float chestScale = this.geneticData.contains("chest_scale")
                    ? this.geneticData.getFloatOr("chest_scale", 0f)
                    : 1.0f;
            this.entityData.set(CHEST_SCALE_ID, chestScale);

            // 同步给客户端
            this.setSkin(this.getSkin());
            this.setMoeTags(this.getMoeTags());
        }
    }

    public float getChestScale() {
        return this.entityData.get(CHEST_SCALE_ID);
    }

    @Override
    public double getNekoAgeScale() {
        return this.entityData.get(AGE_SCALE_ID);
    }

    private double computeAgeScale() {
        int age = this.getNekoAge();
        int maxAge = this.getMaxAge();
        if (age >= 0) return 1.0;
        return 0.3 + 0.7 * (1.0 + (double) age / maxAge);
    }

    // 初始生成时的随机基因分配
    @Override
    public @NotNull SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData spawnData) {
        // 对所有非繁殖的生成方式分配基因（覆盖刷怪蛋、SPAWNER、TRIGGERED、指令等）
        // 繁殖走的 mate()→spawnChildFromBreeding() 流程已单独处理基因
        if (reason != EntitySpawnReason.BREEDING) {
            // 生成两套随机配子并结合，模拟”野生猫娘基因库”
            Gamete gamete1 = Genome.generateFallbackGamete(this.random, ToNekoLocus.NEKO_KARYOTYPE);
            Gamete gamete2 = Genome.generateFallbackGamete(this.random, ToNekoLocus.NEKO_KARYOTYPE);
            this.setGenome(Genome.combine(gamete1, gamete2, ToNekoLocus.NEKO_KARYOTYPE));

            // 初始化名字等基础信息
            if (!this.hasCustomName()) {
                this.setCustomName(Component.literal(NekoNameRegistry.getRandomName()));
            }
            this.expressTraits();
        }
        // 随机化皮肤、体型、速度、萌属性等（对所有生成方式生效）
        this.randomize();
        return super.finalizeSpawn(level, difficulty, reason, spawnData);
    }



    public static AttributeSupplier.Builder createNekoAttributes(){
        // 26.x：TemptGoal#canUse 直接读 Attributes.TEMPT_RANGE（原版 Animal 属性自带 10.0），
        // 未注册会导致 getAttributeValue NPE
        return createMobAttributes().add(Attributes.ATTACK_DAMAGE).add(Attributes.ATTACK_SPEED)
                .add(ToNekoAttributes.NEKO_DEGREE).add(ToNekoAttributes.MAX_NEKO_ENERGY)
                .add(Attributes.TEMPT_RANGE, 10.0);
    }

    private static void systemMsg(net.minecraft.world.entity.LivingEntity target, net.minecraft.network.chat.Component msg) {
        if (target instanceof Player player) player.sendSystemMessage(msg);
    }
}

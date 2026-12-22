package org.cneko.toneko.common.mod.client.renderers;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.cneko.toneko.common.mod.client.renderers.layers.NekoArmorLayer;
import org.cneko.toneko.common.mod.entities.NekoEntity;
import org.cneko.toneko.common.mod.entities.SeatEntity;
import org.cneko.toneko.common.util.ConfigUtil;
import com.geckolib.constant.DataTickets;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.HumanoidArm;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.ItemInHandGeoLayer;
import com.geckolib.renderer.GeoEntityRenderer;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.cneko.toneko.common.mod.util.ResourceLocationUtil.toNekoLoc;

/**
 * 猫娘实体渲染器（GeckoLib）。
 *
 * <h2>26.x / GeckoLib 5.5 迁移说明</h2>
 * 旧的 preRender/renderRecursively 直接绘制挂钩已被提交式渲染管线取代：
 * <ul>
 *   <li>幼体/坐下/游泳姿态变换 → {@link #firePreRenderEvent}；</li>
 *   <li>胸部按基因缩放 → {@link #applyAnimationControllers} 修改骨骼快照；</li>
 *   <li>手持物品渲染 → 内置 {@link ItemInHandGeoLayer}（新版跟随手腕，经典版沿用手臂）；</li>
 *   <li>盔甲渲染层 → {@link NekoArmorLayer}（基于新版 ItemArmorGeoLayer）。</li>
 * </ul>
 */
public class NekoRenderer<T extends NekoEntity> extends GeoEntityRenderer<T, TonekoLivingEntityGeoState> {
    /** 当前渲染的猫娘实体（capture 阶段写入渲染状态，供模型/动画阶段读取） */
    public static final DataTicket<NekoEntity> TONEKO_ENTITY =
            DataTicket.create("toneko:neko_entity", NekoEntity.class);

    private static final DataTicket<Identifier> LAST_MODEL = DataTicket.create("toneko:last_neko_model", Identifier.class);
    private static final DataTicket<Boolean> ARTICULATED = DataTicket.create("toneko:articulated", Boolean.class);

    public NekoRenderer(EntityRendererProvider.Context context) {
        this(context, new NekoModel<>(context.getResourceManager()));
    }

    public NekoRenderer(EntityRendererProvider.Context context, GeoModel<T> model) {
        super(context, model);
        this.withRenderLayer(new NekoArmorLayer<>(this, context));
        this.withRenderLayer(new ItemInHandGeoLayer<T, Void, TonekoLivingEntityGeoState>(context, this) {
            @Override
            protected RenderData renderDataForHand(String bone, HumanoidArm arm, T entity, TonekoLivingEntityGeoState state) {
                if (!state.getGeckolibData(ARTICULATED)) {
                    bone = arm == HumanoidArm.RIGHT ? "RightArm" : "LeftArm";
                }
                return super.renderDataForHand(bone, arm, entity, state);
            }
        });
    }

    @Override
    public TonekoLivingEntityGeoState createRenderState(T neko, Void unused) {
        return new TonekoLivingEntityGeoState();
    }

    /** 是否显示猫娘身上的盔甲（含丝袜）；渲染时实时读配置，避免 ConfigUtil 引用 client 类 */
    public static boolean isArmorDisplayEnabled() {
        return ConfigUtil.CONFIG.getBooleanOr("client.neko_armor.display", false);
    }

    @Override
    public void captureDefaultRenderState(T neko, Void unused,
                                          TonekoLivingEntityGeoState state,
                                          float partialTick) {
        super.captureDefaultRenderState(neko, unused, state, partialTick);
        // 实体引用入状态：供模型纹理选择、动画缩放与预渲染变换读取
        state.addGeckolibData(TONEKO_ENTITY, neko);
        Identifier model = getGeoModel().getModelResource(state);
        state.addGeckolibData(ARTICULATED, model.getPath().startsWith("neko/variants/"));

        // GeckoLib 按实体保留时间线。即使动作同名，换骨架后也必须重新解析关键帧。
        var manager = state.getGeckolibData(DataTickets.ANIMATABLE_MANAGER);
        Identifier previous = manager.getAnimatableData(LAST_MODEL);
        if (!model.equals(previous)) {
            if (previous != null) manager.getAnimationControllers().values().forEach(controller -> controller.reset());
            manager.setAnimatableData(LAST_MODEL, model);
        }
    }

    @Override
    public boolean firePreRenderEvent(RenderPassInfo<TonekoLivingEntityGeoState> info,
                                      SubmitNodeCollector collector) {
        PoseStack poseStack = info.poseStack();
        T neko = (T) info.renderState().getGeckolibData(TONEKO_ENTITY);
        if (neko != null) {
            if (neko.isNekoBaby()) {
                poseStack.scale(0.5F, 0.5F, 0.5F); // 将幼年实体的尺寸缩小为原来的一半
            }
            if (info.renderState().getGeckolibData(ARTICULATED)) {
                // 新骨架约 36 像素高，坐下和趴下的重心位移已在 Root 动画内。
                poseStack.scale(0.84F, 0.84F, 0.84F);
                return true;
            }
            // 坐下时向下移动
            if (neko.isSitting() || neko.getVehicle() instanceof SeatEntity seat && seat.isTeaSeat()) {
                poseStack.translate(0, -0.7, 0);
            }
            // 游泳/爬行时向下移动
            if (neko.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {
                poseStack.translate(0, -0.5, 0);
            }
        }
        return true;
    }

    @Override
    public void applyAnimationControllers(
            RenderPassInfo<TonekoLivingEntityGeoState> info,
            BoneSnapshots snapshots) {
        super.applyAnimationControllers(info, snapshots);
        // 根据基因表达缩放胸部骨骼
        T neko = (T) info.renderState().getGeckolibData(TONEKO_ENTITY);
        if (neko != null) {
            float scale = neko.getChestScale();
            snapshots.ifPresent("chest", snapshot -> snapshot.setScale(scale, scale, scale));
        }
    }

    public static class NekoModel<T extends NekoEntity> extends GeoModel<T> {
        private static final Identifier COMMON = toNekoLoc("neko/common");
        private final Map<String, Identifier> variants = new HashMap<>();

        protected NekoModel() {} // Boss 自有模型

        // 资源重载时随渲染器一起重建。经典猫娘用空表覆盖映射，复用原资源路径及第三方皮肤。
        NekoModel(ResourceManager resources) {
            try (var reader = resources.openAsReader(toNekoLoc("neko/variants.json"))) {
                JsonParser.parseReader(reader).getAsJsonObject().asMap().forEach((skin, value) -> {
                    String name = value.getAsString();
                    Identifier id = toNekoLoc("neko/variants/" + name);
                    variants.put(skin, id);
                    variants.put(name, id);
                });
            } catch (IOException | RuntimeException e) {
                variants.clear();
                LogUtils.getLogger().warn("Failed to load neko variants, using classic skins", e);
            }
            // Holly 没有旧版皮肤，经典资源包清空变种表后仍需保留她的礼盒骨骼。
            variants.putIfAbsent("holly", toNekoLoc("neko/variants/holly"));
        }

        @Override
        public Identifier getModelResource(GeoRenderState state) {
            NekoEntity neko = state.getGeckolibData(TONEKO_ENTITY);
            return neko == null ? COMMON : variants.getOrDefault(neko.getSkin(), COMMON);
        }

        @Override
        public Identifier getTextureResource(GeoRenderState state) {
            NekoEntity neko = state.getGeckolibData(TONEKO_ENTITY);
            String skin = neko == null ? "aquarter" : neko.getSkin();
            Identifier variant = variants.get(skin);
            if (variant != null) return toNekoLoc("textures/" + variant.getPath() + ".png");
            Identifier texture = Identifier.tryBuild(COMMON.getNamespace(), "textures/neko/" + skin + ".png");
            return texture != null && checkResource(texture) ? texture : toNekoLoc("textures/neko/aquarter.png");
        }

        @Override
        public Identifier getAnimationResource(T animatable) {
            return variants.getOrDefault(animatable.getSkin(), COMMON);
        }
    }

    public static ResourceManager getResourceManager(){
        return net.minecraft.client.Minecraft.getInstance().getResourceManager();
    }
    public static boolean checkResource(Identifier location){
        try {
            Optional<Resource> resource = getResourceManager().getResource(location);
            return resource.isPresent();
        } catch (Exception e) {
            return false;
        }
    }
}

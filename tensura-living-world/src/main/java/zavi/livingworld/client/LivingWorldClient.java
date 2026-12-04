package zavi.livingworld.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityType;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import zavi.livingworld.FolkEntity;
import zavi.livingworld.LivingWorld;
import zavi.livingworld.RaiderEntity;

import java.util.EnumMap;
import java.util.Map;

/**
 * How the people and the raiders are drawn: all on the game's own
 * two-legged model, each with its own picture and size. A raider's arms
 * show what it is about to do, which is how a player reads its attacks.
 */
public class LivingWorldClient implements ClientModInitializer {
    public static final EntityModelLayer BODY = new EntityModelLayer(LivingWorld.id("person"), "main");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(BODY, () -> TexturedModelData.of(BipedEntityModel.getModelData(Dilation.NONE, 0f), 128, 128));
        for (EntityType<FolkEntity> type : java.util.List.of(LivingWorld.FOLK, LivingWorld.SOLDIER, LivingWorld.LEADER, LivingWorld.LEGEND)) {
            EntityRendererRegistry.register(type, FolkRenderer::new);
        }
        EntityRendererRegistry.register(LivingWorld.VILLAIN, VillainRenderer::new);
        for (zavi.livingworld.WildEntity.Kind kind : zavi.livingworld.WildEntity.Kind.values()) {
            EntityRendererRegistry.register(zavi.livingworld.WildEntity.TYPES.get(kind), ctx -> new WildRenderer(ctx, kind));
        }
        for (EntityType<RaiderEntity> type : java.util.List.of(LivingWorld.GRUNT, LivingWorld.BRUTE, LivingWorld.SHAMAN, LivingWorld.CHIEF)) {
            EntityRendererRegistry.register(type, RaiderRenderer::new);
        }
    }

    static class FolkModel extends BipedEntityModel<FolkEntity> {
        FolkModel(net.minecraft.client.model.ModelPart root) {
            super(root);
        }

        @Override
        public void setAngles(FolkEntity who, float limb, float limbDistance, float age, float headYaw, float headPitch) {
            super.setAngles(who, limb, limbDistance, age, headYaw, headPitch);
            if (who.isCasting()) {   // both hands lifted while a spell is gathered
                rightArm.pitch = -2.4f + MathHelper.sin(age * 0.5f) * 0.1f;
                leftArm.pitch = -2.4f - MathHelper.sin(age * 0.5f) * 0.1f;
                rightArm.roll = -0.3f;
                leftArm.roll = 0.3f;
            }
        }
    }

    static class FolkRenderer extends MobEntityRenderer<FolkEntity, FolkModel> {
        private final Map<FolkEntity.Look, Identifier> pictures = new EnumMap<>(FolkEntity.Look.class);

        FolkRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new FolkModel(ctx.getPart(BODY)), 0.45f);
            addFeature(new HeldItemFeatureRenderer<>(this, ctx.getHeldItemRenderer()));
            for (FolkEntity.Look look : FolkEntity.Look.values()) {
                pictures.put(look, LivingWorld.id("textures/entity/" + look.texture() + ".png"));
            }
        }

        @Override
        public Identifier getTexture(FolkEntity who) {
            return pictures.get(who.look());
        }

        @Override
        protected void scale(FolkEntity who, MatrixStack matrices, float tickDelta) {
            float s = who.look().scale;
            matrices.scale(s, s, s);
        }
    }

    static class RaiderModel extends BipedEntityModel<RaiderEntity> {
        RaiderModel(net.minecraft.client.model.ModelPart root) {
            super(root);
        }

        @Override
        public void setAngles(RaiderEntity who, float limb, float limbDistance, float age, float headYaw, float headPitch) {
            super.setAngles(who, limb, limbDistance, age, headYaw, headPitch);
            body.pitch = 0.12f;   // orcs stoop
            switch (who.stance()) {
                case RaiderEntity.GUARD -> {            // shield arm across the body
                    leftArm.pitch = -1.3f;
                    leftArm.yaw = 0.9f;
                    rightArm.pitch = -0.4f;
                }
                case RaiderEntity.CLEAVE -> {           // weapon drawn far back over the shoulder
                    rightArm.pitch = -2.9f;
                    rightArm.roll = 0.5f;
                    leftArm.pitch = -2.6f;
                    leftArm.roll = -0.5f;
                    body.yaw = 0.5f;
                }
                case RaiderEntity.CHARGE_WIND -> {      // crouched, head down
                    body.pitch = 0.6f;
                    head.pitch = 0.5f;
                    rightArm.pitch = 0.9f;
                    leftArm.pitch = 0.9f;
                }
                case RaiderEntity.CHARGING -> {
                    body.pitch = 0.75f;
                    head.pitch = -0.2f;
                    rightArm.pitch = 1.2f;
                    leftArm.pitch = 1.2f;
                }
                case RaiderEntity.DAZED -> {            // swaying, arms hanging
                    head.pitch = 0.7f;
                    head.roll = MathHelper.sin(age * 0.35f) * 0.3f;
                    body.roll = MathHelper.sin(age * 0.2f) * 0.12f;
                    rightArm.pitch = 0.3f;
                    leftArm.pitch = 0.3f;
                }
                case RaiderEntity.CAST -> {             // staff raised and shaking
                    rightArm.pitch = -2.7f + MathHelper.sin(age * 0.8f) * 0.12f;
                    leftArm.pitch = -1.2f;
                    leftArm.yaw = 0.4f;
                }
                case RaiderEntity.ROAR -> {             // arms flung wide, head back
                    head.pitch = -0.7f;
                    rightArm.pitch = -1.0f;
                    rightArm.roll = 1.6f;
                    leftArm.pitch = -1.0f;
                    leftArm.roll = -1.6f;
                    body.pitch = -0.1f;
                }
                default -> { }
            }
            hat.copyTransform(head);
        }
    }

    static class RaiderRenderer extends MobEntityRenderer<RaiderEntity, RaiderModel> {
        RaiderRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new RaiderModel(ctx.getPart(BODY)), 0.6f);
            addFeature(new HeldItemFeatureRenderer<>(this, ctx.getHeldItemRenderer()));
        }

        @Override
        public Identifier getTexture(RaiderEntity who) {
            return LivingWorld.id("textures/entity/orc_" + who.kind().name().toLowerCase(java.util.Locale.ROOT) + ".png");
        }

        public static float size(RaiderEntity.Kind kind) {
            return switch (kind) {
                case GRUNT -> 1.1f;
                case BRUTE -> 1.3f;
                case SHAMAN -> 1.05f;
                case CHIEF -> 1.7f;
            };
        }

        @Override
        protected void scale(RaiderEntity who, MatrixStack matrices, float tickDelta) {
            float s = size(who.kind());
            matrices.scale(s, s, s);
        }
    }

    static class VillainModel extends BipedEntityModel<zavi.livingworld.VillainEntity> {
        VillainModel(net.minecraft.client.model.ModelPart root) {
            super(root);
        }

        @Override
        public void setAngles(zavi.livingworld.VillainEntity who, float limb, float limbDistance, float age, float headYaw, float headPitch) {
            super.setAngles(who, limb, limbDistance, age, headYaw, headPitch);
            if (who.stance() == zavi.livingworld.VillainEntity.CAST) {   // one hand thrust out at its enemy, the other drawn back, leaning into it
                rightArm.pitch = -1.6f + MathHelper.sin(age * 0.6f) * 0.08f;
                rightArm.yaw = -0.15f;
                leftArm.pitch = 0.5f;
                leftArm.roll = -0.5f;
                body.yaw = -0.25f;
                head.pitch += 0.1f;
            } else {   // at rest a villain stands easy, arms a little out, breathing slowly
                rightArm.roll = 0.12f + MathHelper.sin(age * 0.06f) * 0.03f;
                leftArm.roll = -0.12f - MathHelper.sin(age * 0.06f) * 0.03f;
            }
            hat.copyTransform(head);
        }
    }

    static class VillainRenderer extends MobEntityRenderer<zavi.livingworld.VillainEntity, VillainModel> {
        private final Map<zavi.livingworld.VillainEntity.Who, Identifier> pictures = new EnumMap<>(zavi.livingworld.VillainEntity.Who.class);

        VillainRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new VillainModel(ctx.getPart(BODY)), 0.5f);
            addFeature(new HeldItemFeatureRenderer<>(this, ctx.getHeldItemRenderer()));
            for (zavi.livingworld.VillainEntity.Who who : zavi.livingworld.VillainEntity.Who.values()) {
                pictures.put(who, LivingWorld.id("textures/entity/villain_" + who.id + ".png"));
            }
        }

        @Override
        public Identifier getTexture(zavi.livingworld.VillainEntity who) {
            return pictures.get(who.who());
        }

        @Override
        protected void scale(zavi.livingworld.VillainEntity who, MatrixStack matrices, float tickDelta) {
            float s = who.who().scale;
            matrices.scale(s, s, s);
        }
    }

    /** A wild creature (1.8.0): its kind's own model and picture, and a second picture of what shines in the dark. */
    static class WildRenderer extends MobEntityRenderer<zavi.livingworld.WildEntity, WildModel> {
        private final Identifier picture;

        WildRenderer(EntityRendererFactory.Context ctx, zavi.livingworld.WildEntity.Kind kind) {
            super(ctx, WildModel.load(ctx.getResourceManager(), kind.id), 0.4f);
            shadowRadius = model.shadow;
            picture = LivingWorld.id("textures/entity/wild/" + kind.id + ".png");
            if (model.glow) {
                Identifier lit = LivingWorld.id("textures/entity/wild/" + kind.id + "_glow.png");
                addFeature(new net.minecraft.client.render.entity.feature.FeatureRenderer<>(this) {
                    @Override
                    public void render(MatrixStack matrices, net.minecraft.client.render.VertexConsumerProvider buffers, int light, zavi.livingworld.WildEntity who,
                                       float limb, float limbDistance, float tickDelta, float age, float headYaw, float headPitch) {
                        getContextModel().render(matrices, buffers.getBuffer(net.minecraft.client.render.RenderLayer.getEyes(lit)), 0xF000F0,
                                net.minecraft.client.render.OverlayTexture.DEFAULT_UV, 0xFFFFFFFF);
                    }
                });
            }
        }

        @Override
        public Identifier getTexture(zavi.livingworld.WildEntity who) {
            return picture;
        }

        @Override
        public void render(zavi.livingworld.WildEntity who, float yaw, float tickDelta, MatrixStack matrices, net.minecraft.client.render.VertexConsumerProvider buffers, int light) {
            if (who.stance() != zavi.livingworld.WildEntity.BURROWED) {   // gone under the ground
                super.render(who, yaw, tickDelta, matrices, buffers, light);
            }
        }

        @Override
        protected void scale(zavi.livingworld.WildEntity who, MatrixStack matrices, float tickDelta) {
            matrices.scale(model.scale, model.scale, model.scale);
        }
    }
}

package zavi.psychonether.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.EyesFeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import zavi.psychonether.DemonEntity;
import zavi.psychonether.PsychoNether;
import zavi.psychonether.Rank;

/** What a player's game needs to draw the demons. */
public class PsychoNetherClient implements ClientModInitializer {
    public static final EntityModelLayer LAYER = new EntityModelLayer(PsychoNether.id("demon"), "main");
    public static final EntityModelLayer CITIZEN = new EntityModelLayer(PsychoNether.id("citizen"), "main");
    public static final EntityModelLayer DRAGON = new EntityModelLayer(PsychoNether.id("abyss_dragon"), "main");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(LAYER, DemonModel::data);
        net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlocks(RenderLayer.getCutout(), PsychoNether.SOULBLOOM, PsychoNether.EMBERTHORN);
        // The Nether's own blocks repainted: an ordinary resource pack inside the mod, on to start with, which a player can switch off.
        net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(PsychoNether.ID).ifPresent(mod ->
                net.fabricmc.fabric.api.resource.ResourceManagerHelper.registerBuiltinResourcePack(PsychoNether.id("hellscape"), mod,
                        net.minecraft.text.Text.literal("Psycho Nether: Hellscape"), net.fabricmc.fabric.api.resource.ResourcePackActivationType.DEFAULT_ENABLED));
        for (Rank rank : Rank.values()) {
            EntityRendererRegistry.register(PsychoNether.type(rank), ctx -> new Renderer(ctx, rank));
        }
        // A citizen is a plain person's shape (the same picture layout as the demons, without their extra parts).
        EntityModelLayerRegistry.registerModelLayer(CITIZEN, () -> net.minecraft.client.model.TexturedModelData.of(
                net.minecraft.client.render.entity.model.BipedEntityModel.getModelData(net.minecraft.client.model.Dilation.NONE, 0f), 128, 128));
        EntityRendererRegistry.register(PsychoNether.CITIZEN, ctx -> new MobEntityRenderer<zavi.psychonether.CitizenEntity, net.minecraft.client.render.entity.model.BipedEntityModel<zavi.psychonether.CitizenEntity>>(
                ctx, new net.minecraft.client.render.entity.model.BipedEntityModel<>(ctx.getPart(CITIZEN)), 0.5f) {
            @Override
            public Identifier getTexture(zavi.psychonether.CitizenEntity citizen) {
                return PsychoNether.id("textures/entity/citizen_" + zavi.psychonether.CitizenEntity.JOBS[citizen.job()] + ".png");
            }
        });
        EntityRendererRegistry.register(PsychoNether.GUARD, ctx -> new MobEntityRenderer<zavi.psychonether.GuardEntity, net.minecraft.client.render.entity.model.BipedEntityModel<zavi.psychonether.GuardEntity>>(
                ctx, new net.minecraft.client.render.entity.model.BipedEntityModel<>(ctx.getPart(CITIZEN)), 0.55f) {
            private final Identifier skin = PsychoNether.id("textures/entity/citizen_guard.png");

            @Override
            public Identifier getTexture(zavi.psychonether.GuardEntity guard) {
                return skin;
            }

            @Override
            protected void scale(zavi.psychonether.GuardEntity guard, MatrixStack matrices, float tickDelta) {
                matrices.scale(1.08f, 1.08f, 1.08f);
            }
        });
        EntityModelLayerRegistry.registerModelLayer(DRAGON, DragonModel::data);
        EntityRendererRegistry.register(PsychoNether.DRAGON, ctx -> new MobEntityRenderer<zavi.psychonether.DragonEntity, DragonModel>(ctx, new DragonModel(ctx.getPart(DRAGON)), 2.5f) {
            private final Identifier skin = PsychoNether.id("textures/entity/abyss_dragon.png");

            @Override
            public Identifier getTexture(zavi.psychonether.DragonEntity dragon) {
                return skin;
            }

            @Override
            protected void scale(zavi.psychonether.DragonEntity dragon, MatrixStack matrices, float tickDelta) {
                matrices.scale(2.6f, 2.6f, 2.6f);
            }
        });
    }

    /** Draws a demon at its rank's size, with the parts of it that glow in the dark. */
    static class Renderer extends MobEntityRenderer<DemonEntity, DemonModel> {
        private final Rank rank;
        private final Identifier skin;

        Renderer(EntityRendererFactory.Context ctx, Rank rank) {
            super(ctx, new DemonModel(ctx.getPart(LAYER)), 0.5f * rank.scale);
            this.rank = rank;
            this.skin = PsychoNether.id("textures/entity/" + rank.id + ".png");
            addFeature(new Glow(this, RenderLayer.getEyes(PsychoNether.id("textures/entity/" + rank.id + "_glow.png"))));
        }

        @Override
        public Identifier getTexture(DemonEntity demon) {
            return skin;
        }

        @Override
        protected void scale(DemonEntity demon, MatrixStack matrices, float tickDelta) {
            matrices.scale(rank.scale, rank.scale, rank.scale);
        }

        @Override
        protected RenderLayer getRenderLayer(DemonEntity demon, boolean showBody, boolean translucent, boolean showOutline) {
            return rank == Rank.SHADE && showBody ? RenderLayer.getEntityTranslucent(skin) : super.getRenderLayer(demon, showBody, translucent, showOutline);
        }
    }

    static class Glow extends EyesFeatureRenderer<DemonEntity, DemonModel> {
        private final RenderLayer layer;

        Glow(FeatureRendererContext<DemonEntity, DemonModel> context, RenderLayer layer) {
            super(context);
            this.layer = layer;
        }

        @Override
        public RenderLayer getEyesTexture() {
            return layer;
        }
    }
}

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
    public static final EntityModelLayer CALAMITY = new EntityModelLayer(PsychoNether.id("calamity_dragon"), "main");
    public static final EntityModelLayer HELLFANG = new EntityModelLayer(PsychoNether.id("hellfang"), "main");
    public static final EntityModelLayer TYRANT = new EntityModelLayer(PsychoNether.id("inferno_tyrant"), "main");
    public static final EntityModelLayer OOZE = new EntityModelLayer(PsychoNether.id("abyss_ooze"), "main");
    public static final EntityModelLayer JESTER = new EntityModelLayer(PsychoNether.id("moon_jester"), "main");
    public static final EntityModelLayer REAVER = new EntityModelLayer(PsychoNether.id("sky_reaver"), "main");
    public static final EntityModelLayer DRAGON = new EntityModelLayer(PsychoNether.id("abyss_dragon"), "main");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(LAYER, DemonModel::data);
        net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlocks(RenderLayer.getCutout(), PsychoNether.SOULBLOOM, PsychoNether.EMBERTHORN, PsychoNether.ABYSS_GRASS);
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
        EntityModelLayerRegistry.registerModelLayer(CALAMITY, CalamityModel::data);
        EntityModelLayerRegistry.registerModelLayer(HELLFANG, HellfangModel::data);
        EntityModelLayerRegistry.registerModelLayer(REAVER, ReaverModel::data);
        beast(PsychoNether.CALAMITY, "calamity_dragon", CALAMITY, CalamityModel::new, 5.5f, 5f);
        beast(PsychoNether.HELLFANG, "hellfang", HELLFANG, HellfangModel::new, 1.55f, 0.9f);
        beast(PsychoNether.REAVER, "sky_reaver", REAVER, ReaverModel::new, 2.2f, 1.6f);
        EntityModelLayerRegistry.registerModelLayer(TYRANT, TyrantModel::data);
        EntityModelLayerRegistry.registerModelLayer(OOZE, OozeModel::data);
        beast(PsychoNether.TYRANT, "inferno_tyrant", TYRANT, TyrantModel::new, 3.6f, 1.4f);
        EntityModelLayerRegistry.registerModelLayer(JESTER, JesterModel::data);
        beast(PsychoNether.JESTER, "moon_jester", JESTER, JesterModel::new, 1.8f, 0.8f);
        beast(PsychoNether.OOZE, "abyss_ooze", OOZE, OozeModel::new, 1.15f, 0.7f);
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

    /** A beast that is one picture, drawn at a size, with the parts of it that glow in the dark. */
    private static <T extends net.minecraft.entity.mob.MobEntity, M extends net.minecraft.client.render.entity.model.EntityModel<T>> void beast(
            net.minecraft.entity.EntityType<T> type, String name, EntityModelLayer layer, java.util.function.Function<net.minecraft.client.model.ModelPart, M> model, float scale, float shadow) {
        Identifier skin = PsychoNether.id("textures/entity/" + name + ".png");
        RenderLayer glow = RenderLayer.getEyes(PsychoNether.id("textures/entity/" + name + "_glow.png"));
        EntityRendererRegistry.register(type, ctx -> {
            MobEntityRenderer<T, M> renderer = new MobEntityRenderer<>(ctx, model.apply(ctx.getPart(layer)), shadow) {
                @Override
                public Identifier getTexture(T entity) {
                    return skin;
                }

                @Override
                protected void scale(T entity, MatrixStack matrices, float tickDelta) {
                    matrices.scale(scale, scale, scale);
                }

                {
                    addFeature(new EyesFeatureRenderer<T, M>(this) {
                        @Override
                        public RenderLayer getEyesTexture() {
                            return glow;
                        }
                    });
                }
            };
            return renderer;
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

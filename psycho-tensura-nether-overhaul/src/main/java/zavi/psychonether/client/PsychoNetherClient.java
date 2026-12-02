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

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(LAYER, DemonModel::data);
        for (Rank rank : Rank.values()) {
            EntityRendererRegistry.register(PsychoNether.type(rank), ctx -> new Renderer(ctx, rank));
        }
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

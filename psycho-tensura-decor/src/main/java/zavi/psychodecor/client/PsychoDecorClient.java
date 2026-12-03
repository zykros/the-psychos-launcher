package zavi.psychodecor.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.EmptyEntityRenderer;
import zavi.psychodecor.PsychoDecor;

/** What a player's game needs beyond the pictures: that a seat is drawn as nothing at all, and a window's glass as glass. */
public class PsychoDecorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(PsychoDecor.SEAT, EmptyEntityRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlock(PsychoDecor.block("cabin_window"), RenderLayer.getTranslucent());
    }
}

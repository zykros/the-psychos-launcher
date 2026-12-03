package zavi.psychodecor.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.EmptyEntityRenderer;
import zavi.psychodecor.PsychoDecor;

/** What a player's game needs beyond the pictures: to know that a seat is drawn as nothing at all. */
public class PsychoDecorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(PsychoDecor.SEAT, EmptyEntityRenderer::new);
    }
}

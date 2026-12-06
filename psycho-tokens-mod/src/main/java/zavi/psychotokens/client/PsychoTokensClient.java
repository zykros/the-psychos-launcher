package zavi.psychotokens.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import zavi.psychotokens.BeamPayload;

/** The part that runs in a player's game: it draws the beam over tokens on the ground. */
public class PsychoTokensClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Tells the server this game draws the beam itself (see BeamPayload).
        ClientPlayNetworking.registerGlobalReceiver(BeamPayload.ID, (payload, context) -> {});
        WorldRenderEvents.AFTER_ENTITIES.register(BeamRenderer::render);
        PetClient.register(); // the pet screen (its drawing of the pets is hooked in by a mixin)
    }
}

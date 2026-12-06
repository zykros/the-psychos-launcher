package zavi.skillextras.client;

import net.fabricmc.api.ClientModInitializer;

/**
 * The part of the mod that only a player's own game runs: it shows the
 * screen of a possession battle (DuelScreen).
 */
public class SkillExtrasClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // A possession battle: the server says how it stands, and this game shows the screen.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(zavi.skillextras.DuelNet.State.TYPE, (state, context) -> {
            if (context.client().screen instanceof DuelScreen open) {
                open.update(state);
            } else if (state.end() == 0) {
                context.client().setScreen(new DuelScreen(state));
            }
        });
    }
}

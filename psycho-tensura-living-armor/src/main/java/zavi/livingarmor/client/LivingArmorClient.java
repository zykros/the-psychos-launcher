package zavi.livingarmor.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import zavi.livingarmor.Config;
import zavi.livingarmor.Early;
import zavi.livingarmor.T;
import zavi.livingarmor.net.Net;

/** The part of the mod that only a player's game has: what is drawn, the screens and the keys. */
public class LivingArmorClient implements ClientModInitializer {
    public static final String KEYS = "key.categories.psycho_living_armor";
    public static KeyMapping RAISE;

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Early.CONSTRUCT, ConstructRenderer::new);
        RAISE = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.psycho_living_armor.raise", GLFW.GLFW_KEY_H, KEYS));
        ClientPlayNetworking.registerGlobalReceiver(Net.Settings.TYPE, (payload, context) -> context.client().execute(() -> {
            // a game that is its own server already has these numbers, and must go on writing to its own file
            if (!context.client().hasSingleplayerServer()) {
                Config.fromServer(payload.json());
            }
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Config.fromServer(null);
            LegionView.known = false;
        });
        ClientTickEvents.END_CLIENT_TICK.register(LivingArmorClient::tick);
    }

    private static void tick(Minecraft game) {
        if (game.player == null) {
            return;
        }
        while (RAISE.consumeClick()) {
            if (game.screen == null && T.isArmor(game.player)) {
                game.setScreen(new RaiseScreen());
            }
        }
    }
}

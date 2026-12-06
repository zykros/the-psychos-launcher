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
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.net.Net;

/** The part of the mod that only a player's game has: what is drawn, the screens and the keys. */
public class LivingArmorClient implements ClientModInitializer {
    public static final String KEYS = "key.categories.psycho_living_armor";
    public static KeyMapping RAISE, LEGION, RADIAL, SELECT, SELECT_ALL, FOCUS, STANCE, HOLD, FOLLOW, RETREAT, RECALL, ATTACH, DETACH, FORMATION, POSSESS;

    private static KeyMapping key(String name, int key) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.psycho_living_armor." + name, key, KEYS));
    }

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Early.CONSTRUCT, ConstructRenderer::new);
        RAISE = key("raise", GLFW.GLFW_KEY_H);
        LEGION = key("legion", GLFW.GLFW_KEY_J);
        RADIAL = key("radial", GLFW.GLFW_KEY_GRAVE_ACCENT);
        SELECT = key("select", GLFW.GLFW_KEY_UNKNOWN);
        SELECT_ALL = key("select_all", GLFW.GLFW_KEY_UNKNOWN);
        FOCUS = key("focus", GLFW.GLFW_KEY_UNKNOWN);
        STANCE = key("stance", GLFW.GLFW_KEY_UNKNOWN);
        HOLD = key("hold", GLFW.GLFW_KEY_UNKNOWN);
        FOLLOW = key("follow", GLFW.GLFW_KEY_UNKNOWN);
        RETREAT = key("retreat", GLFW.GLFW_KEY_UNKNOWN);
        RECALL = key("recall", GLFW.GLFW_KEY_UNKNOWN);
        ATTACH = key("attach", GLFW.GLFW_KEY_UNKNOWN);
        DETACH = key("detach", GLFW.GLFW_KEY_UNKNOWN);
        FORMATION = key("formation", GLFW.GLFW_KEY_UNKNOWN);
        POSSESS = key("possess", GLFW.GLFW_KEY_K);
        ClientPlayNetworking.registerGlobalReceiver(zavi.livingarmor.link.WornState.TYPE, (payload, context) -> context.client().execute(() -> WornView.heard(payload)));
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(WornView::draw);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(WornView::tick);
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer.getModel() instanceof net.minecraft.client.model.HumanoidModel<?> && !(renderer instanceof ConstructRenderer)) {
                helper.register(new WornLayer(renderer, context.getModelSet()));
            }
            if (renderer instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer players) {
                helper.register(new SpiritLayer(players));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(Net.Open.TYPE, (payload, context) -> context.client().execute(() -> {
            if (context.client().player == null || context.client().screen != null) {
                return;
            }
            switch (payload.screen()) {
                case Net.Open.RAISE -> context.client().setScreen(new RaiseScreen());
                case Net.Open.ORDERS -> context.client().setScreen(new RadialScreen(-1));
                case Net.Open.LEGION -> context.client().setScreen(new LegionScreen());
                case Net.Open.ASCEND -> context.client().setScreen(new AscendScreen());
                default -> {
                }
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(zavi.livingarmor.net.Sync.TYPE, (payload, context) -> context.client().execute(() -> LegionView.heard(payload)));
        ClientPlayNetworking.registerGlobalReceiver(Net.Settings.TYPE, (payload, context) -> context.client().execute(() -> {
            // a game that is its own server already has these numbers, and must go on writing to its own file
            if (!context.client().hasSingleplayerServer()) {
                Config.fromServer(payload.json());
            }
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Config.fromServer(null);
            LegionView.forget();
            WornView.forget();
        });
        ClientTickEvents.END_CLIENT_TICK.register(LivingArmorClient::tick);
    }

    private static void tick(Minecraft game) {
        if (game.player == null) {
            return;
        }
        boolean armor = T.isArmor(game.player);
        while (RAISE.consumeClick()) {
            if (game.screen == null && armor) {
                game.setScreen(new RaiseScreen());
            }
        }
        while (LEGION.consumeClick()) {
            if (game.screen == null && armor) {
                game.setScreen(new LegionScreen());
            }
        }
        while (RADIAL.consumeClick()) {
            if (game.screen == null && armor) {
                game.setScreen(new RadialScreen(KeyBindingHelper.getBoundKeyOf(RADIAL).getValue()));
            }
        }
        while (SELECT.consumeClick()) {
            LegionView.selectNear();
        }
        while (SELECT_ALL.consumeClick()) {
            LegionView.selectAll();
        }
        while (DETACH.consumeClick()) {
            if (WornView.worn() || WornView.wearing()) {
                WornView.act(zavi.livingarmor.link.Links.LEAVE);
            } else if (armor) {
                LegionView.order(Orders.Command.DETACH, null, null, 0);
            }
        }
        if (!armor) {
            return;
        }
        while (POSSESS.consumeClick()) {
            net.minecraft.world.entity.Entity pointed = LegionView.pointedEntity(8);
            if (pointed == null) {
                game.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("psycho_living_armor.worn.cannot.not_player"), true);
            } else if (ClientPlayNetworking.canSend(Net.Ask.TYPE)) {
                ClientPlayNetworking.send(new Net.Ask(pointed.getId()));
            }
        }
        while (FOCUS.consumeClick()) {
            LegionView.order(Orders.Command.FOCUS, LegionView.pointedEntity(48), null, 0);
        }
        while (STANCE.consumeClick()) {
            LegionView.order(LegionView.nextStance(), null, null, 0);
        }
        while (HOLD.consumeClick()) {
            LegionView.order(Orders.Command.HOLD, null, LegionView.pointedSpot(48), 0);
        }
        while (FOLLOW.consumeClick()) {
            LegionView.order(Orders.Command.FOLLOW, null, null, 0);
        }
        while (RETREAT.consumeClick()) {
            LegionView.order(Orders.Command.RETREAT, null, null, 0);
        }
        while (RECALL.consumeClick()) {
            LegionView.order(Orders.Command.RECALL, null, null, 0);
        }
        while (ATTACH.consumeClick()) {
            LegionView.order(Orders.Command.ATTACH, LegionView.pointedEntity(48), null, 0);
        }
        while (FORMATION.consumeClick()) {
            LegionView.order(Orders.Command.FORMATION, null, null, -1);
        }
    }
}

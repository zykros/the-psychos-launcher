package zavi.skillextras.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import zavi.skillextras.SkillExtras;

/**
 * The part of the mod that only a player's own game runs: it draws a
 * Living Armor on whoever is wearing one (LivingArmorLayer), and shows
 * the screen of a possession battle (DuelScreen).
 *
 * The armour is the game's own armour shape, made a little fatter than
 * real armour so that it sits over whatever its wearer has on, and fatter
 * again for the light around it.
 */
public class SkillExtrasClient implements ClientModInitializer {
    static final ModelLayerLocation OUTER = new ModelLayerLocation(SkillExtras.id("living_armor"), "outer");
    static final ModelLayerLocation INNER = new ModelLayerLocation(SkillExtras.id("living_armor"), "inner");
    static final ModelLayerLocation AURA = new ModelLayerLocation(SkillExtras.id("living_armor"), "aura");

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(OUTER, () -> LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(1.08f)), 64, 32));
        EntityModelLayerRegistry.registerModelLayer(INNER, () -> LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(0.58f)), 64, 32));
        EntityModelLayerRegistry.registerModelLayer(AURA, () -> LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(1.6f)), 64, 32));
        // A possession battle: the server says how it stands, and this game shows the screen.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(zavi.skillextras.DuelNet.State.TYPE, (state, context) -> {
            if (context.client().screen instanceof DuelScreen open) {
                open.update(state);
            } else if (state.end() == 0) {
                context.client().setScreen(new DuelScreen(state));
            }
        });
        // On everything shaped like a person: players, and the zombies and husks the tests and pictures dress.
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer.getModel() instanceof HumanoidModel) {
                helper.register(new LivingArmorLayer(renderer, context.getModelSet()));
            }
        });
    }
}

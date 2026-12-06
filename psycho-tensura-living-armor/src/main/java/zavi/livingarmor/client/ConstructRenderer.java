package zavi.livingarmor.client;

import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.legion.ConstructEntity;

/**
 * An animated armor as it is seen: the game's own drawing of whatever
 * armor and weapon it really wears (so any mod's armor looks as it
 * should), around a faint spirit with bright eyes whose colour is its
 * owner's stage.
 */
public class ConstructRenderer extends HumanoidMobRenderer<ConstructEntity, HumanoidModel<ConstructEntity>> {
    private static final ResourceLocation[] SPIRITS = new ResourceLocation[Stage.ALL.size()];

    static {
        String[] names = {"living", "enchanted", "dread", "lord", "sovereign", "abyssal", "celestial"};
        for (int i = 0; i < SPIRITS.length; i++) {
            SPIRITS[i] = LivingArmor.id("textures/entity/spirit_" + names[i] + ".png");
        }
    }

    public ConstructRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.4f);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    public ResourceLocation getTextureLocation(ConstructEntity entity) {
        return SPIRITS[entity.ownerStage().ordinal()];
    }

    @Override
    protected RenderType getRenderType(ConstructEntity entity, boolean visible, boolean translucent, boolean glowing) {
        return RenderType.entityTranslucentEmissive(getTextureLocation(entity));
    }

    /** A construct its owner has selected wears a small mark over its head, in that owner's game only. */
    @Override
    public void render(ConstructEntity entity, float yaw, float partial, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        super.render(entity, yaw, partial, pose, buffers, light);
        if (LegionView.SELECTED.contains(entity.getUUID())) {
            pose.pushPose();
            pose.translate(0, entity.hasCustomName() ? 0.28 : 0, 0);
            renderNameTag(entity, net.minecraft.network.chat.Component.literal("\u25BC").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE), pose, buffers, light, partial);
            pose.popPose();
        }
    }

    @Override
    protected boolean shouldShowName(ConstructEntity entity) {
        return entity.hasCustomName() && super.shouldShowName(entity);
    }
}

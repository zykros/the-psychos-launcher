package zavi.livingarmor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.link.Links;

/**
 * The armor seen on somebody who wears a Living Armor or a construct: a
 * faintly glowing shell in the armor's shape, a little outside whatever
 * they have on themselves. Every game learns of it from empty marks on
 * the wearer's armor attribute, which the server sends to all who can see
 * them. A standing barrier makes it brighter.
 */
public class WornLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final ResourceLocation[] SHELLS = new ResourceLocation[Stage.ALL.size()];
    private static final ResourceLocation CONSTRUCT = LivingArmor.id("textures/entity/worn_construct.png");

    static {
        String[] names = {"living", "enchanted", "dread", "lord", "sovereign", "abyssal", "celestial"};
        for (int i = 0; i < SHELLS.length; i++) {
            SHELLS[i] = LivingArmor.id("textures/entity/worn_" + names[i] + ".png");
        }
    }

    private final HumanoidArmorModel<T> shell;

    public WornLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
        super(parent);
        shell = new HumanoidArmorModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
    }

    /** Which shell this creature is seen in, or null. */
    public static ResourceLocation shellOf(LivingEntity entity) {
        AttributeInstance marks = entity.getAttribute(Attributes.ARMOR);
        if (marks == null || marks.getModifiers().isEmpty()) {
            return null;
        }
        for (Stage stage : Stage.ALL) {
            if (marks.getModifier(Links.mark(stage)) != null) {
                return SHELLS[stage.ordinal()];
            }
        }
        return marks.getModifier(Links.CONSTRUCT_MARK) != null ? CONSTRUCT : null;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
        ResourceLocation texture = shellOf(entity);
        if (texture == null || entity.isInvisible()) {
            return;
        }
        getParentModel().copyPropertiesTo(shell);
        shell.setAllVisible(true);
        boolean barrier = entity.getAttribute(Attributes.ARMOR).getModifier(Links.BARRIER_MARK) != null;
        float breath = 0.5f + 0.5f * Mth.sin(age * 0.08f);
        int alpha = barrier ? 255 : (int) (150 + 70 * breath);
        pose.pushPose();
        pose.scale(1.02f, 1.01f, 1.02f);
        shell.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(texture)), 0xF000F0, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.color(alpha, 255, 255, 255));
        pose.popPose();
    }
}

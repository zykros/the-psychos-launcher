package zavi.livingarmor.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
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
import zavi.livingarmor.vessel.Vessel;

/**
 * What is inside a Living Armor player's armor: not a body but a faint
 * glow in a body's shape, with two bright eyes, in the colour of its
 * stage. It breathes slowly; with no armor on at all it is the spirit
 * laid bare, and brighter. Every game learns the stage from the empty
 * marks the server keeps on the player's armor attribute.
 */
public class SpiritLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation[] SPIRITS = new ResourceLocation[Stage.ALL.size()];
    private static final ResourceLocation BARE = LivingArmor.id("vessel_bare");

    static {
        String[] names = {"living", "enchanted", "dread", "lord", "sovereign", "abyssal", "celestial"};
        for (int i = 0; i < SPIRITS.length; i++) {
            SPIRITS[i] = LivingArmor.id("textures/entity/spirit_" + names[i] + ".png");
        }
    }

    public SpiritLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    /** The stage of a Living Armor as this game was told it, or null for anybody else. */
    public static Stage stageOf(LivingEntity entity) {
        AttributeInstance marks = entity.getAttribute(Attributes.ARMOR);
        if (marks == null || marks.getModifiers().isEmpty()) {
            return null;
        }
        for (Stage stage : Stage.ALL) {
            if (marks.getModifier(Vessel.mark(stage)) != null) {
                return stage;
            }
        }
        return null;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount, float partial, float age,
                       float headYaw, float headPitch) {
        Stage stage = stageOf(player);
        if (stage == null || player.isInvisible() || player.isSpectator()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        boolean bare = player.getAttribute(Attributes.ARMOR).getModifier(BARE) != null;
        float breath = 0.5f + 0.5f * Mth.sin(age * 0.07f);
        int alpha = bare ? 255 : (int) (170 + 70 * breath);
        // only the plain shape: the second skin layer would double the glow
        model.head.visible = true;
        model.body.visible = true;
        model.rightArm.visible = true;
        model.leftArm.visible = true;
        model.rightLeg.visible = true;
        model.leftLeg.visible = true;
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(SPIRITS[stage.ordinal()])), 0xF000F0, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.color(alpha, 255, 255, 255));
        model.setAllVisible(false);
    }
}

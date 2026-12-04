package zavi.skillextras.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import zavi.skillextras.ArmorLink;
import zavi.skillextras.SkillExtras;

import java.util.Map;

/**
 * Draws a Living Armor on its wearer, for everyone who can see them.
 *
 * What to draw is read off the wearer: the server puts markers on the
 * wearer's armour attribute (ArmorLink.look and ArmorLink.lit), and the
 * game sends those to every player near. Three things are drawn:
 *
 * 1. the form's armour, over whatever the wearer has on;
 * 2. its light, always, faint and slowly breathing: the seams, the eyes
 *    and the crest, and a thin sheen over the whole of it. This is what
 *    says "this armour is alive";
 * 3. while one of the armour's arts is at work, a strong aura in that
 *    art's colour (red for a Blood Transfusion, and so on).
 */
public class LivingArmorLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final ResourceLocation SWIRL = ResourceLocation.withDefaultNamespace("textures/entity/creeper/creeper_armor.png");
    private static final ResourceLocation LIGHT = SkillExtras.id("textures/models/living_armor/light.png");
    /** The colour of each form's own light, and of each art. */
    private static final Map<String, float[]> SHEEN = Map.of(
            "living_armor", new float[] {0.55f, 0.75f, 1f}, "guardian_armor", new float[] {0.45f, 0.7f, 1f}, "fortress_armor", new float[] {1f, 0.8f, 0.35f},
            "cursed_armor", new float[] {1f, 0.15f, 0.15f}, "berserker_armor", new float[] {1f, 0.35f, 0.1f}, "sovereign_armor", new float[] {0.75f, 0.45f, 1f});
    private static final Map<String, float[]> ART = Map.of(
            "red", new float[] {1f, 0.08f, 0.08f}, "gold", new float[] {1f, 0.8f, 0.15f}, "blue", new float[] {0.2f, 0.55f, 1f},
            "violet", new float[] {0.7f, 0.3f, 1f}, "orange", new float[] {1f, 0.5f, 0.05f}, "white", new float[] {0.9f, 0.95f, 1f});

    private final HumanoidArmorModel<T> outer, inner, aura;

    public LivingArmorLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
        super(parent);
        outer = new HumanoidArmorModel<>(models.bakeLayer(SkillExtrasClient.OUTER));
        inner = new HumanoidArmorModel<>(models.bakeLayer(SkillExtrasClient.INNER));
        aura = new HumanoidArmorModel<>(models.bakeLayer(SkillExtrasClient.AURA));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount, float partialTick,
                       float age, float headYaw, float headPitch) {
        AttributeInstance armour = entity.getAttribute(Attributes.ARMOR);
        if (armour == null) {
            return;
        }
        String form = null, colour = null;
        for (String f : ArmorLink.FORMS) {
            if (armour.getModifier(ArmorLink.look(f)) != null) {
                form = f;
            }
        }
        if (form == null) {
            return;
        }
        for (String c : ArmorLink.COLOURS) {
            if (armour.getModifier(ArmorLink.lit(c)) != null) {
                colour = c;
            }
        }
        getParentModel().copyPropertiesTo(outer);
        getParentModel().copyPropertiesTo(inner);
        getParentModel().copyPropertiesTo(aura);
        outer.setAllVisible(true);
        aura.setAllVisible(true);
        inner.setAllVisible(false);
        inner.body.visible = true;
        inner.rightLeg.visible = true;
        inner.leftLeg.visible = true;

        // 1. the armour itself: leggings under, the rest over
        inner.renderToBuffer(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(picture(form, "", 2))), light, OverlayTexture.NO_OVERLAY);
        outer.renderToBuffer(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(picture(form, "", 1))), light, OverlayTexture.NO_OVERLAY);

        // 2. its own light, breathing
        float breath = 0.7f + 0.3f * (float) Math.sin(age * 0.09f);
        int glow = FastColor.ARGB32.colorFromFloat(1f, breath, breath, breath);
        inner.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(picture(form, "_glow", 2))), 0xF000F0, OverlayTexture.NO_OVERLAY, glow);
        outer.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(picture(form, "_glow", 1))), 0xF000F0, OverlayTexture.NO_OVERLAY, glow);
        float[] sheen = SHEEN.get(form);
        float faint = 0.22f + 0.12f * breath;
        float drift = (age * 0.004f) % 1f;
        outer.renderToBuffer(pose, buffers.getBuffer(RenderType.energySwirl(SWIRL, drift, drift)), 0xF000F0, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.colorFromFloat(1f, sheen[0] * faint, sheen[1] * faint, sheen[2] * faint));

        // 3. an art's aura
        if (colour != null) {
            float[] c = ART.get(colour);
            float strong = 0.75f + 0.25f * (float) Math.sin(age * 0.5f);
            float rush = (age * 0.02f) % 1f;
            aura.renderToBuffer(pose, buffers.getBuffer(RenderType.energySwirl(SWIRL, rush, rush)), 0xF000F0, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(1f, c[0] * strong, c[1] * strong, c[2] * strong));
            // an even glow of the colour over the whole armour, so that it shines through, and the rushing swirl over that
            float even = 0.28f + 0.12f * strong;
            outer.renderToBuffer(pose, buffers.getBuffer(RenderType.energySwirl(LIGHT, 0f, 0f)), 0xF000F0, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(1f, c[0] * even, c[1] * even, c[2] * even));
            outer.renderToBuffer(pose, buffers.getBuffer(RenderType.energySwirl(SWIRL, -rush, rush * 0.5f)), 0xF000F0, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(1f, c[0] * 0.5f, c[1] * 0.5f, c[2] * 0.5f));
        }
    }

    private static ResourceLocation picture(String form, String kind, int sheet) {
        return SkillExtras.id("textures/models/living_armor/" + form + kind + "_" + sheet + ".png");
    }
}

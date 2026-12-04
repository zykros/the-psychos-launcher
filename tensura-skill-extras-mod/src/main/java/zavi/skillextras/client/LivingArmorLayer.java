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

        // 2. its own light, breathing. Everything from here on is drawn as
        // an ordinary see-through glowing layer (what a mob's glowing parts
        // use), from pictures that are themselves faint and already in
        // their colour. Do not use the game's "eyes" or "energy swirl"
        // kinds here: with the shader and speed-up mods of the owner's pack
        // those were drawn solid, and buried the armour in white.
        float breath = 0.7f + 0.3f * (float) Math.sin(age * 0.09f);
        int glow = FastColor.ARGB32.colorFromFloat(breath, 1f, 1f, 1f);
        inner.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(picture(form, "_glow", 2))), BRIGHT, OverlayTexture.NO_OVERLAY, glow);
        outer.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(picture(form, "_glow", 1))), BRIGHT, OverlayTexture.NO_OVERLAY, glow);
        outer.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(file("sheen_" + form))), BRIGHT, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.colorFromFloat(0.45f + 0.55f * breath, 1f, 1f, 1f));

        // 3. an art's aura: streaks of its colour, stepping upwards, around the armour and faintly over it
        if (colour != null) {
            float strong = 0.75f + 0.25f * (float) Math.sin(age * 0.5f);
            int step = (int) (age / 3f) & 3;
            aura.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(file("aura_" + colour + "_" + step))), BRIGHT, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(strong, 1f, 1f, 1f));
            outer.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(file("aura_" + colour + "_" + ((step + 2) & 3)))), BRIGHT, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(0.6f * strong, 1f, 1f, 1f));
        }
    }

    private static final int BRIGHT = 0xF000F0;

    private static ResourceLocation file(String name) {
        return SkillExtras.id("textures/models/living_armor/" + name + ".png");
    }

    private static ResourceLocation picture(String form, String kind, int sheet) {
        return SkillExtras.id("textures/models/living_armor/" + form + kind + "_" + sheet + ".png");
    }
}

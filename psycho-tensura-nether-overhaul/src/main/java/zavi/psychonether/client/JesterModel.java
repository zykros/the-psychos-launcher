package zavi.psychonether.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.JesterEntity;

/**
 * The Moonmask Jester: a person's shape with six more arms on its back,
 * three to a side, fanned out like a peacock's tail. There are two sets
 * of them, and its form says which is drawn: long ghostly ones that
 * glow, or armoured ones holding an axe, a hammer, a sword and a shield
 * (and then it has a spiked tail too).
 */
public class JesterModel extends BipedEntityModel<JesterEntity> {
    private static final float[] FAN = {2.3f, 1.55f, 0.8f};   // how far each pair is lifted: the top pair highest
    private final ModelPart[][] ghost = new ModelPart[2][3], steel = new ModelPart[2][3];
    private final ModelPart tail, tail2, tail3, sword;

    public JesterModel(ModelPart root) {
        super(root);
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < 3; i++) {
                ghost[s][i] = body.getChild("ghost" + s + i);
                steel[s][i] = body.getChild("steel" + s + i);
            }
        }
        tail = body.getChild("tail");
        tail2 = tail.getChild("tail2");
        tail3 = tail2.getChild("tail3");
        sword = steel[0][1].getChild("fore").getChild("sword");
    }

    public static TexturedModelData data() {
        ModelData data = BipedEntityModel.getModelData(Dilation.NONE, 0f);
        ModelPartData body = data.getRoot().getChild("body");
        for (int s = 0; s < 2; s++) {
            int side = s == 0 ? -1 : 1;   // 0 is its right
            for (int i = 0; i < 3; i++) {
                for (int kind = 0; kind < 2; kind++) {
                    int v = kind == 0 ? 8 : 24;
                    ModelPartBuilder upper = ModelPartBuilder.create().uv(64, v), lower = ModelPartBuilder.create().uv(72, v), hand = ModelPartBuilder.create().uv(80, v);
                    if (side > 0) {
                        upper.mirrored();
                        lower.mirrored();
                        hand.mirrored();
                    }
                    ModelPartData arm = body.addChild((kind == 0 ? "ghost" : "steel") + s + i, upper.cuboid(-1f, 0f, -1f, 2f, 8f, 2f),
                            ModelTransform.of(side * 3.5f, 1f + i * 2.2f, 1.5f, 0f, 0f, -side * FAN[i]));
                    ModelPartData fore = arm.addChild("fore", lower.cuboid(-1f, 0f, -1f, 2f, 8f, 2f, new Dilation(-0.15f)), ModelTransform.of(0f, 7.5f, 0f, -0.6f, 0f, 0f));
                    if (kind == 0) {
                        ModelPartData palm = fore.addChild("hand", hand.cuboid(-1.5f, 7f, -0.5f, 3f, 2f, 1f), ModelTransform.NONE);
                        for (int f = -1; f <= 1; f++) {   // three long fingers, spread
                            ModelPartBuilder finger = ModelPartBuilder.create().uv(80, 8);
                            palm.addChild("finger" + f, finger.cuboid(-0.5f, 0f, -0.5f, 1f, 5f, 1f, new Dilation(-0.1f)), ModelTransform.of(f * 1.2f, 8.5f, 0f, -0.5f, 0f, f * -0.45f));
                        }
                    } else {
                        fore.addChild("hand", hand.cuboid(-1f, 7f, -1f, 2f, 2f, 2f, new Dilation(0.2f)), ModelTransform.NONE);
                    }
                    if (kind == 1 && i == 0) {   // the top pair: axe in the right, hammer in the left; each handle points forward out of the fist
                        ModelPartBuilder tool = ModelPartBuilder.create().uv(96, 0).cuboid(-0.5f, -3f, -0.5f, 1f, 12f, 1f);
                        if (s == 0) {
                            tool.uv(100, 0).cuboid(0.5f, 3f, -0.5f, 6f, 6f, 1f);
                        } else {
                            tool.uv(64, 40).cuboid(-2f, 5f, -3.5f, 4f, 4f, 7f);
                        }
                        fore.addChild("tool", tool, ModelTransform.of(0f, 8f, 0f, -MathHelper.HALF_PI, 0f, 0f));
                    }
                    if (kind == 1 && i == 1 && s == 0) {
                        fore.addChild("sword", ModelPartBuilder.create().uv(96, 16).cuboid(-1f, 1f, -0.5f, 2f, 14f, 1f).uv(104, 16).cuboid(-2.5f, 0f, -0.5f, 5f, 1f, 1f)
                                .uv(96, 0).cuboid(-0.5f, -3f, -0.5f, 1f, 3f, 1f), ModelTransform.of(0f, 8f, 0f, -MathHelper.HALF_PI, 0f, 0f));
                    }
                    if (kind == 1 && i == 1 && s == 1) {
                        fore.addChild("shield", ModelPartBuilder.create().uv(88, 40).cuboid(-3.5f, -1f, -2.6f, 7f, 10f, 1f), ModelTransform.NONE);
                    }
                }
            }
        }
        ModelPartData tail = body.addChild("tail", ModelPartBuilder.create().uv(64, 52).cuboid(-1f, -1f, 0f, 2f, 2f, 7f), ModelTransform.of(0f, 11f, 1.5f, -0.6f, 0f, 0f));
        ModelPartData tail2 = tail.addChild("tail2", ModelPartBuilder.create().uv(82, 52).cuboid(-1f, -1f, 0f, 2f, 2f, 7f, new Dilation(-0.2f)), ModelTransform.of(0f, 0f, 6.5f, 0.4f, 0f, 0f));
        tail2.addChild("tail3", ModelPartBuilder.create().uv(82, 52).cuboid(-1f, -1f, 0f, 2f, 2f, 7f, new Dilation(-0.4f))
                .uv(100, 52).cuboid(-2f, -0.5f, 6f, 4f, 1f, 4f), ModelTransform.of(0f, 0f, 6.5f, 0.5f, 0f, 0f));
        return TexturedModelData.of(data, 128, 128);
    }

    private static float ease(float t) {
        t = MathHelper.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    @Override
    public void setAngles(JesterEntity jester, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        super.setAngles(jester, limbAngle, limbDistance, age, headYaw, headPitch);
        hat.visible = false;
        boolean armed = jester.form() == JesterEntity.Form.ARMED;
        tail.visible = armed;
        sword.visible = true;
        head.roll = MathHelper.sin(age * 0.05f) * 0.12f;   // its head lolls to one side and the other
        JesterEntity.Act act = jester.shown;
        float t = jester.shownFor + (age - (int) age);
        for (int s = 0; s < 2; s++) {
            int side = s == 0 ? -1 : 1;
            for (int i = 0; i < 3; i++) {
                ghost[s][i].visible = !armed;
                steel[s][i].visible = armed;
                ModelPart arm = armed ? steel[s][i] : ghost[s][i], fore = arm.getChild("fore");
                float wave = MathHelper.sin(age * (armed ? 0.06f : 0.11f) + i * 1.3f + s * 2.1f);
                arm.roll = -side * (FAN[i] + wave * (armed ? 0.05f : 0.16f));
                arm.pitch = armed ? 0f : MathHelper.cos(age * 0.09f + i + s) * 0.15f;
                fore.pitch = -0.6f + wave * (armed ? 0.05f : 0.25f);
                fore.roll = 0f;
                float size = armed ? 1f : 1.55f;                 // the ghostly arms are half as long again
                arm.xScale = arm.yScale = arm.zScale = size;
                if (!armed) {
                    switch (act) {
                        case ORBS -> {      // the middle pair points, the others draw back
                            float aimed = ease(t / 8f);
                            arm.pitch = i == 1 ? -1.5f * aimed : 0.3f * aimed;
                            if (i == 1) {
                                arm.roll = -side * (0.3f + 1.25f * (1f - aimed));
                                fore.pitch = -0.1f;
                            }
                        }
                        case GRASP -> {     // every hand reaches down and forward, clutching
                            float reach = ease(t / 10f);
                            arm.pitch = -1.1f * reach;
                            arm.roll = -side * (FAN[i] * (1f - 0.5f * reach));
                            fore.pitch = -0.6f - 0.5f * reach + MathHelper.sin(age * 0.9f + i) * 0.2f * reach;
                        }
                        case STORM -> {     // flung wide, shaking
                            arm.roll = -side * (FAN[i] + 0.2f) + MathHelper.sin(age * 1.3f + i * 2f) * 0.2f;
                            fore.pitch = -0.1f;
                        }
                        case BLINK -> arm.xScale = arm.yScale = arm.zScale = size * (1f - 0.8f * ease(t / 8f) + 0.8f * ease((t - 8f) / 6f));
                        default -> { }
                    }
                }
            }
        }
        tail.yaw = MathHelper.sin(age * 0.09f) * 0.4f;
        tail2.yaw = MathHelper.sin(age * 0.09f - 0.9f) * 0.5f;
        tail3.yaw = MathHelper.sin(age * 0.09f - 1.8f) * 0.6f;
        if (!armed) {
            if (act == JesterEntity.Act.ORBS || act == JesterEntity.Act.GRASP) {
                rightArm.pitch = leftArm.pitch = -1.3f * ease(t / 8f);
            } else if (act == JesterEntity.Act.STORM) {
                rightArm.roll = 1.9f;
                leftArm.roll = -1.9f;
                head.pitch = -0.5f;
            }
            return;
        }
        ModelPart axe = steel[0][0], hammer = steel[1][0], blade = steel[0][1], shield = steel[1][1];
        switch (act) {
            case CLEAVE -> {   // the axe drawn back across its body, then swept round
                float back = ease(t / 9f), cut = ease((t - 9f) / 4f);
                body.yaw = 0.6f * back - 1.5f * cut;
                axe.pitch = 0.5f * back - 1.7f * cut;
                axe.roll = FAN[0] - 0.9f * cut;
            }
            case SMASH -> {    // the hammer hauled high, then brought down in front
                float up = ease(t / 15f), down = ease((t - 16f) / 3f);
                hammer.roll = -(FAN[0] + 0.5f * up);
                hammer.pitch = 0.4f * up - 2.0f * down;
                hammer.getChild("fore").pitch = -0.6f + 0.5f * up - 0.3f * down;
                body.pitch = -0.15f * up + 0.35f * down;
            }
            case THROW -> {    // the sword arm cocked back and whipped forward; its hand is empty for a moment after
                float back = ease(t / 10f), go = ease((t - 11f) / 2f);
                blade.pitch = 0.9f * back - 2.2f * go;
                sword.visible = t < 12f || t > 22f;
            }
            case TAIL -> {     // sinks, and spins all the way round
                float spin = ease((t - 9f) / 9f);
                body.yaw = spin * MathHelper.TAU;
                tail.pitch = -0.6f + 0.5f * ease(t / 9f);
                tail.yaw = tail2.yaw = tail3.yaw = 0f;
            }
            case GUARD -> {    // the shield across its front
                float up = ease(t / 5f);
                shield.roll = -(FAN[1] - 1.0f * up);
                shield.pitch = -1.2f * up;
                shield.getChild("fore").pitch = -0.6f - 0.5f * up;
            }
            default -> tail.pitch = -0.6f;
        }
    }
}

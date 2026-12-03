package zavi.psychonether.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.TyrantEntity;

import java.util.EnumSet;
import java.util.Set;

/**
 * The Inferno Tyrant: a person's shape drawn very large, with two long
 * black horns, pointed ears, a mane of flame (flat pictures of fire
 * standing crossed behind its head, which flicker), a long tail, the
 * tails of its sash and an ember on its shoulder. Each of its moves has a
 * pose of its own.
 */
public class TyrantModel extends BipedEntityModel<TyrantEntity> {
    private static final Set<Direction> FLAT = EnumSet.of(Direction.NORTH);
    private final ModelPart mane, tail, tail2, tail3, sashLeft, sashRight;
    private final ModelPart[] flames = new ModelPart[4];

    public TyrantModel(ModelPart root) {
        super(root);
        mane = head.getChild("mane");
        for (int i = 0; i < 4; i++) {
            flames[i] = mane.getChild("flame" + i);
        }
        tail = body.getChild("tail");
        tail2 = tail.getChild("tail2");
        tail3 = tail2.getChild("tail3");
        sashLeft = body.getChild("sash_left");
        sashRight = body.getChild("sash_right");
    }

    public static TexturedModelData data() {
        ModelData data = BipedEntityModel.getModelData(Dilation.NONE, 0f);
        ModelPartData root = data.getRoot();
        ModelPartData head = root.getChild("head");
        for (int side = -1; side <= 1; side += 2) {
            String s = side < 0 ? "right" : "left";
            ModelPartData horn = head.addChild(s + "_horn", ModelPartBuilder.create().uv(64, 0).cuboid(-1f, -7f, -1f, 2f, 7f, 2f),
                    ModelTransform.of(side * 3f, -7f, -1.5f, 0.25f, 0f, side * 0.75f));
            ModelPartData mid = horn.addChild("mid", ModelPartBuilder.create().uv(72, 0).cuboid(-1f, -6f, -1f, 2f, 6f, 2f, new Dilation(-0.25f)),
                    ModelTransform.of(0f, -6.5f, 0f, -0.3f, 0f, side * -0.6f));
            mid.addChild("tip", ModelPartBuilder.create().uv(80, 0).cuboid(-0.5f, -4f, -0.5f, 1f, 4f, 1f),
                    ModelTransform.of(0f, -5.5f, 0f, -0.25f, 0f, side * -0.35f));
            head.addChild(s + "_ear", ModelPartBuilder.create().uv(84, 0).cuboid(side < 0 ? -3f : 0f, -1f, -0.5f, 3f, 2f, 1f),
                    ModelTransform.of(side * 4f, -4f, 0f, 0f, side * -0.5f, side * -0.35f));
        }
        // The mane: its root is at the crown of the head, a little back, and it leans back.
        ModelPartData mane = head.addChild("mane", ModelPartBuilder.create(), ModelTransform.of(0f, -6f, 2f, -0.35f, 0f, 0f));
        for (int i = 0; i < 4; i++) {
            boolean big = i % 2 == 0;
            mane.addChild("flame" + i, big
                            ? ModelPartBuilder.create().uv(64, 12).cuboid(-12f, -24f, 0f, 24f, 24f, 0f, FLAT)
                            : ModelPartBuilder.create().uv(88, 12).cuboid(-8f, -20f, 0f, 16f, 20f, 0f, FLAT),
                    ModelTransform.of(0f, 0f, 0f, 0f, i * MathHelper.PI / 4f, 0f));
        }
        ModelPartData body = root.getChild("body");
        ModelPartData tail = body.addChild("tail", ModelPartBuilder.create().uv(64, 40).cuboid(-1f, -1f, 0f, 2f, 2f, 8f),
                ModelTransform.of(0f, 11f, 1.5f, -0.9f, 0f, 0f));
        ModelPartData tail2 = tail.addChild("tail2", ModelPartBuilder.create().uv(84, 40).cuboid(-1f, -1f, 0f, 2f, 2f, 8f, new Dilation(-0.2f)),
                ModelTransform.of(0f, 0f, 7.5f, 0.5f, 0f, 0f));
        tail2.addChild("tail3", ModelPartBuilder.create().uv(104, 40).cuboid(-0.5f, -0.5f, 0f, 1f, 1f, 8f),
                ModelTransform.of(0f, 0f, 7.5f, 0.6f, 0f, 0f));
        body.addChild("sash_left", ModelPartBuilder.create().uv(64, 52).cuboid(-1f, 0f, -0.5f, 2f, 9f, 1f), ModelTransform.of(4.4f, 11f, -1.2f, -0.05f, 0f, -0.1f));
        body.addChild("sash_right", ModelPartBuilder.create().uv(64, 52).mirrored().cuboid(-1f, 0f, -0.5f, 2f, 6f, 1f), ModelTransform.of(-4.4f, 11f, -1.2f, -0.05f, 0f, 0.1f));
        root.getChild("left_arm").addChild("ember", ModelPartBuilder.create().uv(72, 52).cuboid(-0.5f, -3.5f, -1f, 2f, 2f, 2f), ModelTransform.NONE);
        return TexturedModelData.of(data, 128, 128);
    }

    private static float ease(float t) {
        t = MathHelper.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Leans the body forward from the neck, and takes the hips and legs with it. */
    private void lean(float pitch) {
        body.pitch = pitch;
        float z = MathHelper.sin(pitch) * 12f, y = MathHelper.cos(pitch) * 12f;
        leftLeg.pivotZ = rightLeg.pivotZ = z;
        leftLeg.pivotY = rightLeg.pivotY = y;
    }

    @Override
    public void setAngles(TyrantEntity tyrant, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        super.setAngles(tyrant, limbAngle, limbDistance, age, headYaw, headPitch);
        hat.visible = false;
        boolean rage = tyrant.enraged();
        // The mane flickers: each sheet of flame stretches and shrinks to its own time.
        for (int i = 0; i < 4; i++) {
            float f = MathHelper.sin(age * (0.45f + i * 0.13f) + i * 1.7f);
            flames[i].yScale = (rage ? 1.3f : 1.0f) + f * 0.1f;
            flames[i].xScale = flames[i].zScale = (rage ? 1.2f : 1.0f) - f * 0.06f;
            flames[i].roll = MathHelper.sin(age * 0.2f + i) * 0.05f;
        }
        mane.pitch = -0.35f - limbDistance * 0.3f;
        tail.yaw = MathHelper.sin(age * 0.08f) * 0.35f;
        tail2.yaw = MathHelper.sin(age * 0.08f - 0.8f) * 0.4f;
        tail3.yaw = MathHelper.sin(age * 0.08f - 1.6f) * 0.45f;
        tail.pitch = -0.9f + limbDistance * 0.4f;
        float sway = MathHelper.cos(limbAngle * 0.6662f) * limbDistance * 0.5f;
        sashLeft.pitch = -0.08f - Math.abs(sway) - sway * 0.3f;
        sashRight.pitch = -0.08f - Math.abs(sway) + sway * 0.3f;

        float t = tyrant.shownFor + (age - (int) age);
        switch (tyrant.shown) {
            case PUNCH -> {   // back, then through
                float back = ease(t / 3f), through = ease((t - 3f) / 4f);
                rightArm.pitch = 0.9f * back - 2.6f * through;
                rightArm.roll = 0.2f;
                body.yaw = 0.35f * back - 0.7f * through;
            }
            case PILLAR -> {   // one hand thrown up for each pillar
                float beat = MathHelper.sin(Math.max(0f, t - 4f) * MathHelper.PI / 8f);
                rightArm.pitch = -2.9f + Math.abs(beat) * 0.5f;
                rightArm.roll = -0.2f;
                leftArm.pitch = -0.4f;
                leftArm.roll = -0.5f;
                head.pitch -= 0.2f;
            }
            case WAVE -> {     // both hands drawn back to one side, then swept across
                float draw = ease(t / 10f), sweep = ease((t - 11f) / 4f);
                body.yaw = 0.7f * draw - 1.3f * sweep;
                rightArm.pitch = leftArm.pitch = -1.3f;
                rightArm.yaw = -0.5f + 0.9f * sweep;
                leftArm.yaw = 0.2f + 0.6f * sweep;
                lean(0.15f * sweep);
            }
            case METEOR -> {   // arms spread to the sky
                float up = ease(t / 8f);
                rightArm.pitch = leftArm.pitch = -2.9f * up + MathHelper.sin(age * 0.5f) * 0.06f;
                rightArm.roll = 0.5f * up;
                leftArm.roll = -0.5f * up;
                head.pitch = -0.7f * up;
            }
            case NOVA -> {     // curls up over its crossed arms, then flings them wide
                float curl = ease(t / 20f), burst = ease((t - 25f) / 3f);
                lean(0.45f * curl - 0.65f * burst);
                rightArm.pitch = leftArm.pitch = -1.2f * curl + 1.2f * burst;
                rightArm.yaw = -0.9f * curl * (1f - burst);
                leftArm.yaw = 0.9f * curl * (1f - burst);
                rightArm.roll = 1.7f * burst;
                leftArm.roll = -1.7f * burst;
                head.pitch = 0.5f * curl - 1.1f * burst;
            }
            case DASH -> {     // rocks back, then goes head first
                float back = ease(t / 10f), go = ease((t - 13f) / 3f);
                lean(-0.2f * back + 0.75f * go);
                rightArm.pitch = leftArm.pitch = 0.3f * back + 0.9f * go;
                rightArm.roll = 0.3f;
                leftArm.roll = -0.3f;
                head.pitch = -0.4f * go;
            }
            case RAGE -> {     // fists down and out, head thrown back, shaking
                float in = ease(t / 6f);
                rightArm.roll = 0.9f * in;
                leftArm.roll = -0.9f * in;
                rightArm.pitch = leftArm.pitch = 0.35f * in;
                head.pitch = -0.75f * in;
                head.roll = MathHelper.sin(age * 1.7f) * 0.07f * in;
                lean(-0.15f * in);
            }
            default -> head.roll = 0f;
        }
    }
}

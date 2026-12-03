package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.OozeEntity;

/**
 * An Abyss Ooze: a hunched figure of running sludge standing out of its
 * own puddle, with a drooping head, long arms that hang to the ground,
 * and drips. It heaves as it breathes, sways as it slides along, and
 * sinks into its puddle and rises out of it.
 */
public class OozeModel extends SinglePartEntityModel<OozeEntity> {
    private final ModelPart root, puddle, waist, torso, head, leftArm, rightArm, leftFore, rightFore, drips;

    public OozeModel(ModelPart root) {
        this.root = root;
        puddle = root.getChild("puddle");
        waist = root.getChild("waist");
        torso = waist.getChild("torso");
        head = torso.getChild("head");
        drips = head.getChild("drips");
        leftArm = torso.getChild("left_arm");
        rightArm = torso.getChild("right_arm");
        leftFore = leftArm.getChild("fore");
        rightFore = rightArm.getChild("fore");
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("puddle", ModelPartBuilder.create().uv(0, 0).cuboid(-10f, -1.2f, -10f, 20f, 2f, 20f)
                .uv(0, 22).cuboid(-7f, -3f, -7f, 14f, 2f, 14f), ModelTransform.pivot(0f, 23.2f, 0f));
        ModelPartData waist = root.addChild("waist", ModelPartBuilder.create().uv(56, 22).cuboid(-4f, -9f, -3f, 8f, 9f, 6f), ModelTransform.pivot(0f, 21f, 0f));
        ModelPartData torso = waist.addChild("torso", ModelPartBuilder.create().uv(0, 38).cuboid(-8f, -11f, -5f, 16f, 11f, 10f)
                .uv(52, 38).cuboid(-5f, -14f, -1f, 10f, 4f, 7f)                     // the hump of its back
                .uv(84, 22).cuboid(-11f, -12f, -3f, 6f, 4f, 6f)                     // shoulders
                .uv(84, 22).mirrored().cuboid(5f, -12f, -3f, 6f, 4f, 6f), ModelTransform.of(0f, -8f, 0f, 0.3f, 0f, 0f));
        ModelPartData head = torso.addChild("head", ModelPartBuilder.create().uv(0, 59).cuboid(-4f, -5f, -7f, 8f, 8f, 7f), ModelTransform.of(0f, -9f, -3f, 0.25f, 0f, 0f));
        head.addChild("drips", ModelPartBuilder.create().uv(30, 59).cuboid(-3.5f, 0f, -1f, 2f, 5f, 2f).uv(30, 59).cuboid(1.5f, 0f, -0.5f, 2f, 3f, 2f)
                .uv(30, 59).cuboid(-1f, 0f, -1.5f, 2f, 4f, 2f), ModelTransform.pivot(0f, 3f, -5f));
        for (int side = -1; side <= 1; side += 2) {
            ModelPartBuilder upper = ModelPartBuilder.create().uv(40, 59), lower = ModelPartBuilder.create().uv(60, 59), hand = ModelPartBuilder.create().uv(76, 59);
            if (side > 0) {
                upper.mirrored();
                lower.mirrored();
                hand.mirrored();
            }
            ModelPartData arm = torso.addChild(side < 0 ? "right_arm" : "left_arm", upper.cuboid(-2.5f, -1f, -2.5f, 5f, 12f, 5f),
                    ModelTransform.of(side * 9.5f, -9f, 0f, -0.45f, 0f, side * -0.12f));
            ModelPartData fore = arm.addChild("fore", lower.cuboid(-2f, 0f, -2f, 4f, 11f, 4f), ModelTransform.of(0f, 10.5f, 0f, 0.15f, 0f, side * 0.1f));
            fore.addChild("hand", hand.cuboid(-3f, 0f, -3f, 6f, 3f, 6f), ModelTransform.pivot(0f, 10f, 0f));
        }
        return TexturedModelData.of(data, 128, 128);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    private static float ease(float t) {
        t = MathHelper.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    @Override
    public void setAngles(OozeEntity ooze, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        root.traverse().forEach(ModelPart::resetTransform);
        float breath = MathHelper.sin(age * 0.09f), slide = MathHelper.sin(limbAngle * 0.5f) * Math.min(1f, limbDistance);
        puddle.xScale = puddle.zScale = 1f + breath * 0.04f + Math.min(1f, limbDistance) * 0.08f;
        waist.roll = slide * 0.12f;
        waist.yScale = 1f + breath * 0.03f;
        torso.pitch = 0.3f + breath * 0.04f + Math.min(1f, limbDistance) * 0.15f;
        torso.roll = slide * 0.1f;
        head.yaw = headYaw * 0.012f;
        head.pitch = 0.25f + headPitch * 0.01f + breath * 0.03f;
        drips.yScale = 1f + MathHelper.sin(age * 0.23f) * 0.25f;
        rightArm.pitch = -0.45f + slide * 0.35f;
        leftArm.pitch = -0.45f - slide * 0.35f;
        rightFore.pitch = leftFore.pitch = 0.15f + breath * 0.05f;

        float t = ooze.shownFor + (age - (int) age);
        switch (ooze.shown) {
            case LUNGE -> {   // gathers itself low, then throws itself out long
                float low = ease(t / 7f), out = ease((t - 8f) / 3f);
                waist.yScale = 1f - 0.4f * low + 0.6f * out;
                torso.pitch = 0.3f + 0.5f * low + 0.4f * out;
                rightArm.pitch = leftArm.pitch = -0.45f + 0.6f * low - 2.2f * out;
            }
            case SINK -> {    // melts into its puddle, and rises out of it somewhere else
                float down = t < 16f ? ease(t / 12f) : 1f - ease((t - 16f) / 9f);
                waist.yScale = Math.max(0.04f, 1f - down);
                waist.xScale = waist.zScale = 1f + down * 0.5f;
                puddle.xScale = puddle.zScale = 1f + down * 0.35f;
            }
            case SPIT -> {    // rears back, and its head snaps forward
                float back = ease(t / 10f), snap = ease((t - 11f) / 2f);
                torso.pitch = 0.3f - 0.55f * back + 0.7f * snap;
                head.pitch = 0.25f - 0.5f * back + 0.8f * snap;
            }
            case SLAM -> {    // both arms hauled up over its head, and brought down
                float up = ease(t / 18f), fall = ease((t - 21f) / 3f);
                rightArm.pitch = leftArm.pitch = -0.45f - 2.6f * up + 2.3f * fall;
                rightFore.pitch = leftFore.pitch = 0.15f - 0.3f * up;
                torso.pitch = 0.3f - 0.5f * up + 0.9f * fall;
                waist.yScale = 1f + 0.15f * up - 0.3f * fall;
            }
            default -> { }
        }
    }
}

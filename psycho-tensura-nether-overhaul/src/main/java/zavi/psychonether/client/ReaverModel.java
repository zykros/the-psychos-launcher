package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.ReaverEntity;
import zavi.psychonether.ReaverEntity.Act;

/**
 * The Sky Reaver: a shark's long body in two lengths that swims through
 * the air, heavy jaws, back fins, small fins under its chest, a tail in
 * two lengths with a shark's upright fluke, two trails of light streaming
 * back from its eyes, and a bat's wings that bend in the middle and are
 * cut to a wing's own outline. It banks into its turns, noses up and
 * down as it climbs and falls, and beats a while and then glides.
 */
public class ReaverModel extends SinglePartEntityModel<ReaverEntity> {
    private final ModelPart root, body, hips, head, jaw, tail, tailEnd, leftWing, leftOuter, rightWing, rightOuter;
    private final ModelPart[] trails = new ModelPart[4], fins = new ModelPart[2];
    /** A wing's skin is one sheet seen from both sides: two sheets in the same place flicker against each other. */
    private static final java.util.Set<net.minecraft.util.math.Direction> SKIN = java.util.EnumSet.of(net.minecraft.util.math.Direction.UP);
    private float tickDelta, bank, climb;

    public ReaverModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        hips = body.getChild("hips");
        head = body.getChild("head");
        jaw = head.getChild("jaw");
        tail = hips.getChild("tail");
        tailEnd = tail.getChild("tail_end");
        leftWing = body.getChild("left_wing");
        leftOuter = leftWing.getChild("outer");
        rightWing = body.getChild("right_wing");
        rightOuter = rightWing.getChild("outer");
        trails[0] = head.getChild("left_trail");
        trails[1] = head.getChild("right_trail");
        trails[2] = trails[0].getChild("end");
        trails[3] = trails[1].getChild("end");
        fins[0] = body.getChild("left_fin");
        fins[1] = body.getChild("right_fin");
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-5f, -4f, -12f, 10f, 8f, 12f)
                .uv(0, 64).cuboid(-0.5f, -9f, -5f, 1f, 5f, 8f), ModelTransform.pivot(0f, 14f, 0f));
        ModelPartData hips = body.addChild("hips", ModelPartBuilder.create().uv(64, 0).cuboid(-4.5f, -3.5f, -0.5f, 9f, 7f, 11f), ModelTransform.pivot(0f, 0f, 0f));
        ModelPartData head = body.addChild("head", ModelPartBuilder.create().uv(0, 30).cuboid(-5.5f, -4.5f, -9f, 11f, 7f, 9f), ModelTransform.pivot(0f, 0f, -12f));
        head.addChild("jaw", ModelPartBuilder.create().uv(40, 30).cuboid(-5f, 0f, -8f, 10f, 2f, 8f), ModelTransform.pivot(0f, 2.5f, -0.5f));
        for (int side = -1; side <= 1; side += 2) {
            String name = side > 0 ? "left_" : "right_";
            head.addChild(name + "trail", ModelPartBuilder.create().uv(60, 64).cuboid(-0.5f, -0.5f, 0f, 1f, 1f, 10f), ModelTransform.pivot(side * 5.6f, -2.2f, -5f))
                    .addChild("end", ModelPartBuilder.create().uv(60, 64).cuboid(-0.5f, -0.5f, 0f, 1f, 1f, 10f), ModelTransform.pivot(0f, 0f, 9.5f));
            body.addChild(name + "fin", ModelPartBuilder.create().uv(20, 64).cuboid(side > 0 ? 0f : -6f, 0f, -2f, 6f, 1f, 4f), ModelTransform.of(side * 4.5f, 3f, -7f, 0f, side * -0.3f, side * 0.6f));
        }
        ModelPartData tail = hips.addChild("tail", ModelPartBuilder.create().uv(0, 48).cuboid(-3f, -3f, 0f, 6f, 6f, 10f)
                .uv(84, 64).cuboid(-0.5f, -6f, 2f, 1f, 3f, 5f), ModelTransform.pivot(0f, 0f, 10f));
        tail.addChild("tail_end", ModelPartBuilder.create().uv(32, 48).cuboid(-2f, -2f, 0f, 4f, 4f, 10f).uv(60, 48).cuboid(-6f, -0.5f, 7f, 12f, 1f, 6f)
                .uv(44, 64).cuboid(-0.5f, -9f, 6f, 1f, 8f, 6f), ModelTransform.pivot(0f, 0f, 10f));
        // Wings: an arm along the front edge, and skin with no thickness behind it, as the game's own dragon has.
        body.addChild("left_wing", ModelPartBuilder.create().uv(0, 80).cuboid(0f, 0f, -5f, 20f, 0f, 14f, SKIN).uv(0, 110).cuboid(0f, -0.5f, -5.5f, 20f, 1f, 2f), ModelTransform.pivot(5f, -2f, -4f))
                .addChild("outer", ModelPartBuilder.create().uv(0, 96).cuboid(0f, 0f, -5f, 16f, 0f, 12f, SKIN).uv(0, 114).cuboid(0f, -0.5f, -5.5f, 16f, 1f, 2f)
                        .uv(98, 64).cuboid(-0.5f, -0.5f, -8.5f, 1f, 1f, 3f), ModelTransform.pivot(20f, 0f, 0f));
        body.addChild("right_wing", ModelPartBuilder.create().mirrored().uv(0, 80).cuboid(-20f, 0f, -5f, 20f, 0f, 14f, SKIN).uv(0, 110).cuboid(-20f, -0.5f, -5.5f, 20f, 1f, 2f), ModelTransform.pivot(-5f, -2f, -4f))
                .addChild("outer", ModelPartBuilder.create().mirrored().uv(0, 96).cuboid(-16f, 0f, -5f, 16f, 0f, 12f, SKIN).uv(0, 114).cuboid(-16f, -0.5f, -5.5f, 16f, 1f, 2f)
                        .uv(98, 64).cuboid(-0.5f, -0.5f, -8.5f, 1f, 1f, 3f), ModelTransform.pivot(-20f, 0f, 0f));
        return TexturedModelData.of(data, 128, 128);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void animateModel(ReaverEntity reaver, float limbAngle, float limbDistance, float tickDelta) {
        this.tickDelta = tickDelta;
        bank = MathHelper.clamp(MathHelper.wrapDegrees(reaver.bodyYaw - reaver.prevBodyYaw) * 0.1f, -0.7f, 0.7f);
        climb = MathHelper.clamp((float) (reaver.getY() - reaver.prevY) * -1.6f, -0.5f, 0.5f);
    }

    @Override
    public void setAngles(ReaverEntity reaver, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        Act act = reaver.shown;
        float t = reaver.shownFor + tickDelta;
        // It beats for a while and then glides on spread wings: the beat's strength rises and falls slowly.
        float effort = 0.35f + 0.65f * MathHelper.clamp(MathHelper.sin(age * 0.021f + reaver.getId()) * 2f + 0.6f, 0f, 1f);
        float phase = age * 0.2f;
        float wing = MathHelper.sin(phase) * 0.5f * effort + (1f - effort) * 0.12f, outer = MathHelper.sin(phase - 0.9f) * 0.55f * effort;
        float fold = Math.max(0f, MathHelper.cos(phase)) * 0.3f * effort;   // the tips tuck in on the way up
        float sweep = 0f, mouth = 0.08f + Math.max(0f, MathHelper.sin(age * 0.05f)) * 0.12f, swim = 1f, shake = 0f;
        float pitch = climb, roll = bank;
        switch (act) {
            case VOLLEY -> {   // rearing, and snapping its head forward with each bolt it spits
                float spit = t % 8f;
                pitch = -0.3f;
                mouth = 0.5f + (spit < 3f ? 0.45f : 0f);
                shake = spit < 3f ? 0.25f * (1f - spit / 3f) : 0f;
                wing = MathHelper.sin(age * 0.4f) * 0.55f;
                outer = MathHelper.sin(age * 0.4f - 0.9f) * 0.55f;
                fold = Math.max(0f, MathHelper.cos(age * 0.4f)) * 0.3f;
                swim = 0.5f;
            }
            case SWOOP -> {
                if (t < 16) {   // drawing back, wings up
                    float back = MathHelper.clamp(t / 6f, 0f, 1f);
                    pitch = -0.5f * back;
                    wing = 0.8f * back;
                    outer = 0.3f;
                    fold = 0f;
                    mouth = 0.9f;
                    swim = 0.3f;
                } else {        // and through, rolling once over
                    pitch = 0.25f;
                    roll = MathHelper.clamp((t - 16) / 14f, 0f, 1f) * (float) Math.PI * 2;
                    wing = 0.25f;
                    outer = -0.1f;
                    fold = 0f;
                    sweep = 0.8f;
                    mouth = 0.8f;
                    swim = 1.8f;
                }
            }
            case SCREECH -> {  // reared right back, wings shivering, head thrown from side to side
                pitch = -0.45f;
                wing = 0.7f + MathHelper.sin(age * 1.2f) * 0.06f;
                outer = 0.2f + MathHelper.sin(age * 1.2f + 1f) * 0.06f;
                fold = 0f;
                mouth = 1.0f;
                shake = MathHelper.sin(age * 0.7f) * 0.2f;
                swim = 0.4f;
            }
            default -> { }
        }
        body.pitch = pitch;
        body.roll = roll;
        body.pivotY = 14f - MathHelper.sin(phase) * 0.7f * effort;
        float wave = age * 0.18f;
        head.yaw = -MathHelper.sin(wave + 0.6f) * 0.06f * swim + shake - bank * 0.4f;
        head.pitch = act == Act.VOLLEY ? shake * 0.8f : -climb * 0.4f;
        hips.yaw = MathHelper.sin(wave) * 0.12f * swim + bank * 0.3f;
        tail.yaw = MathHelper.sin(wave - 0.8f) * 0.26f * swim + bank * 0.3f;
        tailEnd.yaw = MathHelper.sin(wave - 1.6f) * 0.38f * swim;
        tail.pitch = act == Act.SCREECH ? 0.35f : climb * 0.3f;
        tailEnd.pitch = act == Act.SCREECH ? 0.35f : climb * 0.3f;
        leftWing.roll = -wing + bank * 0.4f;
        rightWing.roll = wing + bank * 0.4f;
        leftOuter.roll = -outer;
        rightOuter.roll = outer;
        leftWing.yaw = -sweep;
        rightWing.yaw = sweep;
        leftOuter.yaw = -fold - sweep * 0.4f;
        rightOuter.yaw = fold + sweep * 0.4f;
        leftWing.pitch = rightWing.pitch = MathHelper.cos(phase) * 0.12f * effort;
        jaw.pitch = mouth;
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? 1f : -1f;
            fins[i].roll = side * (0.6f + MathHelper.sin(age * 0.3f + i) * 0.12f);
            trails[i].yaw = side * 0.12f + MathHelper.sin(wave - 0.4f) * 0.2f * swim + bank * 0.8f;   // the trails stream behind and lag in a turn
            trails[i].pitch = -0.1f - climb * 0.8f + MathHelper.sin(age * 0.23f + i * 2f) * 0.06f;
            trails[2 + i].yaw = MathHelper.sin(wave - 1.3f) * 0.3f * swim + bank * 0.8f;
            trails[2 + i].pitch = MathHelper.sin(age * 0.23f + i * 2f - 1f) * 0.1f;
        }
    }
}

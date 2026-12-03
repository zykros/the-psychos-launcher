package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.CalamityEntity;
import zavi.psychonether.CalamityEntity.Move;

/**
 * The Calamity Dragon's body: a deep chest with a white mane, a neck in
 * two lengths, a horned head whose jaw opens, wings that fold in the
 * middle, a tail in four lengths and four jointed legs. Each thing it
 * does has a pose of its own, and it moves from one pose into the next
 * over a third of a second rather than snapping.
 */
public class CalamityModel extends SinglePartEntityModel<CalamityEntity> {
    private static final int ROOT_PITCH = 0, ROOT_Y = 1, NECK = 2, NECK2 = 3, HEAD = 4, JAW = 5, WING_ROLL = 6, WING_YAW = 7, OUTER_ROLL = 8, OUTER_YAW = 9,
            TAIL_SWAY = 10, TAIL_PITCH = 11, FRONT_LEGS = 12, BACK_LEGS = 13, KNEES = 14, TAIL_TURN = 15, SLOTS = 16;

    private final ModelPart root, body, neck, neck2, head, jaw, leftWing, leftOuter, rightWing, rightOuter;
    private final ModelPart[] tail = new ModelPart[4], legs = new ModelPart[4], shins = new ModelPart[4];
    private float tickDelta;

    public CalamityModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        neck = body.getChild("neck");
        neck2 = neck.getChild("neck2");
        head = neck2.getChild("head");
        jaw = head.getChild("jaw");
        leftWing = body.getChild("left_wing");
        leftOuter = leftWing.getChild("outer");
        rightWing = body.getChild("right_wing");
        rightOuter = rightWing.getChild("outer");
        ModelPart t = body;
        for (int i = 0; i < 4; i++) {
            t = t.getChild("tail" + i);
            tail[i] = t;
            legs[i] = body.getChild("leg" + i);
            shins[i] = legs[i].getChild("shin");
        }
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-7f, -6f, -14f, 14f, 12f, 28f)
                .uv(0, 40).cuboid(-8f, -7f, -16f, 16f, 14f, 12f), ModelTransform.pivot(0f, 6f, 0f));
        // The mane: white plates fanned over the shoulders; and dark spines down the back.
        for (int i = 0; i < 5; i++) {
            float x = (i - 2) * 2.6f;
            body.addChild("mane" + i, ModelPartBuilder.create().uv(50, 86).cuboid(-0.5f, -9f, 0f, 1f, 9f, 6f), ModelTransform.of(x, -6.5f, -13f, -0.7f, 0f, x * 0.09f));
            body.addChild("mane_back" + i, ModelPartBuilder.create().uv(50, 86).cuboid(-0.5f, -7f, 0f, 1f, 9f, 6f), ModelTransform.of(x * 0.8f, -6.5f, -8f, -0.95f, 0f, x * 0.07f));
        }
        for (int i = 0; i < 4; i++) {
            body.addChild("spine" + i, ModelPartBuilder.create().uv(66, 86).cuboid(-0.5f, -5f, 0f, 1f, 5f, 5f), ModelTransform.of(0f, -5.5f, -1f + i * 4f, -0.5f, 0f, 0f));
        }
        ModelPartData neck = body.addChild("neck", ModelPartBuilder.create().uv(0, 66).cuboid(-4f, -4f, -10f, 8f, 8f, 10f), ModelTransform.pivot(0f, -2f, -15f));
        ModelPartData neck2 = neck.addChild("neck2", ModelPartBuilder.create().uv(40, 66).cuboid(-3.5f, -3.5f, -10f, 7f, 7f, 10f), ModelTransform.pivot(0f, 0f, -9.5f));
        ModelPartData head = neck2.addChild("head", ModelPartBuilder.create().uv(80, 66).cuboid(-4.5f, -4f, -8f, 9f, 7f, 8f)
                .uv(116, 66).cuboid(-3f, -2.5f, -16f, 6f, 4f, 8f), ModelTransform.pivot(0f, 0f, -9.5f));
        head.addChild("left_horn", ModelPartBuilder.create().uv(148, 66).cuboid(-1f, -1f, 0f, 2f, 2f, 9f), ModelTransform.of(3f, -3f, -2f, 0.5f, 0.3f, 0f));
        head.addChild("right_horn", ModelPartBuilder.create().uv(148, 66).cuboid(-1f, -1f, 0f, 2f, 2f, 9f), ModelTransform.of(-3f, -3f, -2f, 0.5f, -0.3f, 0f));
        head.addChild("jaw", ModelPartBuilder.create().uv(0, 86).cuboid(-3f, 0f, -15f, 6f, 2f, 15f), ModelTransform.pivot(0f, 1.5f, -1f));
        ModelPartData t = body;
        float[][] tails = {{8, 0, 106}, {6, 48, 106}, {4, 92, 106}, {3, 132, 106}};
        for (int i = 0; i < 4; i++) {
            float w = tails[i][0];
            t = t.addChild("tail" + i, ModelPartBuilder.create().uv((int) tails[i][1], (int) tails[i][2]).cuboid(-w / 2, -w / 2, 0f, w, w, 14f),
                    ModelTransform.pivot(0f, i == 0 ? -1f : 0f, i == 0 ? 13f : 13.5f));
            t.addChild("tail_spine", ModelPartBuilder.create().uv(66, 86).cuboid(-0.5f, -5f, 0f, 1f, 5f, 5f), ModelTransform.of(0f, -w / 2 + 0.5f, 4f, -0.5f, 0f, 0f));
        }
        body.addChild("left_wing", ModelPartBuilder.create().uv(0, 150).cuboid(0f, -1.5f, -1.5f, 22f, 3f, 3f).uv(0, 160).cuboid(0f, -0.5f, 0f, 22f, 1f, 24f),
                ModelTransform.pivot(7f, -5f, -9f))
                .addChild("outer", ModelPartBuilder.create().uv(100, 150).cuboid(0f, -1f, -1f, 30f, 2f, 2f).uv(0, 190).cuboid(0f, -0.5f, 0f, 30f, 1f, 26f), ModelTransform.pivot(22f, 0f, 0f));
        body.addChild("right_wing", ModelPartBuilder.create().mirrored().uv(0, 150).cuboid(-22f, -1.5f, -1.5f, 22f, 3f, 3f).uv(0, 160).cuboid(-22f, -0.5f, 0f, 22f, 1f, 24f),
                ModelTransform.pivot(-7f, -5f, -9f))
                .addChild("outer", ModelPartBuilder.create().mirrored().uv(100, 150).cuboid(-30f, -1f, -1f, 30f, 2f, 2f).uv(0, 190).cuboid(-30f, -0.5f, 0f, 30f, 1f, 26f), ModelTransform.pivot(-22f, 0f, 0f));
        for (int i = 0; i < 4; i++) {
            body.addChild("leg" + i, ModelPartBuilder.create().uv(0, 130).cuboid(-3f, 0f, -3f, 6f, 9f, 6f), ModelTransform.pivot(i % 2 == 0 ? 6.5f : -6.5f, 2f, i < 2 ? -10f : 10f))
                    .addChild("shin", ModelPartBuilder.create().uv(28, 130).cuboid(-2f, 0f, -2f, 4f, 7f, 4f).uv(48, 130).cuboid(-3f, 6f, -6f, 6f, 2f, 8f), ModelTransform.pivot(0f, 8f, 0f));
        }
        return TexturedModelData.of(data, 256, 256);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void animateModel(CalamityEntity dragon, float limbAngle, float limbDistance, float tickDelta) {
        this.tickDelta = tickDelta;
    }

    /** The pose of one thing it does, at one moment. */
    private static float[] pose(Move move, float age) {
        float[] p = new float[SLOTS];
        float slow = MathHelper.sin(age * 0.06f), beat = MathHelper.sin(age * 0.22f), late = MathHelper.sin(age * 0.22f - 0.9f);
        // Flying, unless said otherwise: wings beating, legs tucked, neck out.
        p[WING_ROLL] = beat * 0.55f;
        p[OUTER_ROLL] = late * 0.5f - 0.1f;
        p[NECK] = -0.15f;
        p[NECK2] = 0.1f;
        p[HEAD] = 0.25f;
        p[JAW] = 0.05f;
        p[TAIL_SWAY] = 0.14f;
        p[TAIL_PITCH] = -0.05f;
        p[FRONT_LEGS] = 0.9f;
        p[BACK_LEGS] = 1.1f;
        p[KNEES] = -0.5f;
        switch (move) {
            case REST -> {   // curled on its hoard, asleep
                p[ROOT_Y] = 9f + slow * 0.3f;
                p[WING_ROLL] = -0.25f;
                p[WING_YAW] = 1.0f;
                p[OUTER_ROLL] = 0.3f;
                p[OUTER_YAW] = 1.9f;
                p[NECK] = 0.45f;
                p[NECK2] = 0.2f;
                p[HEAD] = -0.4f + slow * 0.03f;
                p[JAW] = 0f;
                p[TAIL_SWAY] = 0.03f;
                p[TAIL_PITCH] = -0.12f;
                p[TAIL_TURN] = 0.5f;
                p[FRONT_LEGS] = -1.35f;
                p[BACK_LEGS] = -1.35f;
                p[KNEES] = 0f;
            }
            case GROUND, LAND -> ground(p, slow);
            case BITE -> {
                ground(p, slow);
                p[NECK] = 0.15f;
                p[NECK2] = 0.1f;
                p[HEAD] = 0.1f;
                p[JAW] = 0.75f + MathHelper.sin(age * 0.9f) * 0.3f;
                p[ROOT_PITCH] = 0.12f;
            }
            case TAIL -> {
                ground(p, slow);
                p[ROOT_Y] = 2.5f;
                p[TAIL_TURN] = 0.55f;
                p[TAIL_PITCH] = 0.02f;
                p[WING_ROLL] = 0.5f;
                p[JAW] = 0.4f;
            }
            case GALE -> {
                ground(p, slow);
                float flap = MathHelper.sin(age * 0.45f);
                p[WING_ROLL] = 0.35f + flap * 0.25f;
                p[WING_YAW] = -flap * 0.55f;
                p[OUTER_ROLL] = 0.1f;
                p[OUTER_YAW] = -flap * 0.4f;
                p[ROOT_PITCH] = -0.25f;
                p[NECK] = 0.25f;
                p[JAW] = 0.35f;
            }
            case ROAR -> {
                ground(p, slow);
                float shake = MathHelper.sin(age * 1.3f) * 0.05f;
                p[ROOT_PITCH] = -0.3f;
                p[WING_ROLL] = 0.6f + shake;
                p[WING_YAW] = 0f;
                p[OUTER_ROLL] = 0.15f + shake;
                p[OUTER_YAW] = 0f;
                p[NECK] = -0.5f;
                p[NECK2] = -0.35f;
                p[HEAD] = 0.1f + shake;
                p[JAW] = 0.95f;
            }
            case BREATH, BEAM -> {   // hanging in the air with its jaws wide
                float fast = MathHelper.sin(age * 0.4f);
                p[ROOT_PITCH] = -0.4f;
                p[WING_ROLL] = fast * 0.6f;
                p[OUTER_ROLL] = MathHelper.sin(age * 0.4f - 0.9f) * 0.5f;
                p[NECK] = 0.3f;
                p[NECK2] = 0.3f;
                p[HEAD] = 0.25f;
                p[JAW] = move == Move.BEAM ? 1.0f : 0.8f;
                p[TAIL_PITCH] = -0.12f;
            }
            case STARFALL -> {
                float fast = MathHelper.sin(age * 0.4f);
                p[ROOT_PITCH] = -0.55f;
                p[WING_ROLL] = 0.3f + fast * 0.5f;
                p[OUTER_ROLL] = MathHelper.sin(age * 0.4f - 0.9f) * 0.5f;
                p[NECK] = -0.5f;
                p[NECK2] = -0.3f;
                p[HEAD] = -0.2f;
                p[JAW] = 0.9f;
            }
            case CRASH -> {   // wings swept back, nose down
                p[ROOT_PITCH] = 0.55f;
                p[WING_ROLL] = 0.35f;
                p[WING_YAW] = 0.9f;
                p[OUTER_ROLL] = 0f;
                p[OUTER_YAW] = 0.7f;
                p[NECK] = 0f;
                p[HEAD] = 0f;
                p[JAW] = 0.6f;
                p[TAIL_SWAY] = 0.04f;
                p[FRONT_LEGS] = -0.6f;
                p[BACK_LEGS] = 1.2f;
            }
            default -> { }
        }
        return p;
    }

    /** Standing: wings folded up over its back, head carried high. */
    private static void ground(float[] p, float slow) {
        p[ROOT_Y] = 1.5f + slow * 0.25f;
        p[WING_ROLL] = 0.75f;
        p[WING_YAW] = 0.55f;
        p[OUTER_ROLL] = -1.9f;
        p[OUTER_YAW] = 0.5f;
        p[NECK] = -0.55f;
        p[NECK2] = 0.15f;
        p[HEAD] = 0.6f;
        p[JAW] = 0.06f + Math.max(0f, slow) * 0.08f;
        p[TAIL_SWAY] = 0.1f;
        p[TAIL_PITCH] = -0.1f;
        p[FRONT_LEGS] = 0f;
        p[BACK_LEGS] = 0f;
        p[KNEES] = 0f;
    }

    @Override
    public void setAngles(CalamityEntity dragon, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        float[] now = pose(dragon.shown, age);
        float blend = MathHelper.clamp((dragon.shownFor + tickDelta) / 7f, 0f, 1f);
        if (blend < 1f) {
            float[] before = pose(dragon.shownBefore, age);
            float ease = blend * blend * (3 - 2 * blend);
            for (int i = 0; i < SLOTS; i++) {
                now[i] = before[i] + (now[i] - before[i]) * ease;
            }
        }
        body.pitch = now[ROOT_PITCH];
        body.pivotY = 6f + now[ROOT_Y];
        neck.pitch = now[NECK];
        neck2.pitch = now[NECK2];
        head.pitch = now[HEAD];
        neck.yaw = neck2.yaw = 0f;
        jaw.pitch = now[JAW];
        leftWing.roll = -now[WING_ROLL];
        rightWing.roll = now[WING_ROLL];
        leftWing.yaw = -now[WING_YAW];
        rightWing.yaw = now[WING_YAW];
        leftOuter.roll = -now[OUTER_ROLL];
        rightOuter.roll = now[OUTER_ROLL];
        leftOuter.yaw = -now[OUTER_YAW];
        rightOuter.yaw = now[OUTER_YAW];
        for (int i = 0; i < 4; i++) {
            tail[i].yaw = MathHelper.sin(age * 0.09f - i * 0.7f) * now[TAIL_SWAY] * (1 + i * 0.3f) + now[TAIL_TURN];
            tail[i].pitch = now[TAIL_PITCH];
            boolean front = i < 2;
            float walk = dragon.shown == Move.GROUND || dragon.shown == Move.LAND ? MathHelper.cos(limbAngle * 0.5f + (i == 0 || i == 3 ? 0f : (float) Math.PI)) * 0.55f * Math.min(1f, limbDistance * 2f) : 0f;
            legs[i].pitch = (front ? now[FRONT_LEGS] : now[BACK_LEGS]) + walk;
            legs[i].roll = dragon.shown == Move.REST && blend >= 1f ? (i % 2 == 0 ? -0.5f : 0.5f) : 0f;
            shins[i].pitch = now[KNEES] - Math.min(0f, walk) * 0.6f;
        }
    }
}

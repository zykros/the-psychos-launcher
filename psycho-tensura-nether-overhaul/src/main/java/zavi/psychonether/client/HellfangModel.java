package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.HellfangEntity;
import zavi.psychonether.HellfangEntity.Act;

/**
 * The Hellfang: a wolf's body with a great white mane that stands out in
 * tufts, one horn, ears that turn, bound forelegs that bend at the knee,
 * claws, and a brush of a tail in two lengths. It trots and, at speed,
 * gallops with its whole back; each of its moves is played through in
 * time rather than held as one pose.
 */
public class HellfangModel extends SinglePartEntityModel<HellfangEntity> {
    private final ModelPart root, body, head, jaw, tail, tailTip, horn;
    private final ModelPart[] legs = new ModelPart[4], paws = new ModelPart[4], ears = new ModelPart[2], tufts = new ModelPart[7];
    private float tickDelta;

    public HellfangModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        head = body.getChild("head");
        jaw = head.getChild("jaw");
        horn = head.getChild("horn");
        tail = body.getChild("tail");
        tailTip = tail.getChild("tip");
        ears[0] = head.getChild("left_ear");
        ears[1] = head.getChild("right_ear");
        for (int i = 0; i < 4; i++) {
            legs[i] = body.getChild("leg" + i);
            paws[i] = legs[i].getChild("paw");
        }
        for (int i = 0; i < 7; i++) {
            tufts[i] = body.getChild("tuft" + i);
        }
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -4f, -8f, 8f, 8f, 16f)
                .uv(48, 0).cuboid(-6f, -6.5f, -10f, 12f, 12f, 9f)
                .uv(100, 12).cuboid(-3f, 4.5f, -9.5f, 6f, 5f, 3f), ModelTransform.pivot(0f, 12f, 0f));   // the last: the ruff under its chest
        // Tufts of the mane, standing out behind the shoulders: three along the top, two each side.
        float[][] at = {{0f, -6.5f, 0f}, {-3.4f, -6f, -0.35f}, {3.4f, -6f, 0.35f}, {-6f, -2.5f, -1.2f}, {6f, -2.5f, 1.2f}, {-6f, 2f, -1.75f}, {6f, 2f, 1.75f}};
        for (int i = 0; i < 7; i++) {
            body.addChild("tuft" + i, ModelPartBuilder.create().uv(92, 0).cuboid(-1f, -4f, 0f, 2f, 4f, 6f), ModelTransform.of(at[i][0] * 0.82f, at[i][1] * 0.82f, -4f, -0.45f, 0f, at[i][2]));
        }
        ModelPartData head = body.addChild("head", ModelPartBuilder.create().uv(0, 24).cuboid(-3.5f, -4f, -6f, 7f, 7f, 6f)
                .uv(26, 24).cuboid(-2f, -1f, -10f, 4f, 3f, 4f), ModelTransform.pivot(0f, -1.5f, -9.5f));
        head.addChild("left_ear", ModelPartBuilder.create().uv(44, 24).cuboid(-1f, -3f, -0.5f, 2f, 3f, 1f), ModelTransform.pivot(2.5f, -4f, -2.5f));
        head.addChild("right_ear", ModelPartBuilder.create().uv(44, 24).cuboid(-1f, -3f, -0.5f, 2f, 3f, 1f), ModelTransform.pivot(-2.5f, -4f, -2.5f));
        head.addChild("left_cheek", ModelPartBuilder.create().uv(108, 0).cuboid(-0.5f, -1.5f, 0f, 1f, 3f, 3f), ModelTransform.of(3.5f, 1f, -3f, 0f, 0.6f, 0f));
        head.addChild("right_cheek", ModelPartBuilder.create().uv(108, 0).cuboid(-0.5f, -1.5f, 0f, 1f, 3f, 3f), ModelTransform.of(-3.5f, 1f, -3f, 0f, -0.6f, 0f));
        head.addChild("horn", ModelPartBuilder.create().uv(52, 24).cuboid(-0.5f, -5f, -0.5f, 1f, 5f, 1f), ModelTransform.of(0f, -3.5f, -4.5f, 0.35f, 0f, 0f));
        head.addChild("jaw", ModelPartBuilder.create().uv(50, 40).cuboid(-2f, 0f, -4f, 4f, 1f, 4f), ModelTransform.pivot(0f, 2f, -6f));
        body.addChild("tail", ModelPartBuilder.create().uv(0, 40).cuboid(-2.5f, -2.5f, 0f, 5f, 5f, 9f), ModelTransform.of(0f, -2.5f, 7.5f, 0.9f, 0f, 0f))
                .addChild("tip", ModelPartBuilder.create().uv(30, 40).cuboid(-2f, -2f, 0f, 4f, 4f, 4f), ModelTransform.pivot(0f, 0f, 8.5f));
        for (int i = 0; i < 4; i++) {
            body.addChild("leg" + i, ModelPartBuilder.create().uv(60, 24).cuboid(-1.5f, 0f, -1.5f, 3f, 4f, 3f), ModelTransform.pivot(i % 2 == 0 ? 2.6f : -2.6f, 4f, i < 2 ? -5.5f : 6f))
                    .addChild("paw", ModelPartBuilder.create().uv(72, 24).cuboid(-1.5f, 0f, -1.5f, 3f, 4f, 3f).uv(92, 12).cuboid(-1.5f, 3f, -2.5f, 3f, 1f, 1f), ModelTransform.pivot(0f, 4f, 0f));
        }
        return TexturedModelData.of(data, 128, 64);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void animateModel(HellfangEntity wolf, float limbAngle, float limbDistance, float tickDelta) {
        this.tickDelta = tickDelta;
    }

    @Override
    public void setAngles(HellfangEntity wolf, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        Act act = wolf.shown;
        float t = wolf.shownFor + tickDelta;
        float breath = MathHelper.sin(age * 0.12f), speed = Math.min(1f, limbDistance);
        float run = MathHelper.clamp((speed - 0.55f) * 3f, 0f, 1f);   // 0 at a trot, 1 at a gallop
        float bodyPitch = 0f, bodyY = 12f + breath * 0.12f, headPitchNow = headPitch * 0.017453292f, mouth = 0.05f + Math.max(0f, MathHelper.sin(age * 0.07f)) * 0.12f;
        float tailPitch = 0.9f - speed * 0.5f, wag = 0.2f, bristle = 0f, hornPitch = 0.35f;
        float[] leg = new float[4], knee = new float[4];
        for (int i = 0; i < 4; i++) {
            // A trot moves the legs in diagonal pairs; a gallop throws the front pair and then the back pair.
            float trot = MathHelper.cos(limbAngle * 0.6662f + (i == 0 || i == 3 ? 0f : (float) Math.PI)) * 1.1f * speed;
            float gallop = MathHelper.cos(limbAngle * 0.6662f + (i < 2 ? 0f : 2.4f) + (i % 2) * 0.35f) * 1.35f * speed;
            leg[i] = trot + (gallop - trot) * run;
            knee[i] = Math.max(0f, -MathHelper.sin(limbAngle * 0.6662f + (i == 0 || i == 3 ? 0f : (float) Math.PI) + 0.6f)) * 0.9f * speed * (i < 2 ? -1f : 1f);
        }
        bodyPitch += MathHelper.sin(limbAngle * 0.6662f + 0.8f) * 0.16f * run * speed;
        bodyY -= Math.abs(MathHelper.sin(limbAngle * 0.6662f)) * 1.2f * run * speed;
        switch (act) {
            case CROUCH -> {   // sinking onto its forelegs, haunches up, hackles rising, tail lashing
                float down = MathHelper.clamp(t / 8f, 0f, 1f);
                bodyPitch = 0.34f * down;
                bodyY = 12f + 2.2f * down;
                headPitchNow = -0.3f * down;
                mouth = 0.25f + 0.3f * down + MathHelper.sin(age * 1.4f) * 0.04f;
                tailPitch = 0.2f;
                wag = 0.7f;
                bristle = down;
                leg[0] = leg[1] = -1.0f * down;
                knee[0] = knee[1] = -0.5f * down;
                leg[2] = leg[3] = 0.35f * down;
                knee[2] = knee[3] = 0.5f * down;
            }
            case LEAP -> {     // stretched right out, then gathering its legs under it to land
                float fold = MathHelper.clamp((t - 6f) / 8f, 0f, 1f);
                bodyPitch = -0.4f + 0.65f * fold;
                mouth = 0.85f;
                tailPitch = -0.1f;
                bristle = 0.6f;
                leg[0] = leg[1] = -1.4f + 0.9f * fold;
                knee[0] = knee[1] = -0.2f;
                leg[2] = leg[3] = 1.4f - 1.7f * fold;
                knee[2] = knee[3] = 0.3f + 0.7f * fold;
            }
            case HOWL -> {     // sitting back, throat to the sky, swaying as it calls
                float up = MathHelper.clamp(t / 8f, 0f, 1f);
                bodyPitch = -0.38f * up;
                bodyY = 12f + 1.2f * up;
                headPitchNow = -1.15f * up + MathHelper.sin(age * 0.5f) * 0.05f;
                head.yaw = 0f;
                mouth = 0.55f * up + MathHelper.sin(age * 0.6f) * 0.1f;
                tailPitch = 1.35f;
                wag = 0.08f;
                bristle = 0.5f * up;
                leg[2] = leg[3] = -0.75f * up;
                knee[2] = knee[3] = 1.3f * up;
                leg[0] = leg[1] = 0.38f * up;
            }
            case HORN -> {     // head down and pawing, then the horn thrown upwards
                float toss = MathHelper.clamp((t - 16f) / 3f, 0f, 1f);
                headPitchNow = 0.75f - 1.5f * toss;
                bodyPitch = 0.16f - 0.3f * toss;
                tailPitch = 1.2f;
                bristle = 0.7f;
                hornPitch = 0.1f;
                if (toss == 0f) {
                    leg[0] = -0.3f + MathHelper.sin(age * 0.9f) * 0.5f;   // pawing the ground
                    knee[0] = -0.6f - MathHelper.sin(age * 0.9f) * 0.4f;
                }
            }
            case STEP -> {     // low to the ground, about to be somewhere else
                bodyY = 14.2f;
                headPitchNow = 0.3f;
                bodyPitch = 0.1f;
                tailPitch = 0.4f;
                for (int i = 0; i < 4; i++) {
                    leg[i] = i < 2 ? -0.7f : 0.7f;
                    knee[i] = i < 2 ? -0.9f : 0.9f;
                }
            }
            default -> { }
        }
        body.pitch = bodyPitch;
        body.pivotY = bodyY;
        head.pitch = headPitchNow - bodyPitch * 0.6f;
        if (act != Act.HOWL) {
            head.yaw = headYaw * 0.017453292f * 0.6f;
        }
        head.roll = act == Act.NONE ? MathHelper.sin(age * 0.05f) * 0.06f : 0f;
        jaw.pitch = mouth;
        horn.pitch = hornPitch;
        tail.pitch = tailPitch - bodyPitch;
        tail.yaw = MathHelper.sin(age * (0.15f + wag)) * (0.2f + wag * 0.5f);
        tailTip.yaw = MathHelper.sin(age * (0.15f + wag) - 1f) * (0.3f + wag * 0.5f);
        tailTip.pitch = -0.25f + speed * 0.2f;
        // Ears: forward when it is calm, flicking now and then, flat back when it is angry.
        float flick = Math.max(0f, MathHelper.sin(age * 0.31f) - 0.9f) * 6f;
        ears[0].pitch = 0.1f - bristle * 0.9f - flick * 0.3f;
        ears[1].pitch = 0.1f - bristle * 0.9f - Math.max(0f, MathHelper.sin(age * 0.23f + 2f) - 0.9f) * 2f;
        ears[0].roll = 0.25f + bristle * 0.3f;
        ears[1].roll = -0.25f - bristle * 0.3f;
        for (int i = 0; i < 7; i++) {   // the mane lifts as its hackles rise, and stirs as it breathes
            tufts[i].pitch = -0.45f - bristle * 0.5f - speed * 0.15f + MathHelper.sin(age * 0.17f + i * 1.9f) * 0.06f;
        }
        for (int i = 0; i < 4; i++) {
            legs[i].pitch = leg[i] - bodyPitch;   // the legs hang from the body, so its tilt is taken back out of them
            paws[i].pitch = knee[i];
        }
    }
}

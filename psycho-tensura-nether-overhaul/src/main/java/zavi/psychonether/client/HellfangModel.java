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
 * The Hellfang: a wolf with a deep chest and a tucked waist, long legs
 * that bend at the knee and the hock, a neck that carries its head up
 * and forward, a collar of white mane lying back in locks, one horn,
 * ears that turn, and a brush of a tail in two lengths that hangs when
 * it is calm and streams out when it runs. It trots and, at speed,
 * gallops with its whole back; each of its moves is played through in
 * time rather than held as one pose.
 */
public class HellfangModel extends SinglePartEntityModel<HellfangEntity> {
    private static final float BODY_Y = 9f;
    private final ModelPart root, body, hips, neck, head, jaw, tail, tailTip, horn;
    private final ModelPart[] legs = new ModelPart[4], paws = new ModelPart[4], ears = new ModelPart[2], tufts = new ModelPart[7];
    private float tickDelta;

    public HellfangModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        hips = body.getChild("hips");
        neck = body.getChild("neck");
        head = neck.getChild("head");
        jaw = head.getChild("jaw");
        horn = head.getChild("horn");
        tail = hips.getChild("tail");
        tailTip = tail.getChild("tip");
        ears[0] = head.getChild("left_ear");
        ears[1] = head.getChild("right_ear");
        for (int i = 0; i < 4; i++) {
            legs[i] = (i < 2 ? body : hips).getChild("leg" + i);
            paws[i] = legs[i].getChild("paw");
        }
        for (int i = 0; i < 7; i++) {
            tufts[i] = body.getChild("tuft" + i);
        }
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        // The chest, the collar of mane round its shoulders, and the ruff under its chest.
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -5f, -8f, 8f, 9f, 8f)
                .uv(64, 0).cuboid(-5f, -5.5f, -9f, 10f, 10f, 4f)
                .uv(92, 10).cuboid(-3f, 2.5f, -8.5f, 6f, 5f, 3f), ModelTransform.pivot(0f, BODY_Y, 0f));
        ModelPartData hips = body.addChild("hips", ModelPartBuilder.create().uv(32, 0).cuboid(-3.5f, -4.5f, 0f, 7f, 7f, 9f), ModelTransform.pivot(0f, 0f, 0f));
        // Locks of the mane lying back over the shoulders: three along the top, two each side.
        float[][] at = {{0f, -5f, 0f}, {-3f, -4.6f, -0.4f}, {3f, -4.6f, 0.4f}, {-4.6f, -2f, -1.2f}, {4.6f, -2f, 1.2f}, {-4.6f, 1.5f, -1.75f}, {4.6f, 1.5f, 1.75f}};
        for (int i = 0; i < 7; i++) {
            body.addChild("tuft" + i, ModelPartBuilder.create().uv(92, 0).cuboid(-1f, -4f, 0f, 2f, 4f, 6f), ModelTransform.of(at[i][0], at[i][1], -6.5f, -1.4f, 0f, at[i][2]));
        }
        ModelPartData neck = body.addChild("neck", ModelPartBuilder.create().uv(110, 6).cuboid(-2.5f, -2.5f, -4f, 5f, 5f, 4f), ModelTransform.of(0f, -2f, -8f, -0.5f, 0f, 0f));
        ModelPartData head = neck.addChild("head", ModelPartBuilder.create().uv(0, 18).cuboid(-4f, -4f, -8f, 8f, 7f, 8f)
                .uv(32, 18).cuboid(-2f, -1f, -12f, 4f, 3f, 4f), ModelTransform.of(0f, 0f, -2.5f, 0.5f, 0f, 0f));
        head.addChild("left_ear", ModelPartBuilder.create().uv(48, 18).cuboid(-1f, -4f, -0.5f, 2f, 4f, 1f), ModelTransform.pivot(2.8f, -4f, -2.5f));
        head.addChild("right_ear", ModelPartBuilder.create().uv(48, 18).cuboid(-1f, -4f, -0.5f, 2f, 4f, 1f), ModelTransform.pivot(-2.8f, -4f, -2.5f));
        head.addChild("left_cheek", ModelPartBuilder.create().uv(108, 0).cuboid(-0.5f, -1.5f, 0f, 1f, 3f, 3f), ModelTransform.of(4f, 1f, -4f, 0f, 0.6f, 0f));
        head.addChild("right_cheek", ModelPartBuilder.create().uv(108, 0).cuboid(-0.5f, -1.5f, 0f, 1f, 3f, 3f), ModelTransform.of(-4f, 1f, -4f, 0f, -0.6f, 0f));
        head.addChild("horn", ModelPartBuilder.create().uv(54, 18).cuboid(-0.5f, -5f, -0.5f, 1f, 5f, 1f), ModelTransform.of(0f, -3.5f, -5.5f, 0.35f, 0f, 0f))
                .addChild("end", ModelPartBuilder.create().uv(54, 18).cuboid(-0.5f, -4f, -0.5f, 1f, 4f, 1f), ModelTransform.of(0f, -4.6f, 0f, -0.5f, 0f, 0f));
        head.addChild("jaw", ModelPartBuilder.create().uv(58, 18).cuboid(-2f, 0f, -4f, 4f, 1f, 4f), ModelTransform.pivot(0f, 2f, -8f));
        hips.addChild("tail", ModelPartBuilder.create().uv(0, 34).cuboid(-2.5f, -2.5f, 0f, 5f, 5f, 9f), ModelTransform.of(0f, -2f, 8f, -0.8f, 0f, 0f))
                .addChild("tip", ModelPartBuilder.create().uv(28, 34).cuboid(-2f, -2f, 0f, 4f, 4f, 5f), ModelTransform.pivot(0f, 0f, 8.5f));
        for (int i = 0; i < 2; i++) {   // forelegs: straight, bound, clawed
            body.addChild("leg" + i, ModelPartBuilder.create().uv(74, 18).cuboid(-1.5f, 0f, -1.5f, 3f, 6f, 3f), ModelTransform.pivot(i == 0 ? 2.6f : -2.6f, 3f, -5.5f))
                    .addChild("paw", ModelPartBuilder.create().uv(86, 18).cuboid(-1.5f, 0f, -1.5f, 3f, 6f, 3f).uv(116, 0).cuboid(-1.5f, 5f, -2.5f, 3f, 1f, 1f), ModelTransform.pivot(0f, 6f, 0f));
        }
        for (int i = 2; i < 4; i++) {   // hind legs: a broad thigh, then the hock and the long foot below it
            hips.addChild("leg" + i, ModelPartBuilder.create().uv(98, 18).cuboid(-2f, -1f, -2.5f, 4f, 7f, 5f), ModelTransform.pivot(i == 2 ? 2.6f : -2.6f, 0f, 6.5f))
                    .addChild("paw", ModelPartBuilder.create().uv(46, 34).cuboid(-1.5f, 0f, -1.5f, 3f, 5f, 3f).uv(86, 18).cuboid(-1.5f, 3f, -1.5f, 3f, 6f, 3f)
                            .uv(116, 0).cuboid(-1.5f, 8f, -2.5f, 3f, 1f, 1f), ModelTransform.pivot(0f, 6f, 1f));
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
        float bodyPitch = 0f, bodyY = BODY_Y + breath * 0.12f, look = headPitch * 0.017453292f, mouth = 0.05f + Math.max(0f, MathHelper.sin(age * 0.07f)) * 0.12f;
        float tailPitch = -0.8f + speed * 0.7f, wag = 0.2f, bristle = 0f, hornPitch = 0.35f, arch = 0f;
        float[] leg = new float[4], knee = new float[4];
        for (int i = 0; i < 4; i++) {
            // A trot moves the legs in diagonal pairs; a gallop throws the front pair and then the back pair.
            float trot = MathHelper.cos(limbAngle * 0.6662f + (i == 0 || i == 3 ? 0f : (float) Math.PI)) * 0.9f * speed;
            float gallop = MathHelper.cos(limbAngle * 0.6662f + (i < 2 ? 0f : 2.4f) + (i % 2) * 0.35f) * 1.2f * speed;
            leg[i] = trot + (gallop - trot) * run;
            knee[i] = Math.max(0f, -MathHelper.sin(limbAngle * 0.6662f + (i == 0 || i == 3 ? 0f : (float) Math.PI) + 0.6f)) * 0.9f * speed * (i < 2 ? -1f : 1f);
        }
        bodyPitch += MathHelper.sin(limbAngle * 0.6662f + 0.8f) * 0.14f * run * speed;
        arch = MathHelper.sin(limbAngle * 0.6662f + 2f) * 0.16f * run * speed;   // its back bends and straightens at a gallop
        bodyY -= Math.abs(MathHelper.sin(limbAngle * 0.6662f)) * 1.2f * run * speed;
        switch (act) {
            case CROUCH -> {   // sinking onto its forelegs, haunches up, hackles rising, tail lashing
                float down = MathHelper.clamp(t / 8f, 0f, 1f);
                bodyPitch = 0.3f * down;
                bodyY = BODY_Y + 3.4f * down;
                look = -0.35f * down;
                mouth = 0.25f + 0.3f * down + MathHelper.sin(age * 1.4f) * 0.04f;
                tailPitch = -0.1f;
                wag = 0.7f;
                bristle = down;
                leg[0] = leg[1] = -1.1f * down;
                knee[0] = knee[1] = 0.9f * down;
                leg[2] = leg[3] = 0.3f * down;
                knee[2] = knee[3] = 0.3f * down;
            }
            case LEAP -> {     // stretched right out, then gathering its legs under it to land
                float fold = MathHelper.clamp((t - 6f) / 8f, 0f, 1f);
                bodyPitch = -0.4f + 0.65f * fold;
                look = 0.25f;
                mouth = 0.85f;
                tailPitch = 0.15f;
                bristle = 0.6f;
                leg[0] = leg[1] = -1.4f + 0.9f * fold;
                knee[0] = knee[1] = -0.2f;
                leg[2] = leg[3] = 1.3f - 1.6f * fold;
                knee[2] = knee[3] = 0.3f + 0.6f * fold;
            }
            case HOWL -> {     // sitting back on its haunches, throat to the sky, swaying as it calls
                float up = MathHelper.clamp(t / 8f, 0f, 1f);
                bodyPitch = -0.45f * up;
                bodyY = BODY_Y + 2.2f * up;
                look = -0.75f * up + MathHelper.sin(age * 0.5f) * 0.05f;
                mouth = 0.55f * up + MathHelper.sin(age * 0.6f) * 0.1f;
                tailPitch = -0.2f;
                wag = 0.05f;
                bristle = 0.5f * up;
                leg[2] = leg[3] = -1.0f * up;
                knee[2] = knee[3] = 1.5f * up;
                leg[0] = leg[1] = 0.45f * up;
            }
            case HORN -> {     // head down and pawing, then the horn thrown upwards
                float toss = MathHelper.clamp((t - 16f) / 3f, 0f, 1f);
                look = 0.75f - 1.4f * toss;
                bodyPitch = 0.14f - 0.28f * toss;
                tailPitch = 0.4f;
                bristle = 0.7f;
                hornPitch = 0.1f;
                if (toss == 0f) {
                    leg[0] = -0.3f + MathHelper.sin(age * 0.9f) * 0.5f;   // pawing the ground
                    knee[0] = 0.6f + MathHelper.sin(age * 0.9f) * 0.4f;
                }
            }
            case STEP -> {     // low to the ground, about to be somewhere else
                bodyY = BODY_Y + 4f;
                look = 0.2f;
                tailPitch = -0.6f;
                for (int i = 0; i < 4; i++) {
                    leg[i] = i < 2 ? -0.9f : 0.5f;
                    knee[i] = i < 2 ? 1.3f : 0.6f;
                }
            }
            default -> { }
        }
        body.pitch = bodyPitch;
        body.pivotY = bodyY;
        hips.pitch = arch;
        neck.pitch = -0.5f + look * 0.45f - bodyPitch * 0.5f;
        head.pitch = 0.5f + look * 0.55f - bodyPitch * 0.3f;
        head.yaw = act == Act.HOWL ? 0f : headYaw * 0.017453292f * 0.6f;
        head.roll = act == Act.NONE ? MathHelper.sin(age * 0.05f) * 0.06f : 0f;
        jaw.pitch = mouth;
        horn.pitch = hornPitch;
        tail.pitch = tailPitch - bodyPitch - arch;
        tail.yaw = MathHelper.sin(age * (0.15f + wag)) * (0.2f + wag * 0.5f);
        tailTip.yaw = MathHelper.sin(age * (0.15f + wag) - 1f) * (0.3f + wag * 0.5f);
        tailTip.pitch = 0.25f - speed * 0.2f;
        // Ears: forward when it is calm, flicking now and then, flat back when it is angry.
        float flick = Math.max(0f, MathHelper.sin(age * 0.31f) - 0.9f) * 6f;
        ears[0].pitch = 0.1f - bristle * 0.9f - flick * 0.3f;
        ears[1].pitch = 0.1f - bristle * 0.9f - Math.max(0f, MathHelper.sin(age * 0.23f + 2f) - 0.9f) * 2f;
        ears[0].roll = 0.25f + bristle * 0.3f;
        ears[1].roll = -0.25f - bristle * 0.3f;
        for (int i = 0; i < 7; i++) {   // the mane lies back, lifts as its hackles rise, and stirs as it breathes
            tufts[i].pitch = -1.4f + bristle * 0.55f + MathHelper.sin(age * 0.17f + i * 1.9f) * 0.05f;
        }
        for (int i = 0; i < 4; i++) {
            boolean hind = i >= 2;
            // The legs hang from the body, so its tilt is taken back out of them; a hind leg stands bent at the hock.
            legs[i].pitch = leg[i] - bodyPitch - (hind ? arch - 0.2f : 0f);
            paws[i].pitch = knee[i] - (hind ? 0.3f : 0f);
        }
    }
}
